package com.example.password_manager_app.security

import androidx.lifecycle.MutableLiveData

class LockManager(private val prefs: AppPreferences) {

    val isLocked = MutableLiveData(true)
    var backgroundedAt: Long = 0L

    fun lock() {
        isLocked.postValue(true)
    }

    fun unlock() {
        isLocked.postValue(false)
        backgroundedAt = 0L
    }

    fun shouldLockNow(): Boolean {
        if (isLocked.value == true) return true
        val timeout = prefs.getAutoLockTimeout()
        if (timeout == AppPreferences.AUTO_LOCK_IMMEDIATE) return backgroundedAt > 0L
        if (backgroundedAt == 0L) return false
        return System.currentTimeMillis() - backgroundedAt >= timeout
    }
}
