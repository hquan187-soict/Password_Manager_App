package com.example.password_manager_app.ui

import android.os.Bundle
import android.view.View
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.example.password_manager_app.PasswordManagerApp
import com.example.password_manager_app.R
import com.example.password_manager_app.data.local.AppDatabase
import com.example.password_manager_app.data.local.entity.User
import com.example.password_manager_app.data.repository.UserRepository
import com.example.password_manager_app.databinding.ActivityForgotPasswordBinding
import com.example.password_manager_app.security.CryptoManager
import com.example.password_manager_app.security.PasswordHasher
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ForgotPasswordActivity : AppCompatActivity() {

    private lateinit var binding: ActivityForgotPasswordBinding
    private lateinit var userRepo: UserRepository
    private lateinit var loginViewModel: LoginViewModel

    private enum class Step { USERNAME, ANSWER, NEW_PASSWORD }

    private var step = Step.USERNAME
    private var targetUser: User? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setFlags(FLAG_SECURE, FLAG_SECURE)
        binding = ActivityForgotPasswordBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val db = AppDatabase.getDatabase(application)
        userRepo = UserRepository(db.userDao())
        loginViewModel = ViewModelProvider(
            this, LoginViewModelFactory(PasswordManagerApp.appPreferences)
        )[LoginViewModel::class.java]

        binding.btnAction.setOnClickListener { handleAction() }
        binding.btnBackToLogin.setOnClickListener { finish() }
    }

    private fun handleAction() {
        // Không cho tiếp tục nếu đang bị khóa do nhập sai nhiều lần.
        if (PasswordManagerApp.appPreferences.isLockedOut()) {
            val seconds = PasswordManagerApp.appPreferences.getLockoutRemainingMs() / 1000
            Toast.makeText(this, "Tài khoản bị khóa ${seconds}s", Toast.LENGTH_SHORT).show()
            return
        }
        when (step) {
            Step.USERNAME -> verifyUsername()
            Step.ANSWER -> verifyAnswer()
            Step.NEW_PASSWORD -> resetPassword()
        }
    }

    private fun verifyUsername() {
        val username = binding.etUsername.text?.toString()?.trim() ?: ""
        if (username.isEmpty()) {
            binding.tilUsername.error = getString(R.string.forgot_user_not_found)
            return
        }
        binding.tilUsername.error = null
        binding.btnAction.isEnabled = false

        lifecycleScope.launch {
            val user = withContext(Dispatchers.IO) { userRepo.getUserByUsername(username) }
            binding.btnAction.isEnabled = true

            if (user == null) {
                binding.tilUsername.error = getString(R.string.forgot_user_not_found)
                return@launch
            }
            // User cũ (trước migration) chưa có câu hỏi bảo mật / recovery DEK.
            if (user.securityQuestion.isNullOrEmpty() ||
                user.securityAnswerHash.isNullOrEmpty() ||
                user.recoveryDekEncrypted.isNullOrEmpty()
            ) {
                Toast.makeText(this@ForgotPasswordActivity, getString(R.string.forgot_no_security_question), Toast.LENGTH_LONG).show()
                return@launch
            }

            targetUser = user
            goToAnswerStep(user)
        }
    }

    private fun goToAnswerStep(user: User) {
        step = Step.ANSWER
        binding.tilUsername.isEnabled = false
        binding.tvSecurityQuestion.text = user.securityQuestion
        binding.tvSecurityQuestion.visibility = View.VISIBLE
        binding.tilSecurityAnswer.visibility = View.VISIBLE
        binding.btnAction.text = getString(R.string.forgot_continue)
    }

    private fun verifyAnswer() {
        val user = targetUser ?: return
        val answer = binding.etSecurityAnswer.text?.toString()?.trim()?.lowercase() ?: ""
        if (answer.isEmpty()) {
            binding.tilSecurityAnswer.error = getString(R.string.forgot_wrong_answer)
            return
        }
        binding.btnAction.isEnabled = false

        lifecycleScope.launch {
            val valid = withContext(Dispatchers.IO) {
                PasswordHasher.verify(answer, user.securityAnswerSalt!!, user.securityAnswerHash!!)
            }
            binding.btnAction.isEnabled = true

            if (!valid) {
                // Đáp án sai cũng tính vào lockout chung như đăng nhập sai.
                loginViewModel.onLoginFailed()
                binding.tilSecurityAnswer.error = getString(R.string.forgot_wrong_answer)
                val remaining = loginViewModel.getRemainingAttempts()
                if (remaining > 0) {
                    Toast.makeText(this@ForgotPasswordActivity, "Còn $remaining lần thử", Toast.LENGTH_SHORT).show()
                }
                return@launch
            }
            binding.tilSecurityAnswer.error = null
            goToNewPasswordStep()
        }
    }

    private fun goToNewPasswordStep() {
        step = Step.NEW_PASSWORD
        binding.tilSecurityAnswer.isEnabled = false
        binding.tilNewPassword.visibility = View.VISIBLE
        binding.tilConfirmNewPassword.visibility = View.VISIBLE
        binding.btnAction.text = getString(R.string.forgot_reset_action)
    }

    private fun resetPassword() {
        val user = targetUser ?: return
        val answer = binding.etSecurityAnswer.text?.toString()?.trim()?.lowercase() ?: ""
        val newPassword = binding.etNewPassword.text?.toString() ?: ""
        val confirm = binding.etConfirmNewPassword.text?.toString() ?: ""

        binding.tilNewPassword.error = null
        binding.tilConfirmNewPassword.error = null

        // Cùng quy tắc mật khẩu như khi đăng ký.
        if (newPassword.length < 8) {
            binding.tilNewPassword.error = "Mật khẩu phải có ít nhất 8 ký tự"
            return
        }
        val typeCount = listOf(
            newPassword.any { it.isUpperCase() },
            newPassword.any { it.isLowerCase() },
            newPassword.any { it.isDigit() }
        ).count { it }
        if (typeCount < 3) {
            binding.tilNewPassword.error = "Mật khẩu phải có chữ hoa, chữ thường và số"
            return
        }
        if (newPassword != confirm) {
            binding.tilConfirmNewPassword.error = "Mật khẩu xác nhận không khớp"
            return
        }

        binding.btnAction.isEnabled = false
        lifecycleScope.launch {
            try {
                val crypto = PasswordManagerApp.cryptoManager
                // Mở DEK bằng đáp án (recovery DEK), rồi bọc lại bằng mật khẩu mới.
                // Toàn bộ dữ liệu mã hóa được giữ nguyên vì DEK không đổi.
                val dek = withContext(Dispatchers.IO) {
                    crypto.unwrapDekWithPassword(
                        answer,
                        user.recoveryDekEncrypted!!,
                        user.recoveryDekIv!!,
                        user.recoveryDekSalt!!
                    )
                }
                val newDekPack = crypto.wrapDekWithPassword(dek, newPassword)
                dek.fill(0)

                val newSalt = PasswordHasher.generateSalt()
                val newHash = withContext(Dispatchers.IO) {
                    PasswordHasher.hash(newPassword, newSalt)
                }

                val updated = user.copy(
                    passwordHash = newHash,
                    salt = newSalt,
                    dekEncrypted = newDekPack.encryptedDek,
                    dekIv = newDekPack.iv,
                    dekSalt = newDekPack.salt,
                    encryptionIterations = CryptoManager.CURRENT_ITERATIONS
                )
                withContext(Dispatchers.IO) { userRepo.updateUser(updated) }

                // Đặt lại mật khẩu thành công => xóa bộ đếm khóa.
                PasswordManagerApp.appPreferences.resetFailedAttempts()

                Toast.makeText(this@ForgotPasswordActivity, getString(R.string.forgot_success), Toast.LENGTH_LONG).show()
                finish()
            } catch (e: Exception) {
                Toast.makeText(this@ForgotPasswordActivity, "Lỗi: ${e.message}", Toast.LENGTH_SHORT).show()
                binding.btnAction.isEnabled = true
            }
        }
    }
}
