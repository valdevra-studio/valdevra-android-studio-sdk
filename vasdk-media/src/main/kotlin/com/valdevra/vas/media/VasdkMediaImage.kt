package com.valdevra.vas.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import com.valdevra.vas.concurrency.VasdkDispatchers
import com.valdevra.vas.concurrency.VasdkTask
import com.valdevra.vas.concurrency.VasdkTaskScheduler
import com.valdevra.vas.concurrency.VasdkTaskToken
import com.valdevra.vas.core.VasdkDiagnostics
import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkResult
import com.valdevra.vas.core.runCatchingVasdk
import com.valdevra.vas.data.VasdkDiskCache
import com.valdevra.vas.data.VasdkMemoryCache
import com.valdevra.vas.network.VasdkHttpClient
import com.valdevra.vas.network.VasdkHttpRequest
import java.io.ByteArrayInputStream
import java.io.File

/**
 * Native memory-safe Bitmap decoder with power-of-two downsampling and EXIF orientation normalization.
 */
object VasdkBitmapDecoder {

  fun decodeSampled(
    bytes: ByteArray,
    maxWidthPx: Int = 1024,
    maxHeightPx: Int = 1024,
    config: Bitmap.Config = Bitmap.Config.ARGB_8888,
  ): VasdkResult<Bitmap> = runCatchingVasdk(
    errorMapper = { VasdkError.Io("Bitmap decode failed: ${it.message}", cause = it) },
  ) {
    val orientation = runCatching {
      ByteArrayInputStream(bytes).use { stream ->
        ExifInterface(stream).getAttributeInt(
          ExifInterface.TAG_ORIENTATION,
          ExifInterface.ORIENTATION_NORMAL,
        )
      }
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxWidthPx, maxHeightPx)
    val opts = BitmapFactory.Options().apply {
      inSampleSize = sampleSize
      inPreferredConfig = config
    }
    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
      ?: throw IllegalStateException("BitmapFactory returned null")
    transformForExif(decoded, orientation)
  }

  fun transformForExif(bitmap: Bitmap, orientation: Int): Bitmap {
    val matrix = Matrix()
    when (orientation) {
      ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
      ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
      ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
      ExifInterface.ORIENTATION_TRANSPOSE -> {
        matrix.setRotate(90f)
        matrix.postScale(-1f, 1f)
      }
      ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
      ExifInterface.ORIENTATION_TRANSVERSE -> {
        matrix.setRotate(-90f)
        matrix.postScale(-1f, 1f)
      }
      ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
      else -> return bitmap
    }
    val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    if (rotated !== bitmap) {
      bitmap.recycle()
    }
    return rotated
  }

  fun decodeFile(
    file: File,
    maxWidthPx: Int = 1024,
    maxHeightPx: Int = 1024,
  ): VasdkResult<Bitmap> {
    if (!file.exists() || !file.isFile) {
      return VasdkResult.Failure(VasdkError.Io("Image file missing: ${file.absolutePath}", code = "VASDK_NOT_FOUND"))
    }
    return runCatchingVasdk(
      errorMapper = { VasdkError.Io("Failed reading image file '${file.name}': ${it.message}", cause = it) },
    ) {
      file.readBytes()
    }.flatMap { bytes ->
      decodeSampled(bytes, maxWidthPx, maxHeightPx)
    }
  }

  fun calculateInSampleSize(srcW: Int, srcH: Int, reqW: Int, reqH: Int): Int {
    if (srcW <= 0 || srcH <= 0 || reqW <= 0 || reqH <= 0) return 1
    var inSampleSize = 1
    if (srcH > reqH || srcW > reqW) {
      val halfH = srcH / 2
      val halfW = srcW / 2
      while ((halfH / inSampleSize) >= reqH && (halfW / inSampleSize) >= reqW) {
        inSampleSize *= 2
      }
    }
    return inSampleSize
  }
}

/**
 * Independent native image loader combining VasdkMemoryCache, VasdkDiskCache, VasdkHttpClient, and VasdkBitmapDecoder.
 */
class VasdkImageLoader(
  context: Context,
  private val httpClient: VasdkHttpClient = VasdkHttpClient(),
  memoryMaxEntries: Int = 64,
  diskMaxBytes: Long = 24L * 1024L * 1024L,
) {
  private val memoryCache = VasdkMemoryCache<String, Bitmap>(maxEntries = memoryMaxEntries)
  private val diskCache = VasdkDiskCache(
    directory = File((context.applicationContext ?: context).cacheDir, "vasdk_image_cache"),
    maxBytes = diskMaxBytes,
  )

  fun loadSync(
    url: String,
    maxWidthPx: Int = 1024,
    maxHeightPx: Int = 1024,
    token: VasdkTaskToken = VasdkTaskToken(),
  ): VasdkResult<Bitmap> {
    if (token.isCancelled) return VasdkResult.Failure(VasdkError.Cancelled())
    val cacheKey = "$url#${maxWidthPx}x$maxHeightPx"

    memoryCache.get(cacheKey)?.let {
      VasdkDiagnostics.increment("media.image_mem_hit")
      return VasdkResult.Success(it)
    }

    diskCache.get(cacheKey)?.let { diskBytes ->
      val decoded = VasdkBitmapDecoder.decodeSampled(diskBytes, maxWidthPx, maxHeightPx)
      if (decoded is VasdkResult.Success) {
        memoryCache.put(cacheKey, decoded.value)
        VasdkDiagnostics.increment("media.image_disk_hit")
        return decoded
      }
    }

    val response = httpClient.execute(VasdkHttpRequest.get(url), token)
    return response.flatMap { resp ->
      VasdkBitmapDecoder.decodeSampled(resp.body, maxWidthPx, maxHeightPx).onSuccess { bmp ->
        diskCache.put(cacheKey, resp.body)
        memoryCache.put(cacheKey, bmp)
        VasdkDiagnostics.increment("media.image_net_fetch")
      }
    }
  }

  fun loadAsync(
    url: String,
    maxWidthPx: Int = 1024,
    maxHeightPx: Int = 1024,
    token: VasdkTaskToken = VasdkTaskToken(),
  ): VasdkTask<Bitmap> = VasdkTaskScheduler.launch(VasdkDispatchers.io, token) {
    loadSync(url, maxWidthPx, maxHeightPx, token).getOrThrow()
  }

  fun clearCaches() {
    memoryCache.clear()
    diskCache.clear()
  }
}
