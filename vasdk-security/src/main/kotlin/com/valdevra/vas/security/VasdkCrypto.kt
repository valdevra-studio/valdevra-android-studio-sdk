package com.valdevra.vas.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkResult
import com.valdevra.vas.core.runCatchingVasdk
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cryptographic hashing, HMAC, and constant-time comparison built on JCA primitives.
 */
object VasdkHashing {
  private val secureRandom = SecureRandom()

  fun sha256Hex(input: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(input)
    return digest.toHexString()
  }

  fun sha256Hex(input: String): String = sha256Hex(input.toByteArray(Charsets.UTF_8))

  fun hmacSha256Hex(key: ByteArray, data: ByteArray): VasdkResult<String> = runCatchingVasdk(
    errorMapper = { VasdkError.Security("HMAC computation failed: ${it.message}", cause = it) },
  ) {
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(key, "HmacSHA256"))
    mac.doFinal(data).toHexString()
  }

  fun secureRandomHex(byteCount: Int = 32): String {
    require(byteCount > 0) { "byteCount must be > 0" }
    val bytes = ByteArray(byteCount)
    secureRandom.nextBytes(bytes)
    return bytes.toHexString()
  }

  fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean = MessageDigest.isEqual(a, b)

  fun wipe(bytes: ByteArray) {
    bytes.fill(0)
  }

  private fun ByteArray.toHexString(): String = joinToString("") { "%02x".format(it) }
}

/**
 * AES-256-GCM symmetric cipher engine supporting both Android Keystore keys and ephemeral SecretKeys.
 */
class VasdkAesGcmCipher(
  private val keyProvider: () -> SecretKey,
) {
  fun encrypt(plaintext: ByteArray, associatedData: ByteArray? = null): VasdkResult<String> = runCatchingVasdk(
    errorMapper = { VasdkError.Security("AES-GCM encryption failed: ${it.message}", cause = it) },
  ) {
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, keyProvider())
    if (associatedData != null) {
      cipher.updateAAD(associatedData)
    }
    val iv = cipher.iv
    val ciphertext = cipher.doFinal(plaintext)
    val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
    val dataB64 = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
    "$ivB64:$dataB64"
  }

  fun decrypt(payload: String, associatedData: ByteArray? = null): VasdkResult<ByteArray> = runCatchingVasdk(
    errorMapper = { VasdkError.Security("AES-GCM decryption failed: ${it.message}", cause = it) },
  ) {
    val parts = payload.split(':')
    require(parts.size == 2) { "Malformed encrypted payload" }
    val iv = Base64.decode(parts[0], Base64.NO_WRAP)
    require(iv.size == GCM_IV_BYTES) { "Invalid GCM IV length: expected $GCM_IV_BYTES bytes, got ${iv.size}" }
    val ciphertext = Base64.decode(parts[1], Base64.NO_WRAP)
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.DECRYPT_MODE, keyProvider(), GCMParameterSpec(TAG_LENGTH_BITS, iv))
    if (associatedData != null) {
      cipher.updateAAD(associatedData)
    }
    cipher.doFinal(ciphertext)
  }

  fun encryptString(plaintext: String): VasdkResult<String> =
    encrypt(plaintext.toByteArray(Charsets.UTF_8))

  fun decryptString(payload: String): VasdkResult<String> =
    decrypt(payload).map { it.toString(Charsets.UTF_8) }

  companion object {
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val TAG_LENGTH_BITS = 128
    private const val GCM_IV_BYTES = 12

    fun generateInMemoryAes256Key(): SecretKey {
      val generator = KeyGenerator.getInstance("AES")
      generator.init(256)
      return generator.generateKey()
    }
  }
}

/**
 * Android Keystore-backed AES-256-GCM key manager.
 */
object VasdkKeyStore {
  private const val ANDROID_KEYSTORE = "AndroidKeyStore"

  fun getOrCreateAesKey(alias: String): VasdkResult<SecretKey> = runCatchingVasdk(
    errorMapper = { VasdkError.Security("Keystore key access failed for '$alias': ${it.message}", cause = it) },
  ) {
    val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    val existing = ks.getKey(alias, null) as? SecretKey
    if (existing != null) return@runCatchingVasdk existing

    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
    val spec = KeyGenParameterSpec.Builder(
      alias,
      KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
    )
      .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
      .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
      .setKeySize(256)
      .build()
    generator.init(spec)
    generator.generateKey()
  }

  fun hasKey(alias: String): Boolean = runCatching {
    val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    ks.containsAlias(alias)
  }.getOrDefault(false)

  fun deleteKey(alias: String): VasdkResult<Boolean> = runCatchingVasdk(
    errorMapper = { VasdkError.Security("Keystore delete failed for '$alias': ${it.message}", cause = it) },
  ) {
    val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    if (ks.containsAlias(alias)) {
      ks.deleteEntry(alias)
      true
    } else {
      false
    }
  }

  fun rotateKey(alias: String): VasdkResult<SecretKey> =
    deleteKey(alias).flatMap { getOrCreateAesKey(alias) }

  fun createKeystoreCipher(alias: String): VasdkResult<VasdkAesGcmCipher> =
    getOrCreateAesKey(alias).map { key -> VasdkAesGcmCipher { key } }
}

/**
 * Encrypted key-value preferences backed by Android Keystore AES-GCM.
 */
class VasdkSecurePreferences(
  context: Context,
  prefsName: String = "vasdk_secure_prefs",
  private val cipher: VasdkAesGcmCipher,
) {
  private val prefs =
    (context.applicationContext ?: context).getSharedPreferences(prefsName, Context.MODE_PRIVATE)

  fun putEncryptedString(key: String, value: String): VasdkResult<Unit> =
    cipher.encrypt(value.toByteArray(Charsets.UTF_8), associatedData = key.toByteArray(Charsets.UTF_8))
      .map { encrypted -> prefs.edit().putString(key, "v2:$encrypted").apply() }

  fun getDecryptedString(key: String): VasdkResult<String?> {
    val raw = prefs.getString(key, null) ?: return VasdkResult.Success(null)
    return if (raw.startsWith("v2:")) {
      cipher.decrypt(raw.removePrefix("v2:"), associatedData = key.toByteArray(Charsets.UTF_8))
        .map { it.toString(Charsets.UTF_8) }
    } else {
      cipher.decryptString(raw).map { it }
    }
  }

  fun putEncryptedInt(key: String, value: Int): VasdkResult<Unit> =
    putEncryptedString(key, value.toString())

  fun getDecryptedInt(key: String, defaultValue: Int = 0): VasdkResult<Int> =
    getDecryptedString(key).flatMap { raw ->
      if (raw == null) VasdkResult.Success(defaultValue)
      else raw.toIntOrNull()?.let { VasdkResult.Success(it) }
        ?: VasdkResult.Failure(VasdkError.Security("Corrupted encrypted int for key '$key'"))
    }

  fun putEncryptedBoolean(key: String, value: Boolean): VasdkResult<Unit> =
    putEncryptedString(key, value.toString())

  fun getDecryptedBoolean(key: String, defaultValue: Boolean = false): VasdkResult<Boolean> =
    getDecryptedString(key).map { raw -> raw?.toBooleanStrictOrNull() ?: defaultValue }

  fun contains(key: String): Boolean = prefs.contains(key)
  fun remove(key: String) = prefs.edit().remove(key).apply()
  fun clear() = prefs.edit().clear().apply()
}

/**
 * Input validation and sanitization helpers to prevent path traversal and malformed inputs.
 */
object VasdkInputValidator {
  private val SAFE_KEY_REGEX = Regex("^[A-Za-z0-9_.-]{1,64}$")
  private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

  fun isSafeIdentifier(value: String): Boolean = SAFE_KEY_REGEX.matches(value)

  fun isValidEmail(email: String): Boolean = EMAIL_REGEX.matches(email.trim())

  fun isValidHttpsUrl(url: String): Boolean =
    url.startsWith("https://", ignoreCase = true) && url.length > 10 && !url.contains(" ")

  fun sanitizeFilename(name: String): String =
    name.replace(Regex("[^A-Za-z0-9._-]"), "_").trimStart('.', '_').ifBlank { "file" }
}
