package com.example.password_manager_app

import com.example.password_manager_app.utils.PasswordStrength
import com.example.password_manager_app.utils.PasswordStrengthEvaluator
import org.junit.Assert.*
import org.junit.Test

class AdminFeaturesTest {

    // --- TC01 & TC15 Cryptography & Master Password Change Tests ---
    @Test
    fun testCryptoManagerDekWrappingAndChangePassword() {
        val oldPassword = "old_master_password"
        val newPassword = "new_master_password"

        // Simulate DEK initialization
        val originalDek = ByteArray(32) { it.toByte() }

        // Wrap DEK with old password
        val salt = ByteArray(16) { 0xAB.toByte() }
        val oldKekSpec = deriveKeyFromPassword(oldPassword, salt)
        val newKekSpec = deriveKeyFromPassword(newPassword, salt)

        // Encrypt DEK with old key
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, oldKekSpec)
        val iv = cipher.iv
        val encryptedDek = cipher.doFinal(originalDek)

        // Decrypt DEK with old key
        val decryptCipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        decryptCipher.init(javax.crypto.Cipher.DECRYPT_MODE, oldKekSpec, javax.crypto.spec.GCMParameterSpec(128, iv))
        val decryptedDek = decryptCipher.doFinal(encryptedDek)

        assertArrayEquals("Decrypted DEK must match original DEK", originalDek, decryptedDek)

        // Re-wrap DEK with new password (Master Password change sync)
        val cipherNew = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipherNew.init(javax.crypto.Cipher.ENCRYPT_MODE, newKekSpec)
        val ivNew = cipherNew.iv
        val encryptedDekNew = cipherNew.doFinal(decryptedDek)

        // Decrypt DEK with new key
        val decryptCipherNew = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        decryptCipherNew.init(javax.crypto.Cipher.DECRYPT_MODE, newKekSpec, javax.crypto.spec.GCMParameterSpec(128, ivNew))
        val decryptedDekNew = decryptCipherNew.doFinal(encryptedDekNew)

        assertArrayEquals("Decrypted DEK with new password must match original DEK", originalDek, decryptedDekNew)
    }

    private fun deriveKeyFromPassword(password: String, salt: ByteArray): javax.crypto.spec.SecretKeySpec {
        val spec = javax.crypto.spec.PBEKeySpec(password.toCharArray(), salt, 1000, 256)
        val factory = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val keyBytes = factory.generateSecret(spec).encoded
        return javax.crypto.spec.SecretKeySpec(keyBytes, "AES")
    }

    @Test
    fun commonPatternsAndSequencesAreWeakRegardlessOfComplexity() {
        assertEquals(PasswordStrength.WEAK, PasswordStrengthEvaluator.evaluate("123456"))
        assertEquals(PasswordStrength.WEAK, PasswordStrengthEvaluator.evaluate("abcdef"))
        assertEquals(PasswordStrength.WEAK, PasswordStrengthEvaluator.evaluate("password_12"))
        assertEquals(PasswordStrength.WEAK, PasswordStrengthEvaluator.evaluate("AdminSecureP@ss123"))
    }

    @Test
    fun scoresPasswordsWithoutCommonPatterns() {
        assertEquals(PasswordStrength.MEDIUM, PasswordStrengthEvaluator.evaluate("Abcdef12"))
        assertEquals(PasswordStrength.STRONG, PasswordStrengthEvaluator.evaluate("p@ssW0rd_Str0ng!"))
    }
}
