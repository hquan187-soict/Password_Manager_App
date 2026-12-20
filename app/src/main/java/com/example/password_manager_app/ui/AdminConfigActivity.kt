package com.example.password_manager_app.ui

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.password_manager_app.R
import com.example.password_manager_app.data.local.AppDatabase
import com.example.password_manager_app.data.repository.UserRepository
import com.example.password_manager_app.databinding.ActivityAdminConfigBinding
import com.example.password_manager_app.security.AppPreferences
import com.example.password_manager_app.security.PasswordHasher
import com.example.password_manager_app.security.SessionManager
import com.example.password_manager_app.PasswordManagerApp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AdminConfigActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAdminConfigBinding
    private lateinit var prefs: AppPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setFlags(FLAG_SECURE, FLAG_SECURE)

        if (!SessionManager.isAdmin(this)) {
            Toast.makeText(this, "Không có quyền truy cập", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        binding = ActivityAdminConfigBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PasswordManagerApp.appPreferences

        binding.toolbar.setNavigationOnClickListener { finish() }

        setupAutoLock()
        setupClipboardTimeout()
        setupAutofill()
        setupDeleteAll()
    }

    private fun setupAutoLock() {
        val checkedId = when (prefs.getAutoLockTimeout()) {
            AppPreferences.AUTO_LOCK_30S -> R.id.radioLock30s
            AppPreferences.AUTO_LOCK_1MIN -> R.id.radioLock1min
            AppPreferences.AUTO_LOCK_5MIN -> R.id.radioLock5min
            AppPreferences.AUTO_LOCK_NEVER -> R.id.radioLockNever
            else -> R.id.radioLock30s
        }
        binding.radioGroupAutoLock.check(checkedId)

        binding.radioGroupAutoLock.setOnCheckedChangeListener { _, id ->
            val timeout = when (id) {
                R.id.radioLock30s -> AppPreferences.AUTO_LOCK_30S
                R.id.radioLock1min -> AppPreferences.AUTO_LOCK_1MIN
                R.id.radioLock5min -> AppPreferences.AUTO_LOCK_5MIN
                R.id.radioLockNever -> AppPreferences.AUTO_LOCK_NEVER
                else -> AppPreferences.AUTO_LOCK_30S
            }
            prefs.setAutoLockTimeout(timeout)
            Toast.makeText(this, "Đã lưu cài đặt", Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupClipboardTimeout() {
        val checkedId = when (prefs.getClipboardTimeout()) {
            AppPreferences.CLIPBOARD_15S -> R.id.radioClip15s
            AppPreferences.CLIPBOARD_30S -> R.id.radioClip30s
            AppPreferences.CLIPBOARD_60S -> R.id.radioClip60s
            AppPreferences.CLIPBOARD_NEVER -> R.id.radioClipNever
            else -> R.id.radioClip30s
        }
        binding.radioGroupClipboard.check(checkedId)

        binding.radioGroupClipboard.setOnCheckedChangeListener { _, id ->
            val timeout = when (id) {
                R.id.radioClip15s -> AppPreferences.CLIPBOARD_15S
                R.id.radioClip30s -> AppPreferences.CLIPBOARD_30S
                R.id.radioClip60s -> AppPreferences.CLIPBOARD_60S
                R.id.radioClipNever -> AppPreferences.CLIPBOARD_NEVER
                else -> AppPreferences.CLIPBOARD_30S
            }
            prefs.setClipboardTimeout(timeout)
            Toast.makeText(this, "Đã lưu cài đặt", Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupAutofill() {
        binding.btnAutofillSettings.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startActivity(Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE))
            } else {
                Toast.makeText(this, "Thiết bị không hỗ trợ Autofill", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setupDeleteAll() {
        binding.btnDeleteAll.setOnClickListener {
            val input = EditText(this).apply {
                hint = "Nhập mật khẩu admin"
                inputType = android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                setPadding(60, 40, 60, 20)
            }

            AlertDialog.Builder(this)
                .setTitle("Xác nhận xóa toàn bộ dữ liệu")
                .setMessage("Nhập mật khẩu admin để xác nhận. TẤT CẢ dữ liệu sẽ bị xóa vĩnh viễn!")
                .setView(input)
                .setPositiveButton("Xóa tất cả") { _, _ ->
                    val password = input.text.toString()
                    verifyAndDeleteAll(password)
                }
                .setNegativeButton("Hủy", null)
                .show()
        }
    }

    private fun verifyAndDeleteAll(password: String) {
        lifecycleScope.launch {
            try {
                val db = AppDatabase.getDatabase(application)
                val userRepo = UserRepository(db.userDao())
                val username = SessionManager.getCurrentUsername(this@AdminConfigActivity)
                    ?: throw Exception("Không tìm thấy phiên đăng nhập")

                val user = withContext(Dispatchers.IO) {
                    userRepo.getUserByUsername(username)
                } ?: throw Exception("Không tìm thấy người dùng")

                val valid = withContext(Dispatchers.IO) {
                    PasswordHasher.verify(password, user.salt, user.passwordHash)
                }

                if (!valid) {
                    Toast.makeText(this@AdminConfigActivity, "Sai mật khẩu!", Toast.LENGTH_SHORT).show()
                    return@launch
                }

                withContext(Dispatchers.IO) {
                    db.clearAllTables()
                }
                prefs.clearAll()
                SessionManager.logout(this@AdminConfigActivity)

                Toast.makeText(this@AdminConfigActivity, "Đã xóa toàn bộ dữ liệu", Toast.LENGTH_LONG).show()

                val intent = Intent(this@AdminConfigActivity, LoginActivity::class.java)
                intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                startActivity(intent)
                finish()
            } catch (e: Exception) {
                Toast.makeText(this@AdminConfigActivity, "Lỗi: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
