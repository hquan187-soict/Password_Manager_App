package com.example.password_manager_app.utils

import java.security.MessageDigest

object SHA1Helper {
    fun hash(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1")
        val bytes = digest.digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02X".format(it) }
    }

    fun getPrefix(hash: String): String = hash.take(5)
    fun getSuffix(hash: String): String = hash.drop(5)
}
