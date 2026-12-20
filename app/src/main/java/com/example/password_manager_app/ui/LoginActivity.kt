package com.example.password_manager_app.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricPrompt
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.transition.TransitionManager
import com.example.password_manager_app.MainActivity
import com.example.password_manager_app.PasswordManagerApp
import com.example.password_manager_app.R
import com.example.password_manager_app.data.local.AppDatabase
import com.example.password_manager_app.data.local.entity.User
import com.example.password_manager_app.data.repository.UserRepository
import com.example.password_manager_app.databinding.ActivityLoginBinding
import com.example.password_manager_app.security.BiometricEnroller
import com.example.password_manager_app.security.BiometricHelper
import com.example.password_manager_app.security.CryptoManager
import com.example.password_manager_app.security.PasswordHasher
import com.example.password_manager_app.security.SessionManager
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding
    private lateinit var userRepo: UserRepository
    private lateinit var loginViewModel: LoginViewModel
    private var isRegisterMode = false
    private var lastBiometricUser: User? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setFlags(FLAG_SECURE, FLAG_SECURE)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val db = AppDatabase.getDatabase(application)
        userRepo = UserRepository(db.userDao())

        loginViewModel = ViewModelProvider(
            this, LoginViewModelFactory(PasswordManagerApp.appPreferences)
        )[LoginViewModel::class.java]

        if (SessionManager.isLoggedIn(this)) {
            navigateToMain()
            return
        }

        loginViewModel.checkInitialState()
        observeLoginState()
        setupSecurityQuestions()
        setupBiometricLogin()

        binding.btnAction.setOnClickListener { handleAction() }
        binding.btnToggle.setOnClickListener { toggleMode() }
        binding.btnForgotPassword.setOnClickListener {
            startActivity(Intent(this, ForgotPasswordActivity::class.java))
        }
        binding.btnBiometricLogin.setOnClickListener { loginWithBiometric() }
    }

    private fun setupSecurityQuestions() {
        val questions = resources.getStringArray(R.array.security_questions)
        binding.etSecurityQuestion.setSimpleItems(questions)
    }

    // Hiện nút vân tay nếu: máy hỗ trợ vân tay + có user đăng nhập gần nhất
    // và user đó đã enroll vân tay (bioDekEncrypted != null).
    private fun setupBiometricLogin() {
        val biometricHelper = BiometricHelper(this)
        if (!biometricHelper.canAuthenticate()) return

        val lastUserId = SessionManager.getLastLoggedInUserId(this)
        if (lastUserId == -1) return

        lifecycleScope.launch {
            val user = withContext(Dispatchers.IO) { userRepo.getUserById(lastUserId) }
            if (user?.bioDekEncrypted != null && user.bioDekIv != null && !isRegisterMode) {
                lastBiometricUser = user
                binding.btnBiometricLogin.visibility = View.VISIBLE
            }
        }
    }

    private fun loginWithBiometric() {
        if (loginViewModel.uiState.value !is LoginUiState.Idle) return
        val user = lastBiometricUser ?: return
        val bioDekIv = user.bioDekIv ?: return
        val bioDekEncrypted = user.bioDekEncrypted ?: return

        val crypto = PasswordManagerApp.cryptoManager
        val biometricHelper = BiometricHelper(this)
        try {
            val cipher = crypto.getBiometricCipherForDecrypt(bioDekIv)
            biometricHelper.showPrompt(
                activity = this,
                cipher = cipher,
                onSuccess = { authenticatedCipher ->
                    crypto.unlockWithBiometric(authenticatedCipher, bioDekEncrypted)
                    SessionManager.login(this, user)
                    PasswordManagerApp.lockManager.unlock()
                    Toast.makeText(this, "Đăng nhập thành công!", Toast.LENGTH_SHORT).show()
                    navigateToMain()
                },
                onError = { code, msg ->
                    if (code != BiometricPrompt.ERROR_USER_CANCELED
                        && code != BiometricPrompt.ERROR_NEGATIVE_BUTTON
                    ) {
                        Toast.makeText(this, "Lỗi xác thực: $msg", Toast.LENGTH_SHORT).show()
                    }
                }
            )
        } catch (e: Exception) {
            // Khóa vân tay không còn hợp lệ (vd đổi vân tay máy) -> ẩn nút, dùng mật khẩu.
            crypto.clearBiometricKey()
            binding.btnBiometricLogin.visibility = View.GONE
        }
    }

    private fun toggleMode() {
        isRegisterMode = !isRegisterMode
        TransitionManager.beginDelayedTransition(binding.rootContainer)
        if (isRegisterMode) {
            binding.tvSubtitle.text = getString(R.string.register_subtitle)
            binding.tilConfirmPassword.visibility = View.VISIBLE
            binding.tilSecurityQuestion.visibility = View.VISIBLE
            binding.tilSecurityAnswer.visibility = View.VISIBLE
            binding.btnForgotPassword.visibility = View.GONE
            binding.btnBiometricLogin.visibility = View.GONE
            binding.btnAction.text = getString(R.string.register_action)
            binding.btnToggle.text = getString(R.string.toggle_to_login)
        } else {
            binding.tvSubtitle.text = getString(R.string.login_subtitle)
            binding.tilConfirmPassword.visibility = View.GONE
            binding.tilSecurityQuestion.visibility = View.GONE
            binding.tilSecurityAnswer.visibility = View.GONE
            binding.btnForgotPassword.visibility = View.VISIBLE
            // Hiện lại nút vân tay nếu user gần nhất đã enroll.
            if (lastBiometricUser != null) {
                binding.btnBiometricLogin.visibility = View.VISIBLE
            }
            binding.btnAction.text = getString(R.string.login_action)
            binding.btnToggle.text = getString(R.string.toggle_to_register)
        }
    }

    private fun observeLoginState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                loginViewModel.uiState.collect { state ->
                    when (state) {
                        is LoginUiState.Idle -> {
                            binding.btnAction.isEnabled = true
                            binding.tilPassword.error = null
                        }
                        is LoginUiState.DelayActive -> {
                            binding.btnAction.isEnabled = false
                            binding.tilPassword.error = "Vui lòng đợi ${state.remainingSeconds}s"
                        }
                        is LoginUiState.LockedOut -> {
                            binding.btnAction.isEnabled = false
                            binding.tilPassword.error = "Tài khoản bị khóa ${state.remainingSeconds}s"
                        }
                    }
                }
            }
        }
    }

    private fun handleAction() {
        if (loginViewModel.uiState.value !is LoginUiState.Idle) return

        val username = binding.etUsername.text?.toString()?.trim() ?: ""
        val password = binding.etPassword.text?.toString() ?: ""

        if (username.isEmpty()) {
            binding.tilUsername.error = "Vui lòng nhập tên đăng nhập"
            return
        }
        binding.tilUsername.error = null

        if (password.length < 8) {
            binding.tilPassword.error = "Mật khẩu phải có ít nhất 8 ký tự"
            return
        }
        binding.tilPassword.error = null

        if (isRegisterMode) {
            val hasUpper = password.any { it.isUpperCase() }
            val hasLower = password.any { it.isLowerCase() }
            val hasDigit = password.any { it.isDigit() }
            val typeCount = listOf(hasUpper, hasLower, hasDigit).count { it }
            if (typeCount < 3) {
                binding.tilPassword.error = "Mật khẩu phải có chữ hoa, chữ thường và số"
                return
            }

            val confirmPassword = binding.etConfirmPassword.text?.toString() ?: ""
            if (password != confirmPassword) {
                binding.tilConfirmPassword.error = "Mật khẩu xác nhận không khớp"
                return
            }
            binding.tilConfirmPassword.error = null

            val securityQuestion = binding.etSecurityQuestion.text?.toString()?.trim() ?: ""
            val securityAnswer = binding.etSecurityAnswer.text?.toString()?.trim() ?: ""
            if (securityQuestion.isEmpty() || securityAnswer.isEmpty()) {
                binding.tilSecurityAnswer.error = getString(R.string.security_question_required)
                return
            }
            binding.tilSecurityAnswer.error = null
            register(username, password, securityQuestion, securityAnswer)
        } else {
            login(username, password)
        }
    }

    private fun register(username: String, password: String, securityQuestion: String, securityAnswer: String) {
        binding.btnAction.isEnabled = false
        lifecycleScope.launch {
            try {
                val existing = withContext(Dispatchers.IO) {
                    userRepo.getUserByUsername(username)
                }
                if (existing != null) {
                    binding.tilUsername.error = "Tên đăng nhập đã tồn tại"
                    binding.btnAction.isEnabled = true
                    return@launch
                }

                // Khóa cứng đúng 1 admin: chỉ tài khoản tạo khi CHƯA có admin nào
                // mới được làm admin; mọi tài khoản sau đều là user thường.
                val role = if (withContext(Dispatchers.IO) { userRepo.getAdminCount() } == 0) {
                    User.ROLE_ADMIN
                } else {
                    User.ROLE_USER
                }

                val salt = PasswordHasher.generateSalt()
                val hash = withContext(Dispatchers.IO) {
                    PasswordHasher.hash(password, salt)
                }

                val crypto = PasswordManagerApp.cryptoManager
                val dekPack = crypto.initializeDek(password)

                // Câu hỏi bảo mật: hash đáp án để verify, và bọc DEK bằng đáp án
                // (giống pattern biometric) để có thể re-wrap khi quên mật khẩu.
                val normalizedAnswer = securityAnswer.trim().lowercase()
                val answerSalt = PasswordHasher.generateSalt()
                val answerHash = withContext(Dispatchers.IO) {
                    PasswordHasher.hash(normalizedAnswer, answerSalt)
                }
                val recoveryDekPack = crypto.wrapDekWithPassword(crypto.getDekCopy(), normalizedAnswer)

                val user = User(
                    username = username,
                    passwordHash = hash,
                    salt = salt,
                    role = role,
                    dekEncrypted = dekPack.encryptedDek,
                    dekIv = dekPack.iv,
                    dekSalt = dekPack.salt,
                    encryptionIterations = CryptoManager.CURRENT_ITERATIONS,
                    securityQuestion = securityQuestion,
                    securityAnswerHash = answerHash,
                    securityAnswerSalt = answerSalt,
                    recoveryDekEncrypted = recoveryDekPack.encryptedDek,
                    recoveryDekIv = recoveryDekPack.iv,
                    recoveryDekSalt = recoveryDekPack.salt
                )

                val userId = withContext(Dispatchers.IO) {
                    userRepo.insertUser(user)
                }

                val savedUser = user.copy(id = userId.toInt())
                SessionManager.login(this@LoginActivity, savedUser)
                PasswordManagerApp.lockManager.unlock()
                Toast.makeText(this@LoginActivity, "Đăng ký thành công!", Toast.LENGTH_SHORT).show()

                // Chỉ điều hướng SAU khi prompt bật vân tay kết thúc — finish() sớm
                // sẽ giết prompt và hủy việc ghi DB (lỗi enroll âm thầm trước đây).
                BiometricEnroller.enrollIfAvailable(
                    this@LoginActivity, savedUser, userRepo, lifecycleScope
                ) { navigateToMain() }
            } catch (e: Exception) {
                Toast.makeText(this@LoginActivity, "Lỗi đăng ký: ${e.message}", Toast.LENGTH_SHORT).show()
                binding.btnAction.isEnabled = true
            }
        }
    }

    private fun login(username: String, password: String) {
        binding.btnAction.isEnabled = false
        lifecycleScope.launch {
            try {
                val user = withContext(Dispatchers.IO) {
                    userRepo.getUserByUsername(username)
                }

                if (user == null) {
                    loginViewModel.onLoginFailed()
                    binding.tilUsername.error = "Tài khoản không tồn tại"
                    val remaining = loginViewModel.getRemainingAttempts()
                    if (remaining > 0) Toast.makeText(this@LoginActivity, "Còn $remaining lần thử", Toast.LENGTH_SHORT).show()
                    binding.btnAction.isEnabled = true
                    return@launch
                }

                val valid = withContext(Dispatchers.IO) {
                    PasswordHasher.verify(password, user.salt, user.passwordHash)
                }
                if (!valid) {
                    loginViewModel.onLoginFailed()
                    binding.tilPassword.error = "Sai mật khẩu"
                    val remaining = loginViewModel.getRemainingAttempts()
                    if (remaining > 0) Toast.makeText(this@LoginActivity, "Còn $remaining lần thử", Toast.LENGTH_SHORT).show()
                    binding.btnAction.isEnabled = true
                    return@launch
                }

                loginViewModel.onLoginSuccess()

                val newSalt = PasswordHasher.generateSalt()
                val newHash = withContext(Dispatchers.IO) {
                    PasswordHasher.hash(password, newSalt)
                }
                val updatedUser = user.copy(passwordHash = newHash, salt = newSalt)
                withContext(Dispatchers.IO) { userRepo.updateUser(updatedUser) }

                val crypto = PasswordManagerApp.cryptoManager
                crypto.unlockWithPassword(password, updatedUser.dekEncrypted, updatedUser.dekIv, updatedUser.dekSalt, user.encryptionIterations)

                var finalUser = updatedUser
                if (user.encryptionIterations < CryptoManager.CURRENT_ITERATIONS) {
                    val newDekPack = crypto.wrapDekWithPassword(crypto.getDekCopy(), password)
                    finalUser = updatedUser.copy(
                        dekEncrypted = newDekPack.encryptedDek,
                        dekIv = newDekPack.iv,
                        dekSalt = newDekPack.salt,
                        encryptionIterations = CryptoManager.CURRENT_ITERATIONS
                    )
                    withContext(Dispatchers.IO) { userRepo.updateUser(finalUser) }
                }

                SessionManager.login(this@LoginActivity, finalUser)
                PasswordManagerApp.lockManager.unlock()
                Toast.makeText(this@LoginActivity, "Đăng nhập thành công!", Toast.LENGTH_SHORT).show()

                BiometricEnroller.enrollIfAvailable(
                    this@LoginActivity, finalUser, userRepo, lifecycleScope
                ) { navigateToMain() }
            } catch (e: Exception) {
                Toast.makeText(this@LoginActivity, "Lỗi đăng nhập: ${e.message}", Toast.LENGTH_SHORT).show()
                binding.btnAction.isEnabled = true
            }
        }
    }

    private fun navigateToMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
