package com.example.password_manager_app.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.example.password_manager_app.data.local.entity.User

object SessionManager {
    private const val PREFS_NAME = "encrypted_session_prefs"
    private const val KEY_USER_ID = "user_id"
    private const val KEY_USERNAME = "username"
    private const val KEY_ROLE = "role"
    // User đăng nhập gần nhất — KHÔNG bị xóa khi logout, dùng cho đăng nhập
    // bằng vân tay ở màn đăng nhập.
    private const val KEY_LAST_USER_ID = "last_user_id"
    private const val KEY_DISPLAY_NAME = "display_name"
    private const val KEY_AVATAR_COLOR = "avatar_color"

    private var _currentUser: User? = null

    private fun getEncryptedPrefs(context: Context): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun login(context: Context, user: User) {
        _currentUser = user
        getEncryptedPrefs(context).edit()
            .putInt(KEY_USER_ID, user.id)
            .putString(KEY_USERNAME, user.username)
            .putString(KEY_ROLE, user.role)
            .putInt(KEY_LAST_USER_ID, user.id)
            .putString(KEY_DISPLAY_NAME, user.displayName)
            .putInt(KEY_AVATAR_COLOR, user.avatarColor)
            .apply()
    }

    fun logout(context: Context) {
        _currentUser = null
        // Giữ lại KEY_LAST_USER_ID để màn đăng nhập biết user gần nhất cho vân tay.
        val lastUserId = getEncryptedPrefs(context).getInt(KEY_LAST_USER_ID, -1)
        getEncryptedPrefs(context).edit()
            .clear()
            .putInt(KEY_LAST_USER_ID, lastUserId)
            .apply()
    }

    fun getLastLoggedInUserId(context: Context): Int {
        return getEncryptedPrefs(context).getInt(KEY_LAST_USER_ID, -1)
    }

    fun getCurrentUserId(context: Context): Int {
        if (_currentUser != null) return _currentUser!!.id
        return getEncryptedPrefs(context).getInt(KEY_USER_ID, -1)
    }

    fun getCurrentUsername(context: Context): String? {
        if (_currentUser != null) return _currentUser!!.username
        return getEncryptedPrefs(context).getString(KEY_USERNAME, null)
    }

    fun isAdmin(context: Context): Boolean {
        if (_currentUser != null) return _currentUser!!.role == User.ROLE_ADMIN
        return getEncryptedPrefs(context).getString(KEY_ROLE, null) == User.ROLE_ADMIN
    }

    fun isLoggedIn(context: Context): Boolean {
        return getCurrentUserId(context) != -1
    }

    fun setCurrentUser(user: User?) {
        _currentUser = user
    }

    fun getDisplayName(context: Context): String? {
        if (_currentUser != null) return _currentUser!!.displayName
        return getEncryptedPrefs(context).getString(KEY_DISPLAY_NAME, null)
    }

    fun getAvatarColor(context: Context): Int {
        if (_currentUser != null) return _currentUser!!.avatarColor
        return getEncryptedPrefs(context).getInt(KEY_AVATAR_COLOR, 0)
    }

    fun updateProfile(context: Context, displayName: String?, avatarColor: Int) {
        _currentUser = _currentUser?.copy(displayName = displayName, avatarColor = avatarColor)
        getEncryptedPrefs(context).edit()
            .putString(KEY_DISPLAY_NAME, displayName)
            .putInt(KEY_AVATAR_COLOR, avatarColor)
            .apply()
    }
}
