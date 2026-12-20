package com.example.password_manager_app.utils

import java.security.SecureRandom

object PasswordGenerator {

    private const val UPPER  = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private const val LOWER  = "abcdefghijklmnopqrstuvwxyz"
    private const val DIGITS = "0123456789"
    private val SPECIAL = PasswordStrengthEvaluator.SPECIAL_CHARS

    private val random = SecureRandom()

    fun generate(
        length: Int,
        useUpper: Boolean,
        useLower: Boolean,
        useDigits: Boolean,
        useSpecial: Boolean
    ): String? {
        val pools = buildList {
            if (useUpper)   add(UPPER)
            if (useLower)   add(LOWER)
            if (useDigits)  add(DIGITS)
            if (useSpecial) add(SPECIAL)
        }
        if (length <= 0) return null
        if (pools.isEmpty()) return null
        if (length < pools.size) return null

        val fullPool = pools.joinToString("")

        val mandatory = pools.map { pool -> pool[random.nextInt(pool.length)] }.toMutableList()
        val remaining = List(length - mandatory.size) { fullPool[random.nextInt(fullPool.length)] }

        val result = (mandatory + remaining).toMutableList()
        result.shuffle(random)
        return result.joinToString("")
    }
}
