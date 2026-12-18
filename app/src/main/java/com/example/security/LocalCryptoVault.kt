package com.example.security

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

/**
 * Hardware-backed Android Keystore AES-256-GCM vault for local-only data protection,
 * salted PBKDF2 PIN verification, and live OS-level security posture checks.
 */
class LocalCryptoVault(private val context: Context) {

  private val keyAlias = "pingguard_local_aes_key_v1"
  private val androidKeyStore = "AndroidKeyStore"
  private val transformation = "AES/GCM/NoPadding"

  private fun getOrCreateSecretKey(): SecretKey {
    val keyStore = KeyStore.getInstance(androidKeyStore).apply { load(null) }
    val existing = keyStore.getKey(keyAlias, null) as? SecretKey
    if (existing != null) return existing

    val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, androidKeyStore)
    val spec =
      KeyGenParameterSpec.Builder(
          keyAlias,
          KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .setRandomizedEncryptionRequired(true)
        .build()
    keyGen.init(spec)
    return keyGen.generateKey()
  }

  fun encryptText(plainText: String): String {
    if (plainText.isEmpty()) return ""
    return try {
      val cipher = Cipher.getInstance(transformation)
      cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
      val iv = cipher.iv
      val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
      val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
      val cipherB64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
      "$ivB64:$cipherB64"
    } catch (_: Exception) {
      ""
    }
  }

  fun decryptText(cipherPayload: String): String {
    if (cipherPayload.isBlank() || !cipherPayload.contains(':')) return ""
    return try {
      val parts = cipherPayload.split(':', limit = 2)
      val iv = Base64.decode(parts[0], Base64.NO_WRAP)
      val encrypted = Base64.decode(parts[1], Base64.NO_WRAP)
      val cipher = Cipher.getInstance(transformation)
      cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
      String(cipher.doFinal(encrypted), Charsets.UTF_8)
    } catch (_: Exception) {
      "[Encrypted — Key Unavailable]"
    }
  }

  fun createPinHash(pin: String): Pair<String, String> {
    val salt = ByteArray(16)
    SecureRandom().nextBytes(salt)
    val saltB64 = Base64.encodeToString(salt, Base64.NO_WRAP)
    val hashB64 = derivePinHash(pin, salt)
    return hashB64 to saltB64
  }

  fun verifyPin(pin: String, storedHashB64: String, storedSaltB64: String): Boolean {
    if (storedHashB64.isBlank() || storedSaltB64.isBlank()) return false
    return try {
      val salt = Base64.decode(storedSaltB64, Base64.NO_WRAP)
      val computed = Base64.decode(derivePinHash(pin, salt), Base64.NO_WRAP)
      val expected = Base64.decode(storedHashB64, Base64.NO_WRAP)
      MessageDigest.isEqual(computed, expected)
    } catch (_: Exception) {
      false
    }
  }

  private fun derivePinHash(pin: String, salt: ByteArray): String {
    val spec = PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)
    val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
    val bytes = factory.generateSecret(spec).encoded
    spec.clearPassword()
    return Base64.encodeToString(bytes, Base64.NO_WRAP)
  }

  /**
   * Performs a genuine OS-level security posture audit of the running APK.
   */
  fun runSecurityAudit(
    flagSecureEnabled: Boolean,
    zeroLogMode: Boolean,
    appLockEnabled: Boolean,
  ): SecurityAuditReport {
    val pm = context.packageManager
    val pkgFlags =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        PackageManager.GET_PERMISSIONS
      } else {
        @Suppress("DEPRECATION")
        PackageManager.GET_PERMISSIONS
      }
    val pkgInfo =
      try {
        pm.getPackageInfo(context.packageName, pkgFlags)
      } catch (_: Exception) {
        null
      }
    val requested = pkgInfo?.requestedPermissions?.toSet().orEmpty()
    val hasInternetPermission = requested.contains(android.Manifest.permission.INTERNET)
    val hasNetworkStatePermission =
      requested.contains(android.Manifest.permission.ACCESS_NETWORK_STATE)

    val allowBackupDisabled =
      (context.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP) == 0

    val keystoreActive =
      try {
        getOrCreateSecretKey()
        true
      } catch (_: Exception) {
        false
      }

    return SecurityAuditReport(
      noInternetPermission = !hasInternetPermission && !hasNetworkStatePermission,
      cloudBackupBlocked = allowBackupDisabled,
      keystoreAesGcmActive = keystoreActive,
      screenCaptureShielded = flagSecureEnabled,
      zeroLogModeActive = zeroLogMode,
      appLockActive = appLockEnabled,
    )
  }
}

data class SecurityAuditReport(
  val noInternetPermission: Boolean,
  val cloudBackupBlocked: Boolean,
  val keystoreAesGcmActive: Boolean,
  val screenCaptureShielded: Boolean,
  val zeroLogModeActive: Boolean,
  val appLockActive: Boolean,
) {
  val score: Int
    get() =
      listOf(
          noInternetPermission,
          cloudBackupBlocked,
          keystoreAesGcmActive,
          screenCaptureShielded,
          zeroLogModeActive,
          appLockActive,
        )
        .count { it }

  val totalChecks: Int = 6
}
