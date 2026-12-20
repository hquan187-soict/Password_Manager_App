package com.example.password_manager_app.security

import android.content.Context

class AppPreferences(context: Context) {

    companion object {
        const val AUTO_LOCK_IMMEDIATE = -1L
        const val AUTO_LOCK_30S = 30_000L
        const val AUTO_LOCK_1MIN = 60_000L
        const val AUTO_LOCK_5MIN = 300_000L
        const val AUTO_LOCK_NEVER = 0L

        const val CLIPBOARD_15S = 15_000L
        const val CLIPBOARD_30S = 30_000L
        const val CLIPBOARD_60S = 60_000L
        const val CLIPBOARD_NEVER = 0L

        const val THEME_SYSTEM = 0
        const val THEME_LIGHT = 1
        const val THEME_DARK = 2

        private const val KEY_AUTO_LOCK_TIMEOUT = "auto_lock_timeout"
        private const val KEY_CLIPBOARD_TIMEOUT = "clipboard_timeout"
        private const val KEY_THEME = "app_theme"
        private const val KEY_FAILED_ATTEMPTS = "failed_login_attempts"
        private const val KEY_LOCKOUT_UNTIL = "lockout_until"
        const val MAX_FAILED_ATTEMPTS = 5
        const val LOCKOUT_DURATION_MS = 600_000L
    }

    private val prefs = context.getSharedPreferences("pm_prefs", Context.MODE_PRIVATE)

    fun getAutoLockTimeout(): Long = prefs.getLong(KEY_AUTO_LOCK_TIMEOUT, AUTO_LOCK_IMMEDIATE)

    fun setAutoLockTimeout(ms: Long) = prefs.edit().putLong(KEY_AUTO_LOCK_TIMEOUT, ms).apply()

    fun getClipboardTimeout(): Long = prefs.getLong(KEY_CLIPBOARD_TIMEOUT, CLIPBOARD_30S)

    fun setClipboardTimeout(ms: Long) = prefs.edit().putLong(KEY_CLIPBOARD_TIMEOUT, ms).apply()

    fun getTheme(): Int = prefs.getInt(KEY_THEME, THEME_SYSTEM)

    fun setTheme(theme: Int) = prefs.edit().putInt(KEY_THEME, theme).apply()

    fun getFailedAttempts(): Int = prefs.getInt(KEY_FAILED_ATTEMPTS, 0)

    fun incrementFailedAttempts() {
        val attempts = getFailedAttempts() + 1
        prefs.edit().putInt(KEY_FAILED_ATTEMPTS, attempts).apply()
        if (attempts >= MAX_FAILED_ATTEMPTS) {
            prefs.edit().putLong(KEY_LOCKOUT_UNTIL, System.currentTimeMillis() + LOCKOUT_DURATION_MS).apply()
        }
    }

    fun getProgressiveDelayMs(): Long {
        val attempts = getFailedAttempts()
        if (attempts < 3 || attempts >= MAX_FAILED_ATTEMPTS) return 0L
        // 3 -> 2s, 4 -> 4s
        return (1L shl (attempts - 2)) * 1000L
    }

    fun resetFailedAttempts() {
        prefs.edit()
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putLong(KEY_LOCKOUT_UNTIL, 0L)
            .apply()
    }

    fun getLockoutRemainingMs(): Long {
        val until = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
        if (until == 0L) return 0L
        val remaining = until - System.currentTimeMillis()
        if (remaining <= 0L) {
            resetFailedAttempts()
            return 0L
        }
        return remaining
    }

    fun isLockedOut(): Boolean = getLockoutRemainingMs() > 0L

    fun clearAll() = prefs.edit().clear().apply()
}
