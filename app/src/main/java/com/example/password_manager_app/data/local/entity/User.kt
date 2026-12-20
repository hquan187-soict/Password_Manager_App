package com.example.password_manager_app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "users", indices = [Index(value = ["username"], unique = true)])
data class User(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,
    val username: String,
    val passwordHash: String,
    val salt: String,
    val role: String = ROLE_USER,
    val dekEncrypted: String,
    val dekIv: String,
    val dekSalt: String,
    val encryptionIterations: Int = 100_000,
    val bioDekEncrypted: String? = null,
    val bioDekIv: String? = null,
    // Khôi phục mật khẩu bằng câu hỏi bảo mật.
    // securityAnswerHash/Salt: để verify đáp án.
    // recoveryDek*: DEK được bọc bằng đáp án (giống pattern bioDek) để re-wrap khi reset.
    val securityQuestion: String? = null,
    val securityAnswerHash: String? = null,
    val securityAnswerSalt: String? = null,
    val recoveryDekEncrypted: String? = null,
    val recoveryDekIv: String? = null,
    val recoveryDekSalt: String? = null,
    // Passkey 6 số (cài trong Settings): DEK được bọc bằng passkey
    // để mở khóa nhanh ở màn khóa thay cho master password.
    val passkeyDekEncrypted: String? = null,
    val passkeyDekIv: String? = null,
    val passkeyDekSalt: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val displayName: String? = null,
    val avatarColor: Int = 0
) {
    companion object {
        const val ROLE_ADMIN = "ADMIN"
        const val ROLE_USER = "USER"
    }
}
