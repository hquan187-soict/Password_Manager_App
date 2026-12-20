package com.example.password_manager_app.security

import android.util.Base64
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object BackupCrypto {
    private const val CURRENT_ITERATIONS = 210_000
    private const val LEGACY_ITERATIONS = 100_000
    private const val KEY_LENGTH = 256
    private const val SALT_LENGTH = 16
    private const val IV_LENGTH = 12
    private const val GCM_TAG_LENGTH = 128
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    data class EncryptedBackup(
        val salt: String,
        val iv: String,
        val data: String
    )

    fun encrypt(plainText: String, masterPassword: String): EncryptedBackup {
        val salt = ByteArray(SALT_LENGTH).also { SecureRandom().nextBytes(it) }
        val key = deriveKey(masterPassword, salt, CURRENT_ITERATIONS)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return EncryptedBackup(
            salt = Base64.encodeToString(salt, Base64.NO_WRAP),
            iv = Base64.encodeToString(iv, Base64.NO_WRAP),
            data = Base64.encodeToString(encrypted, Base64.NO_WRAP)
        )
    }

    fun decrypt(backup: EncryptedBackup, masterPassword: String): String {
        val salt = Base64.decode(backup.salt, Base64.NO_WRAP)
        val iv = Base64.decode(backup.iv, Base64.NO_WRAP)
        val encryptedData = Base64.decode(backup.data, Base64.NO_WRAP)
        return try {
            val key = deriveKey(masterPassword, salt, CURRENT_ITERATIONS)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH, iv))
            String(cipher.doFinal(encryptedData), Charsets.UTF_8)
        } catch (_: javax.crypto.AEADBadTagException) {
            val legacyKey = deriveKey(masterPassword, salt, LEGACY_ITERATIONS)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, legacyKey, GCMParameterSpec(GCM_TAG_LENGTH, iv))
            String(cipher.doFinal(encryptedData), Charsets.UTF_8)
        }
    }

    private fun deriveKey(password: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, KEY_LENGTH)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val keyBytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(keyBytes, "AES")
    }
}
