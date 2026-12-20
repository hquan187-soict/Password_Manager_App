package com.example.password_manager_app

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.example.password_manager_app.security.AppPreferences
import com.example.password_manager_app.security.CryptoManager
import com.example.password_manager_app.security.LockManager

class PasswordManagerApp : Application(), DefaultLifecycleObserver {

    companion object {
        lateinit var lockManager: LockManager
        lateinit var appPreferences: AppPreferences
        lateinit var cryptoManager: CryptoManager
    }

    override fun onCreate() {
        super<Application>.onCreate()
        appPreferences = AppPreferences(this)
        lockManager = LockManager(appPreferences)
        cryptoManager = CryptoManager(this)
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
    }

    override fun onStop(owner: LifecycleOwner) {
        lockManager.backgroundedAt = System.currentTimeMillis()
        if (appPreferences.getAutoLockTimeout() == AppPreferences.AUTO_LOCK_IMMEDIATE) {
            lockManager.lock()
            cryptoManager.lock()
        }
    }
}
