package com.valdevra.vas.data

import android.content.Context
import com.valdevra.vas.concurrency.VasdkMutableState
import com.valdevra.vas.concurrency.VasdkObservable
import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkResult
import com.valdevra.vas.core.runCatchingVasdk
import java.io.File
import java.io.FileOutputStream

/**
 * Scoped, path-traversal-safe file storage utility under the application's private directory.
 */
class VasdkFileStore(
  context: Context,
  rootSubdir: String = "vasdk_files",
) {
  val rootDir: File = File((context.applicationContext ?: context).filesDir, rootSubdir).apply {
    mkdirs()
  }

  private fun resolveSafe(relativePath: String): VasdkResult<File> {
    val clean = relativePath.trim().trim('/', '\\')
    val segments = clean.split('/', '\\')
    if (clean.isEmpty() || segments.any { it == ".." }) {
      return VasdkResult.Failure(VasdkError.Validation("Invalid relative file path: $relativePath"))
    }
    val target = File(rootDir, clean)
    val rootCanonical = rootDir.canonicalPath
    val targetCanonical = target.canonicalPath
    if (!targetCanonical.startsWith(rootCanonical + File.separator) && targetCanonical != rootCanonical) {
      return VasdkResult.Failure(VasdkError.Validation("Path escapes sandbox root: $relativePath"))
    }
    return VasdkResult.Success(target)
  }

  fun writeBytes(relativePath: String, bytes: ByteArray): VasdkResult<File> =
    resolveSafe(relativePath).flatMap { target ->
      runCatchingVasdk(errorMapper = { VasdkError.Io("Failed to write $relativePath: ${it.message}", cause = it) }) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        FileOutputStream(tmp).use { it.write(bytes) }
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
          tmp.copyTo(target, overwrite = true)
          tmp.delete()
        }
        target
      }
    }

  fun writeText(relativePath: String, content: String): VasdkResult<File> =
    writeBytes(relativePath, content.toByteArray(Charsets.UTF_8))

  fun readBytes(relativePath: String): VasdkResult<ByteArray> =
    resolveSafe(relativePath).flatMap { target ->
      if (!target.exists()) {
        VasdkResult.Failure(VasdkError.Io("File not found: $relativePath", code = "VASDK_NOT_FOUND"))
      } else {
        runCatchingVasdk(errorMapper = { VasdkError.Io("Failed to read $relativePath: ${it.message}", cause = it) }) {
          target.readBytes()
        }
      }
    }

  fun readText(relativePath: String): VasdkResult<String> =
    readBytes(relativePath).map { it.toString(Charsets.UTF_8) }

  fun delete(relativePath: String): Boolean {
    val target = resolveSafe(relativePath).getOrNull() ?: return false
    return target.exists() && target.delete()
  }

  fun listFiles(subdir: String = ""): List<String> {
    val dir = if (subdir.isBlank()) rootDir else (resolveSafe(subdir).getOrNull() ?: return emptyList())
    if (!dir.exists() || !dir.isDirectory) return emptyList()
    return dir.listFiles()?.map { it.name }?.sorted().orEmpty()
  }
}

/**
 * Bounded LRU disk cache with per-entry TTL expiration and deterministic size eviction.
 */
class VasdkDiskCache(
  private val directory: File,
  private val maxBytes: Long = 16L * 1024L * 1024L,
  private val defaultTtlMs: Long = 0L,
) {
  init {
    require(maxBytes > 0L) { "maxBytes must be > 0" }
    directory.mkdirs()
  }

  private fun cacheFilename(key: String): String {
    val digest = java.security.MessageDigest.getInstance("SHA-256")
      .digest(key.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
  }

  @Synchronized
  fun put(key: String, bytes: ByteArray, ttlMs: Long = defaultTtlMs): VasdkResult<Unit> = runCatchingVasdk(
    errorMapper = { VasdkError.Io("DiskCache write error: ${it.message}", cause = it) },
  ) {
    val safe = cacheFilename(key)
    val dataFile = File(directory, "$safe.bin")
    val metaFile = File(directory, "$safe.meta")
    val dataTmp = File(directory, "$safe.bin.tmp")
    val metaTmp = File(directory, "$safe.meta.tmp")
    val expiresAt = if (ttlMs > 0L) System.currentTimeMillis() + ttlMs else Long.MAX_VALUE
    FileOutputStream(dataTmp).use { it.write(bytes) }
    metaTmp.writeText(expiresAt.toString())
    replaceAtomically(dataTmp, dataFile)
    replaceAtomically(metaTmp, metaFile)
    val now = System.currentTimeMillis()
    dataFile.setLastModified(now)
    trimToSize()
  }

  private fun replaceAtomically(tmp: File, target: File) {
    if (target.exists()) target.delete()
    if (!tmp.renameTo(target)) {
      tmp.copyTo(target, overwrite = true)
      tmp.delete()
    }
  }

  @Synchronized
  fun get(key: String): ByteArray? {
    val safe = cacheFilename(key)
    val dataFile = File(directory, "$safe.bin")
    val metaFile = File(directory, "$safe.meta")
    if (!dataFile.exists()) return null

    val expiresAt = if (metaFile.exists()) {
      metaFile.readText().trim().toLongOrNull() ?: Long.MAX_VALUE
    } else {
      Long.MAX_VALUE
    }
    if (System.currentTimeMillis() > expiresAt) {
      dataFile.delete()
      metaFile.delete()
      return null
    }
    dataFile.setLastModified(System.currentTimeMillis())
    return dataFile.readBytes()
  }

  @Synchronized
  fun remove(key: String) {
    val safe = cacheFilename(key)
    File(directory, "$safe.bin").delete()
    File(directory, "$safe.meta").delete()
  }

  @Synchronized
  fun currentSizeBytes(): Long =
    directory.listFiles()?.filter { it.name.endsWith(".bin") }?.sumOf { it.length() } ?: 0L

  @Synchronized
  fun clear() {
    directory.listFiles()?.forEach { it.delete() }
  }

  private fun trimToSize() {
    var total = currentSizeBytes()
    if (total <= maxBytes) return
    val bins = directory.listFiles { _, name -> name.endsWith(".bin") }
      ?.sortedBy { it.lastModified() }
      .orEmpty()
    for (bin in bins) {
      if (total <= maxBytes) break
      val len = bin.length()
      val meta = File(directory, bin.nameWithoutExtension + ".meta")
      if (bin.delete()) {
        meta.delete()
        total -= len
      }
    }
  }
}

enum class VasdkLoadPhase {
  IDLE,
  LOADING_INITIAL,
  APPENDING,
  EMPTY,
  ERROR,
}

data class VasdkPage<K, V>(
  val items: List<V>,
  val nextKey: K? = null,
)

data class VasdkPagingState<V>(
  val items: List<V> = emptyList(),
  val isLoading: Boolean = false,
  val hasMore: Boolean = true,
  val error: VasdkError? = null,
  val phase: VasdkLoadPhase = VasdkLoadPhase.IDLE,
  val isRefreshing: Boolean = false,
) {
  val hasError: Boolean get() = error != null
}

/**
 * Lightweight, independent cursor/offset pagination controller emitting snapshots via VasdkObservable.
 */
class VasdkPager<K, V>(
  private val initialKey: K,
  private val loader: (key: K) -> VasdkResult<VasdkPage<K, V>>,
) {
  private var nextKey: K? = initialKey
  private val stateInternal = VasdkMutableState(VasdkPagingState<V>())
  val state: VasdkObservable<VasdkPagingState<V>> = stateInternal

  @Synchronized
  fun loadNextPage(): VasdkResult<VasdkPagingState<V>> {
    val key = nextKey ?: return VasdkResult.Success(stateInternal.value)
    if (stateInternal.value.isLoading) return VasdkResult.Success(stateInternal.value)

    val phase = if (stateInternal.value.items.isEmpty()) VasdkLoadPhase.LOADING_INITIAL else VasdkLoadPhase.APPENDING
    stateInternal.update { it.copy(isLoading = true, error = null, phase = phase) }
    val result = loader(key)
    return when (result) {
      is VasdkResult.Success -> {
        nextKey = result.value.nextKey
        val combined = stateInternal.value.items + result.value.items
        val updated = stateInternal.value.copy(
          items = combined,
          isLoading = false,
          hasMore = nextKey != null,
          error = null,
          phase = if (combined.isEmpty()) VasdkLoadPhase.EMPTY else VasdkLoadPhase.IDLE,
          isRefreshing = false,
        )
        stateInternal.set(updated)
        VasdkResult.Success(updated)
      }
      is VasdkResult.Failure -> {
        val updated = stateInternal.value.copy(
          isLoading = false,
          error = result.error,
          phase = VasdkLoadPhase.ERROR,
          isRefreshing = false,
        )
        stateInternal.set(updated)
        VasdkResult.Failure(result.error)
      }
    }
  }

  @Synchronized
  fun retry(): VasdkResult<VasdkPagingState<V>> {
    if (!stateInternal.value.hasError) return VasdkResult.Success(stateInternal.value)
    return loadNextPage()
  }

  @Synchronized
  fun refresh(): VasdkResult<VasdkPagingState<V>> {
    val previousState = stateInternal.value
    stateInternal.update {
      it.copy(
        isLoading = true,
        isRefreshing = true,
        error = null,
        phase = VasdkLoadPhase.LOADING_INITIAL,
      )
    }
    return when (val result = loader(initialKey)) {
      is VasdkResult.Success -> {
        nextKey = result.value.nextKey
        val fresh = result.value.items
        val updated = VasdkPagingState(
          items = fresh,
          isLoading = false,
          hasMore = nextKey != null,
          error = null,
          phase = if (fresh.isEmpty()) VasdkLoadPhase.EMPTY else VasdkLoadPhase.IDLE,
          isRefreshing = false,
        )
        stateInternal.set(updated)
        VasdkResult.Success(updated)
      }
      is VasdkResult.Failure -> {
        val updated = previousState.copy(
          isLoading = false,
          isRefreshing = false,
          error = result.error,
          phase = VasdkLoadPhase.ERROR,
        )
        stateInternal.set(updated)
        VasdkResult.Failure(result.error)
      }
    }
  }

  @Synchronized
  fun reset() {
    nextKey = initialKey
    stateInternal.set(VasdkPagingState())
  }
}
