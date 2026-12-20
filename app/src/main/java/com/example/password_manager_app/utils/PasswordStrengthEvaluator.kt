package com.example.password_manager_app.utils

enum class PasswordStrength { WEAK, MEDIUM, STRONG }

object PasswordStrengthEvaluator {

    const val SPECIAL_CHARS = "!@#\$%^&*()_+-=[]{}|;':\",./<>?"

    private val COMMON_PATTERNS = listOf(
        "123456", "password", "qwerty", "abc123", "111111",
        "123123", "admin", "letmein", "welcome", "monkey",
        "master", "dragon", "login", "princess", "football",
        "shadow", "sunshine", "trustno1", "iloveyou", "000000"
    )

    fun evaluate(password: String): PasswordStrength {
        if (password.length < 6) return PasswordStrength.WEAK

        val lower = password.lowercase()
        if (COMMON_PATTERNS.any { lower.contains(it) }) return PasswordStrength.WEAK

        if (isRepeatingChars(password)) return PasswordStrength.WEAK
        if (isSequentialChars(lower)) return PasswordStrength.WEAK

        var score = 0
        if (password.length >= 8) score++
        if (password.length >= 12) score++
        if (password.any { it.isUpperCase() }) score++
        if (password.any { it.isLowerCase() }) score++
        if (password.any { it.isDigit() }) score++
        if (password.any { it in SPECIAL_CHARS }) score++

        val uniqueRatio = password.toSet().size.toFloat() / password.length
        if (uniqueRatio < 0.4f) score--

        return when {
            score <= 2 -> PasswordStrength.WEAK
            score <= 4 -> PasswordStrength.MEDIUM
            else       -> PasswordStrength.STRONG
        }
    }

    private fun isRepeatingChars(password: String): Boolean {
        if (password.length < 4) return false
        return password.all { it == password[0] }
    }

    private fun isSequentialChars(password: String): Boolean {
        if (password.length < 4) return false
        val ascending = (1 until password.length).all {
            password[it].code - password[it - 1].code == 1
        }
        val descending = (1 until password.length).all {
            password[it - 1].code - password[it].code == 1
        }
        return ascending || descending
    }
}
