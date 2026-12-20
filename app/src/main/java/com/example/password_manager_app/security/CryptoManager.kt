package com.example.password_manager_app.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class DekPack(
    val encryptedDek: String,
    val iv: String,
    val salt: String
)

data class BiometricDekPack(
    val bioDekEncrypted: String,
    val bioDekIv: String
)

class CryptoManager(context: Context) {

    companion object {
        private const val BIO_KEY_ALIAS = "PasswordManagerBiometricKey"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_LENGTH = 128
        private const val PBKDF2_ITERATIONS = 210_000
        private const val KEY_LENGTH = 256
        private const val SALT_LENGTH = 16
        const val CURRENT_ITERATIONS = PBKDF2_ITERATIONS
    }

    @Volatile
    private var dekBytes: ByteArray? = null

    fun isUnlocked(): Boolean {
        return dekBytes != null
    }

    fun initializeDek(masterPassword: String): DekPack {
        val dek = ByteArray(32)
        SecureRandom().nextBytes(dek)
        dekBytes = dek
        return wrapDekWithPassword(dek, masterPassword)
    }

    fun unlockWithPassword(masterPassword: String, encryptedDek: String, iv: String, salt: String, iterations: Int = PBKDF2_ITERATIONS) {
        dekBytes = unwrapDekWithPassword(masterPassword, encryptedDek, iv, salt, iterations)
    }

    fun getDekCopy(): ByteArray {
        return dekBytes?.copyOf() ?: throw SecurityException("CryptoManager is locked")
    }

    fun lock() {
        dekBytes?.let { it.fill(0) }
        dekBytes = null
    }

    fun encrypt(plainText: String): Pair<String, String> {
        val dek = dekBytes ?: throw SecurityException("CryptoManager is locked")
        val key = SecretKeySpec(dek, "AES")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return Pair(
            Base64.encodeToString(encrypted, Base64.DEFAULT),
            Base64.encodeToString(iv, Base64.DEFAULT)
        )
    }

    fun decrypt(encryptedText: String, ivString: String): String {
        val dek = dekBytes ?: throw SecurityException("CryptoManager is locked")
        val key = SecretKeySpec(dek, "AES")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val iv = Base64.decode(ivString, Base64.DEFAULT)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH, iv))
        val decrypted = cipher.doFinal(Base64.decode(encryptedText, Base64.DEFAULT))
        return String(decrypted, Charsets.UTF_8)
    }

    // --- Master Password wrapping ---

    fun wrapDekWithPassword(dek: ByteArray, masterPassword: String): DekPack {
        val salt = ByteArray(SALT_LENGTH)
        SecureRandom().nextBytes(salt)
        val kek = deriveKeyFromPassword(masterPassword, salt)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, kek)
        val iv = cipher.iv
        val wrappedDek = cipher.doFinal(dek)
        return DekPack(
            encryptedDek = Base64.encodeToString(wrappedDek, Base64.NO_WRAP),
            iv = Base64.encodeToString(iv, Base64.NO_WRAP),
            salt = Base64.encodeToString(salt, Base64.NO_WRAP)
        )
    }

    fun unwrapDekWithPassword(masterPassword: String, encryptedDek: String, ivString: String, saltString: String, iterations: Int = PBKDF2_ITERATIONS): ByteArray {
        val wrappedDek = Base64.decode(encryptedDek, Base64.NO_WRAP)
        val iv = Base64.decode(ivString, Base64.NO_WRAP)
        val salt = Base64.decode(saltString, Base64.NO_WRAP)
        val kek = deriveKeyFromPassword(masterPassword, salt, iterations)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, kek, GCMParameterSpec(GCM_TAG_LENGTH, iv))
        return cipher.doFinal(wrappedDek)
    }

    fun changePassword(oldPassword: String, newPassword: String, encryptedDek: String, iv: String, salt: String, oldIterations: Int = PBKDF2_ITERATIONS): DekPack {
        val dek = unwrapDekWithPassword(oldPassword, encryptedDek, iv, salt, oldIterations)
        dekBytes = dek
        return wrapDekWithPassword(dek, newPassword)
    }

    private fun deriveKeyFromPassword(password: String, salt: ByteArray, iterations: Int = PBKDF2_ITERATIONS): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, KEY_LENGTH)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val keyBytes = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(keyBytes, "AES")
    }

    // --- Biometric wrapping (AndroidKeyStore) ---

    private fun getOrCreateBiometricKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        keyStore.getKey(BIO_KEY_ALIAS, null)?.let { return it as SecretKey }

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE
        )
        keyGenerator.init(
            KeyGenParameterSpec.Builder(
                BIO_KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setUserAuthenticationRequired(true)
                .setInvalidatedByBiometricEnrollment(true)
                .build()
        )
        return keyGenerator.generateKey()
    }

    fun getBiometricCipherForEncrypt(): Cipher {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateBiometricKey())
        return cipher
    }

    fun getBiometricCipherForDecrypt(bioDekIvString: String): Cipher {
        val iv = Base64.decode(bioDekIvString, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateBiometricKey(), GCMParameterSpec(GCM_TAG_LENGTH, iv))
        return cipher
    }

    fun enrollBiometric(cipher: Cipher): BiometricDekPack {
        val dek = dekBytes ?: throw SecurityException("CryptoManager is locked")
        val wrappedDek = cipher.doFinal(dek)
        return BiometricDekPack(
            bioDekEncrypted = Base64.encodeToString(wrappedDek, Base64.NO_WRAP),
            bioDekIv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        )
    }

    fun unlockWithBiometric(cipher: Cipher, bioDekEncrypted: String) {
        val wrappedDek = Base64.decode(bioDekEncrypted, Base64.NO_WRAP)
        dekBytes = cipher.doFinal(wrappedDek)
    }

    fun clearBiometricKey() {
        try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            keyStore.deleteEntry(BIO_KEY_ALIAS)
        } catch (_: Exception) { }
    }

    fun clearAll() {
        lock()
        clearBiometricKey()
    }
}
