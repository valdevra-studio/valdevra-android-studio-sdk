package com.valdevra.vas.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VasdkSecurityTest {

  @Test
  fun `aes gcm cipher encrypts, decrypts, and rejects tampered ciphertext`() {
    val key = VasdkAesGcmCipher.generateInMemoryAes256Key()
    val cipher = VasdkAesGcmCipher { key }

    val encrypted = cipher.encryptString("valdevra-secret").getOrThrow()
    val decrypted = cipher.decryptString(encrypted).getOrThrow()
    assertEquals("valdevra-secret", decrypted)

    val tampered = encrypted.dropLast(2) + "AA"
    assertTrue(cipher.decryptString(tampered).isFailure)
  }

  @Test
  fun `hashing and input validators enforce security constraints`() {
    val hash = VasdkHashing.sha256Hex("vasdk")
    assertEquals(64, hash.length)
    assertTrue(VasdkInputValidator.isValidHttpsUrl("https://valdevra.dev/sdk"))
    assertFalse(VasdkInputValidator.isValidHttpsUrl("http://insecure.example"))
    assertEquals("etc_passwd", VasdkInputValidator.sanitizeFilename("../etc/passwd"))

    val secret = byteArrayOf(10, 20, 30)
    VasdkHashing.wipe(secret)
    assertTrue(secret.all { it == 0.toByte() })

    val key = VasdkAesGcmCipher.generateInMemoryAes256Key()
    val cipher = VasdkAesGcmCipher { key }
    val badIvPayload = android.util.Base64.encodeToString(byteArrayOf(1, 2, 3), android.util.Base64.NO_WRAP) + ":AAAA"
    assertTrue(cipher.decryptString(badIvPayload).isFailure)

    val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
    val securePrefs = VasdkSecurePreferences(context, "vasdk_sec_test", cipher)
    securePrefs.clear()
    assertTrue(securePrefs.putEncryptedString("api_token", "secret-123").isSuccess)
    assertTrue(securePrefs.putEncryptedInt("pin_retries", 3).isSuccess)
    assertTrue(securePrefs.putEncryptedBoolean("biometric_lock", true).isSuccess)
    assertTrue(securePrefs.contains("api_token"))
    assertEquals("secret-123", securePrefs.getDecryptedString("api_token").getOrThrow())
    assertEquals(3, securePrefs.getDecryptedInt("pin_retries").getOrThrow())
    assertEquals(true, securePrefs.getDecryptedBoolean("biometric_lock").getOrThrow())

    // Copying v2 ciphertext from one key to another key must fail AAD authentication
    val rawPrefs = context.getSharedPreferences("vasdk_sec_test", android.content.Context.MODE_PRIVATE)
    val copied = rawPrefs.getString("api_token", null)!!
    rawPrefs.edit().putString("swapped_key", copied).apply()
    assertTrue(securePrefs.getDecryptedString("swapped_key").isFailure)
  }

  @Test
  fun `biometric availability reports valid enum state on Android context`() {
    val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
    val availability = VasdkBiometricAuth.checkAvailability(context)
    assertTrue(availability in VasdkBiometricAvailability.entries)
  }
}

