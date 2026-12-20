package com.example.password_manager_app.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricPrompt
import androidx.lifecycle.lifecycleScope
import com.example.password_manager_app.MainActivity
import com.example.password_manager_app.PasswordManagerApp
import com.example.password_manager_app.R
import com.example.password_manager_app.data.local.AppDatabase
import com.example.password_manager_app.data.local.entity.User
import com.example.password_manager_app.data.repository.UserRepository
import com.example.password_manager_app.security.AppPreferences
import com.example.password_manager_app.security.BiometricEnroller
import com.example.password_manager_app.security.BiometricHelper
import com.example.password_manager_app.security.SessionManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LockActivity : AppCompatActivity() {

    private lateinit var biometricHelper: BiometricHelper
    private lateinit var userRepo: UserRepository
    private var currentUser: User? = null
    private var passkeyAvailable = false

    private lateinit var layoutBiometric: LinearLayout
    private lateinit var tilPasskey: TextInputLayout
    private lateinit var etPasskey: TextInputEditText
    private lateinit var btnUnlockPasskey: MaterialButton
    private lateinit var tilMasterPassword: TextInputLayout
    private lateinit var etMasterPassword: TextInputEditText
    private lateinit var btnUnlockPassword: MaterialButton
    private lateinit var btnUnlock: MaterialButton

    companion object {
        const val EXTRA_PENDING_INTENT_CLASS = "pending_intent_class"
        const val EXTRA_PENDING_BUNDLE = "pending_bundle"

        fun buildLockIntent(
            context: Context,
            pendingTarget: Class<*>? = null,
            pendingExtras: Bundle? = null
        ): Intent {
            return Intent(context, LockActivity::class.java).apply {
                if (pendingTarget != null) {
                    putExtra(EXTRA_PENDING_INTENT_CLASS, pendingTarget.name)
                }
                if (pendingExtras != null) {
                    putExtra(EXTRA_PENDING_BUNDLE, pendingExtras)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setFlags(FLAG_SECURE, FLAG_SECURE)

        if (!SessionManager.isLoggedIn(this)) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }

        setContentView(R.layout.activity_lock)
        biometricHelper = BiometricHelper(this)

        val db = AppDatabase.getDatabase(application)
        userRepo = UserRepository(db.userDao())

        layoutBiometric = findViewById(R.id.layoutBiometric)
        tilPasskey = findViewById(R.id.tilPasskey)
        etPasskey = findViewById(R.id.etPasskey)
        btnUnlockPasskey = findViewById(R.id.btnUnlockPasskey)
        tilMasterPassword = findViewById(R.id.tilMasterPassword)
        etMasterPassword = findViewById(R.id.etMasterPassword)
        btnUnlockPassword = findViewById(R.id.btnUnlockPassword)
        btnUnlock = findViewById(R.id.btnUnlock)
        val btnLogout = findViewById<MaterialButton>(R.id.btnLogout)

        btnLogout.setOnClickListener {
            SessionManager.logout(this)
            PasswordManagerApp.cryptoManager.lock()
            startActivity(Intent(this, LoginActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            })
            finish()
        }

        btnUnlockPasskey.setOnClickListener { attemptPasskeyUnlock() }
        btnUnlockPassword.setOnClickListener { attemptPasswordUnlock() }
        // Chuyển qua lại giữa passkey và master password.
        btnUnlock.setOnClickListener {
            if (tilPasskey.visibility == View.VISIBLE) showPasswordUi() else showPasskeyUi()
        }
        // Chạm icon vân tay để hiện lại prompt.
        layoutBiometric.setOnClickListener { showBiometricPrompt() }

        lifecycleScope.launch {
            val userId = SessionManager.getCurrentUserId(this@LockActivity)
            val user = withContext(Dispatchers.IO) {
                userRepo.getUserById(userId)
            }

            if (user == null) {
                SessionManager.logout(this@LockActivity)
                startActivity(Intent(this@LockActivity, LoginActivity::class.java))
                finish()
                return@launch
            }

            currentUser = user
            passkeyAvailable = user.passkeyDekEncrypted != null

            val biometricAvailable = biometricHelper.canAuthenticate() && user.bioDekEncrypted != null
            layoutBiometric.visibility = if (biometricAvailable) View.VISIBLE else View.GONE

            // Ưu tiên passkey làm cách nhập nhanh; chưa đặt passkey thì dùng master password.
            if (passkeyAvailable) showPasskeyUi() else showPasswordUi()

            if (biometricAvailable) showBiometricPrompt()
        }
    }

    override fun onResume() {
        super.onResume()
        currentUser?.let { user ->
            if (PasswordManagerApp.lockManager.isLocked.value == true
                && biometricHelper.canAuthenticate()
                && user.bioDekEncrypted != null
            ) {
                showBiometricPrompt()
            }
        }
    }

    private fun showPasskeyUi() {
        tilPasskey.visibility = View.VISIBLE
        btnUnlockPasskey.visibility = View.VISIBLE
        tilMasterPassword.visibility = View.GONE
        btnUnlockPassword.visibility = View.GONE
        btnUnlock.visibility = View.VISIBLE
        btnUnlock.text = getString(R.string.lock_use_password)
    }

    private fun showPasswordUi() {
        tilPasskey.visibility = View.GONE
        btnUnlockPasskey.visibility = View.GONE
        tilMasterPassword.visibility = View.VISIBLE
        btnUnlockPassword.visibility = View.VISIBLE
        // Chỉ hiện nút quay lại passkey nếu user đã đặt passkey.
        btnUnlock.visibility = if (passkeyAvailable) View.VISIBLE else View.GONE
        btnUnlock.text = getString(R.string.lock_use_passkey)
    }

    // Trả về true nếu đang bị khóa do nhập sai nhiều lần (đã hiện lỗi).
    private fun checkLockedOut(til: TextInputLayout): Boolean {
        val remainingMs = PasswordManagerApp.appPreferences.getLockoutRemainingMs()
        if (remainingMs > 0) {
            til.error = "Bị khóa do nhập sai nhiều lần, thử lại sau ${remainingMs / 1000}s"
            return true
        }
        return false
    }

    private fun onWrongAttempt(til: TextInputLayout, message: String) {
        val prefs = PasswordManagerApp.appPreferences
        prefs.incrementFailedAttempts()
        if (prefs.isLockedOut()) {
            til.error = "Bị khóa do nhập sai nhiều lần, thử lại sau ${prefs.getLockoutRemainingMs() / 1000}s"
        } else {
            til.error = message
            val remaining = AppPreferences.MAX_FAILED_ATTEMPTS - prefs.getFailedAttempts()
            if (remaining > 0) {
                Toast.makeText(this, "Còn $remaining lần thử", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun attemptPasskeyUnlock() {
        val user = currentUser ?: return
        if (checkLockedOut(tilPasskey)) return

        val passkey = etPasskey.text?.toString() ?: ""
        if (passkey.length != 6 || passkey.any { !it.isDigit() }) {
            tilPasskey.error = getString(R.string.passkey_error_length)
            return
        }
        tilPasskey.error = null
        btnUnlockPasskey.isEnabled = false

        lifecycleScope.launch {
            val unlocked = withContext(Dispatchers.IO) {
                try {
                    PasswordManagerApp.cryptoManager.unlockWithPassword(
                        passkey,
                        user.passkeyDekEncrypted!!,
                        user.passkeyDekIv!!,
                        user.passkeyDekSalt!!
                    )
                    true
                } catch (e: Exception) {
                    false
                }
            }
            btnUnlockPasskey.isEnabled = true
            if (unlocked) {
                PasswordManagerApp.appPreferences.resetFailedAttempts()
                enrollBiometricThenProceed(user)
            } else {
                onWrongAttempt(tilPasskey, "Sai passkey")
            }
        }
    }

    private fun attemptPasswordUnlock() {
        val user = currentUser ?: return
        if (checkLockedOut(tilMasterPassword)) return

        val password = etMasterPassword.text?.toString() ?: ""
        if (password.isEmpty()) {
            tilMasterPassword.error = "Vui lòng nhập Master Password"
            return
        }
        tilMasterPassword.error = null
        btnUnlockPassword.isEnabled = false

        lifecycleScope.launch {
            val unlocked = withContext(Dispatchers.IO) {
                try {
                    PasswordManagerApp.cryptoManager.unlockWithPassword(
                        password, user.dekEncrypted, user.dekIv, user.dekSalt, user.encryptionIterations
                    )
                    true
                } catch (e: Exception) {
                    false
                }
            }
            btnUnlockPassword.isEnabled = true
            if (unlocked) {
                PasswordManagerApp.appPreferences.resetFailedAttempts()
                enrollBiometricThenProceed(user)
            } else {
                onWrongAttempt(tilMasterPassword, "Sai mật khẩu")
            }
        }
    }

    // Sau khi mở khóa thủ công thành công: nếu máy có vân tay mà tài khoản chưa
    // bật mở khóa vân tay thì hỏi bật luôn (sửa cả các tài khoản bị lỗi enroll cũ).
    private fun enrollBiometricThenProceed(user: User) {
        BiometricEnroller.enrollIfAvailable(this, user, userRepo, lifecycleScope) {
            onUnlockSuccess()
        }
    }

    private fun showBiometricPrompt() {
        val crypto = PasswordManagerApp.cryptoManager
        val user = currentUser ?: return
        val bioDekIv = user.bioDekIv ?: return
        val bioDekEncrypted = user.bioDekEncrypted ?: return
        if (!biometricHelper.canAuthenticate()) {
            return
        }
        try {
            val cipher = crypto.getBiometricCipherForDecrypt(bioDekIv)
            biometricHelper.showPrompt(
                activity = this,
                cipher = cipher,
                onSuccess = { authenticatedCipher ->
                    crypto.unlockWithBiometric(authenticatedCipher, bioDekEncrypted)
                    PasswordManagerApp.appPreferences.resetFailedAttempts()
                    onUnlockSuccess()
                },
                onError = { code, msg ->
                    if (code != BiometricPrompt.ERROR_USER_CANCELED
                        && code != BiometricPrompt.ERROR_NEGATIVE_BUTTON
                    ) {
                        Toast.makeText(this, "Lỗi xác thực: $msg", Toast.LENGTH_SHORT).show()
                    }
                    // Người dùng hủy prompt -> dùng passkey/mật khẩu đang hiện sẵn bên dưới.
                }
            )
        } catch (e: Exception) {
            // Khóa vân tay không còn hợp lệ (vd đổi vân tay máy) -> ẩn, dùng cách nhập tay.
            // Xóa bioDek cũ để lần mở khóa tay tiếp theo tự bật lại vân tay với khóa mới.
            crypto.clearBiometricKey()
            layoutBiometric.visibility = View.GONE
            val cleared = user.copy(bioDekEncrypted = null, bioDekIv = null)
            currentUser = cleared
            lifecycleScope.launch {
                withContext(Dispatchers.IO) { userRepo.updateUser(cleared) }
            }
        }
    }

    private fun onUnlockSuccess() {
        PasswordManagerApp.lockManager.unlock()

        val pendingClass = intent.getStringExtra(EXTRA_PENDING_INTENT_CLASS)
        val pendingBundle = intent.getBundleExtra(EXTRA_PENDING_BUNDLE)

        if (pendingClass != null) {
            try {
                val targetIntent = Intent(this, Class.forName(pendingClass))
                if (pendingBundle != null) {
                    targetIntent.putExtras(pendingBundle)
                }
                startActivity(targetIntent)
            } catch (e: ClassNotFoundException) {
                startActivity(Intent(this, MainActivity::class.java))
            }
        } else {
            startActivity(Intent(this, MainActivity::class.java))
        }
        finish()
    }
}
