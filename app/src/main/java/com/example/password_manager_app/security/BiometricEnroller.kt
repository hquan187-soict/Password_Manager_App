package com.example.password_manager_app.security

import androidx.fragment.app.FragmentActivity
import com.example.password_manager_app.PasswordManagerApp
import com.example.password_manager_app.data.local.entity.User
import com.example.password_manager_app.data.repository.UserRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Bật mở khóa bằng vân tay cho [user]: bọc DEK (đang mở trong CryptoManager)
 * bằng khóa KeyStore yêu cầu sinh trắc học, rồi lưu vào DB.
 *
 * App KHÔNG lưu vân tay riêng — sau khi bật, BẤT KỲ vân tay nào đã cài
 * trong máy (Settings của điện thoại) đều mở khóa được.
 *
 * Luôn gọi [onDone] (thành công, bỏ qua hay lỗi) để caller điều hướng tiếp —
 * caller KHÔNG được finish() activity trước khi onDone chạy, nếu không
 * prompt bị giết và việc ghi DB bị hủy (lỗi enroll âm thầm trước đây).
 */
object BiometricEnroller {

    fun enrollIfAvailable(
        activity: FragmentActivity,
        user: User,
        userRepo: UserRepository,
        scope: CoroutineScope,
        onDone: () -> Unit
    ) {
        val crypto = PasswordManagerApp.cryptoManager
        val helper = BiometricHelper(activity)
        if (!helper.canAuthenticate() || user.bioDekEncrypted != null || !crypto.isUnlocked()) {
            onDone()
            return
        }
        try {
            val cipher = crypto.getBiometricCipherForEncrypt()
            helper.showPrompt(
                activity = activity,
                cipher = cipher,
                title = "Bật mở khóa bằng vân tay",
                subtitle = "Chạm cảm biến để dùng vân tay của máy mở khóa app",
                onSuccess = { authenticatedCipher ->
                    val pack = crypto.enrollBiometric(authenticatedCipher)
                    scope.launch {
                        withContext(Dispatchers.IO + NonCancellable) {
                            userRepo.updateUser(
                                user.copy(
                                    bioDekEncrypted = pack.bioDekEncrypted,
                                    bioDekIv = pack.bioDekIv
                                )
                            )
                        }
                        onDone()
                    }
                },
                onError = { _, _ -> onDone() }
            )
        } catch (_: Exception) {
            onDone()
        }
    }
}
