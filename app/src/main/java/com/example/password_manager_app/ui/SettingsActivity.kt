package com.example.password_manager_app.ui

import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.lifecycle.lifecycleScope
import com.example.password_manager_app.PasswordManagerApp
import com.example.password_manager_app.R
import com.example.password_manager_app.data.local.AppDatabase
import com.example.password_manager_app.data.local.entity.User
import com.example.password_manager_app.data.repository.UserRepository
import com.example.password_manager_app.security.AppPreferences
import com.example.password_manager_app.security.BiometricEnroller
import com.example.password_manager_app.security.BiometricHelper
import com.example.password_manager_app.security.PasswordHasher
import com.example.password_manager_app.security.SessionManager
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsActivity : AppCompatActivity() {

    private lateinit var userRepo: UserRepository
    private var currentUser: User? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setFlags(FLAG_SECURE, FLAG_SECURE)
        setContentView(R.layout.activity_settings)

        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        val prefs = PasswordManagerApp.appPreferences
        userRepo = UserRepository(AppDatabase.getDatabase(application).userDao())

        setupAutoLockSection(prefs)
        setupPasskeySection()
        setupClipboardSection(prefs)
        setupAccountSection()
        setupBiometricSection()
        setupThemeSection(prefs)
        setupAboutSection()
    }

    // --- Passkey mở khóa (6 số) ---

    private fun setupPasskeySection() {
        lifecycleScope.launch {
            val userId = SessionManager.getCurrentUserId(this@SettingsActivity)
            currentUser = withContext(Dispatchers.IO) { userRepo.getUserById(userId) }
            refreshPasskeyUi()
        }

        findViewById<MaterialButton>(R.id.btnSetPasskey).setOnClickListener {
            showSetPasskeyDialog()
        }
        findViewById<MaterialButton>(R.id.btnRemovePasskey).setOnClickListener {
            confirmRemovePasskey()
        }
    }

    private fun refreshPasskeyUi() {
        val hasPasskey = currentUser?.passkeyDekEncrypted != null
        findViewById<TextView>(R.id.tvPasskeyStatus).text =
            getString(if (hasPasskey) R.string.passkey_status_set else R.string.passkey_status_unset)
        findViewById<MaterialButton>(R.id.btnSetPasskey).text =
            getString(if (hasPasskey) R.string.passkey_change else R.string.passkey_set)
        findViewById<MaterialButton>(R.id.btnRemovePasskey).visibility =
            if (hasPasskey) android.view.View.VISIBLE else android.view.View.GONE
    }

    private fun showSetPasskeyDialog() {
        val user = currentUser ?: return
        val crypto = PasswordManagerApp.cryptoManager
        if (!crypto.isUnlocked()) {
            Toast.makeText(this, "Vui lòng mở khóa lại ứng dụng", Toast.LENGTH_SHORT).show()
            return
        }

        val view = layoutInflater.inflate(R.layout.dialog_set_passkey, null)
        val tilNew = view.findViewById<TextInputLayout>(R.id.tilNewPasskey)
        val etNew = view.findViewById<TextInputEditText>(R.id.etNewPasskey)
        val tilConfirm = view.findViewById<TextInputLayout>(R.id.tilConfirmPasskey)
        val etConfirm = view.findViewById<TextInputEditText>(R.id.etConfirmPasskey)

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_passkey)
            .setView(view)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(android.R.string.cancel, null)
            .show()

        // Override để dialog không tự đóng khi nhập sai.
        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val passkey = etNew.text?.toString() ?: ""
            val confirm = etConfirm.text?.toString() ?: ""

            tilNew.error = null
            tilConfirm.error = null

            if (passkey.length != 6 || passkey.any { !it.isDigit() }) {
                tilNew.error = getString(R.string.passkey_error_length)
                return@setOnClickListener
            }
            if (passkey != confirm) {
                tilConfirm.error = getString(R.string.passkey_error_match)
                return@setOnClickListener
            }

            lifecycleScope.launch {
                try {
                    // Bọc DEK (đang mở) bằng passkey — cùng cơ chế với master password.
                    val pack = withContext(Dispatchers.IO) {
                        crypto.wrapDekWithPassword(crypto.getDekCopy(), passkey)
                    }
                    val updated = user.copy(
                        passkeyDekEncrypted = pack.encryptedDek,
                        passkeyDekIv = pack.iv,
                        passkeyDekSalt = pack.salt
                    )
                    withContext(Dispatchers.IO) { userRepo.updateUser(updated) }
                    currentUser = updated
                    refreshPasskeyUi()
                    Toast.makeText(this@SettingsActivity, getString(R.string.passkey_saved), Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                } catch (e: Exception) {
                    Toast.makeText(this@SettingsActivity, "Lỗi: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun confirmRemovePasskey() {
        val user = currentUser ?: return
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.passkey_remove)
            .setMessage(R.string.settings_passkey_desc)
            .setPositiveButton(R.string.passkey_remove) { _, _ ->
                lifecycleScope.launch {
                    val updated = user.copy(
                        passkeyDekEncrypted = null,
                        passkeyDekIv = null,
                        passkeyDekSalt = null
                    )
                    withContext(Dispatchers.IO) { userRepo.updateUser(updated) }
                    currentUser = updated
                    refreshPasskeyUi()
                    Toast.makeText(this@SettingsActivity, getString(R.string.passkey_removed), Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // --- Clipboard timeout ---

    private fun setupClipboardSection(prefs: AppPreferences) {
        val radioGroup = findViewById<RadioGroup>(R.id.radioGroupClipboard)

        val checkedId = when (prefs.getClipboardTimeout()) {
            AppPreferences.CLIPBOARD_15S -> R.id.radioClip15s
            AppPreferences.CLIPBOARD_60S -> R.id.radioClip60s
            AppPreferences.CLIPBOARD_NEVER -> R.id.radioClipNever
            else -> R.id.radioClip30s
        }
        radioGroup.check(checkedId)

        radioGroup.setOnCheckedChangeListener { _, id ->
            val timeout = when (id) {
                R.id.radioClip15s -> AppPreferences.CLIPBOARD_15S
                R.id.radioClip60s -> AppPreferences.CLIPBOARD_60S
                R.id.radioClipNever -> AppPreferences.CLIPBOARD_NEVER
                else -> AppPreferences.CLIPBOARD_30S
            }
            prefs.setClipboardTimeout(timeout)
        }
    }

    // --- Account: Change password & security question ---

    private fun setupAccountSection() {
        findViewById<MaterialButton>(R.id.btnChangePassword).setOnClickListener {
            showChangePasswordDialog()
        }
        findViewById<MaterialButton>(R.id.btnChangeSecurityQuestion).setOnClickListener {
            showChangeSecurityQuestionDialog()
        }
    }

    private fun showChangePasswordDialog() {
        val user = currentUser ?: return
        val crypto = PasswordManagerApp.cryptoManager
        if (!crypto.isUnlocked()) {
            Toast.makeText(this, "Vui lòng mở khóa lại ứng dụng", Toast.LENGTH_SHORT).show()
            return
        }

        val view = layoutInflater.inflate(R.layout.dialog_change_password, null)
        val tilCurrent = view.findViewById<TextInputLayout>(R.id.tilCurrentPassword)
        val etCurrent = view.findViewById<TextInputEditText>(R.id.etCurrentPassword)
        val tilNew = view.findViewById<TextInputLayout>(R.id.tilNewPassword)
        val etNew = view.findViewById<TextInputEditText>(R.id.etNewPassword)
        val tilConfirm = view.findViewById<TextInputLayout>(R.id.tilConfirmNewPassword)
        val etConfirm = view.findViewById<TextInputEditText>(R.id.etConfirmNewPassword)

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_change_password)
            .setView(view)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(android.R.string.cancel, null)
            .show()

        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val currentPw = etCurrent.text?.toString() ?: ""
            val newPw = etNew.text?.toString() ?: ""
            val confirmPw = etConfirm.text?.toString() ?: ""

            tilCurrent.error = null
            tilNew.error = null
            tilConfirm.error = null

            if (!PasswordHasher.verify(currentPw, user.salt, user.passwordHash)) {
                tilCurrent.error = getString(R.string.change_password_wrong_current)
                return@setOnClickListener
            }

            if (newPw.length < 8
                || !newPw.any { it.isUpperCase() }
                || !newPw.any { it.isLowerCase() }
                || !newPw.any { it.isDigit() }
            ) {
                tilNew.error = "Mật khẩu cần ít nhất 8 ký tự, gồm chữ hoa, thường và số"
                return@setOnClickListener
            }

            if (newPw != confirmPw) {
                tilConfirm.error = "Mật khẩu xác nhận không khớp"
                return@setOnClickListener
            }

            lifecycleScope.launch {
                try {
                    val newSalt = PasswordHasher.generateSalt()
                    val newHash = withContext(Dispatchers.IO) {
                        PasswordHasher.hash(newPw, newSalt)
                    }
                    val dekPack = withContext(Dispatchers.IO) {
                        crypto.wrapDekWithPassword(crypto.getDekCopy(), newPw)
                    }

                    var updated = user.copy(
                        passwordHash = newHash,
                        salt = newSalt,
                        dekEncrypted = dekPack.encryptedDek,
                        dekIv = dekPack.iv,
                        dekSalt = dekPack.salt
                    )

                    if (user.bioDekEncrypted != null) {
                        updated = updated.copy(bioDekEncrypted = null, bioDekIv = null)
                        crypto.clearBiometricKey()
                    }

                    withContext(Dispatchers.IO) { userRepo.updateUser(updated) }
                    currentUser = updated
                    refreshBiometricUi()

                    Toast.makeText(
                        this@SettingsActivity,
                        R.string.change_password_success,
                        Toast.LENGTH_SHORT
                    ).show()

                    if (user.bioDekEncrypted != null) {
                        Toast.makeText(
                            this@SettingsActivity,
                            "Vui lòng đăng nhập lại để cập nhật vân tay",
                            Toast.LENGTH_LONG
                        ).show()
                    }

                    dialog.dismiss()
                } catch (e: Exception) {
                    Toast.makeText(
                        this@SettingsActivity,
                        "Lỗi: ${e.message}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    private fun showChangeSecurityQuestionDialog() {
        val user = currentUser ?: return
        val crypto = PasswordManagerApp.cryptoManager
        if (!crypto.isUnlocked()) {
            Toast.makeText(this, "Vui lòng mở khóa lại ứng dụng", Toast.LENGTH_SHORT).show()
            return
        }

        val view = layoutInflater.inflate(R.layout.dialog_change_security_question, null)
        val tilQuestion = view.findViewById<TextInputLayout>(R.id.tilSecurityQuestion)
        val actvQuestion = view.findViewById<AutoCompleteTextView>(R.id.actvSecurityQuestion)
        val tilAnswer = view.findViewById<TextInputLayout>(R.id.tilSecurityAnswer)
        val etAnswer = view.findViewById<TextInputEditText>(R.id.etSecurityAnswer)
        val tilPassword = view.findViewById<TextInputLayout>(R.id.tilCurrentPasswordVerify)
        val etPassword = view.findViewById<TextInputEditText>(R.id.etCurrentPasswordVerify)

        val questions = resources.getStringArray(R.array.security_questions)
        actvQuestion.setAdapter(
            ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, questions)
        )

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_change_security_question)
            .setView(view)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(android.R.string.cancel, null)
            .show()

        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val question = actvQuestion.text?.toString()?.trim() ?: ""
            val answer = etAnswer.text?.toString()?.trim()?.lowercase() ?: ""
            val password = etPassword.text?.toString() ?: ""

            tilQuestion.error = null
            tilAnswer.error = null
            tilPassword.error = null

            if (question.isEmpty()) {
                tilQuestion.error = "Vui lòng chọn câu hỏi bảo mật"
                return@setOnClickListener
            }
            if (answer.isEmpty()) {
                tilAnswer.error = "Vui lòng nhập câu trả lời"
                return@setOnClickListener
            }
            if (!PasswordHasher.verify(password, user.salt, user.passwordHash)) {
                tilPassword.error = getString(R.string.change_password_wrong_current)
                return@setOnClickListener
            }

            lifecycleScope.launch {
                try {
                    val answerSalt = PasswordHasher.generateSalt()
                    val answerHash = withContext(Dispatchers.IO) {
                        PasswordHasher.hash(answer, answerSalt)
                    }
                    val recoveryPack = withContext(Dispatchers.IO) {
                        crypto.wrapDekWithPassword(crypto.getDekCopy(), answer)
                    }

                    val updated = user.copy(
                        securityQuestion = question,
                        securityAnswerHash = answerHash,
                        securityAnswerSalt = answerSalt,
                        recoveryDekEncrypted = recoveryPack.encryptedDek,
                        recoveryDekIv = recoveryPack.iv,
                        recoveryDekSalt = recoveryPack.salt
                    )

                    withContext(Dispatchers.IO) { userRepo.updateUser(updated) }
                    currentUser = updated

                    Toast.makeText(
                        this@SettingsActivity,
                        R.string.change_security_question_success,
                        Toast.LENGTH_SHORT
                    ).show()
                    dialog.dismiss()
                } catch (e: Exception) {
                    Toast.makeText(
                        this@SettingsActivity,
                        "Lỗi: ${e.message}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    // --- Biometric management ---

    private fun setupBiometricSection() {
        refreshBiometricUi()

        findViewById<MaterialButton>(R.id.btnToggleBiometric).setOnClickListener {
            val user = currentUser ?: return@setOnClickListener
            val crypto = PasswordManagerApp.cryptoManager
            if (!crypto.isUnlocked()) {
                Toast.makeText(this, "Vui lòng mở khóa lại ứng dụng", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (user.bioDekEncrypted != null) {
                lifecycleScope.launch {
                    val updated = user.copy(bioDekEncrypted = null, bioDekIv = null)
                    withContext(Dispatchers.IO) { userRepo.updateUser(updated) }
                    crypto.clearBiometricKey()
                    currentUser = updated
                    refreshBiometricUi()
                    Toast.makeText(
                        this@SettingsActivity,
                        R.string.biometric_disabled_success,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } else {
                BiometricEnroller.enrollIfAvailable(
                    activity = this,
                    user = user,
                    userRepo = userRepo,
                    scope = lifecycleScope
                ) {
                    lifecycleScope.launch {
                        val userId = SessionManager.getCurrentUserId(this@SettingsActivity)
                        currentUser = withContext(Dispatchers.IO) { userRepo.getUserById(userId) }
                        refreshBiometricUi()
                    }
                }
            }
        }
    }

    private fun refreshBiometricUi() {
        val helper = BiometricHelper(this)
        val tvStatus = findViewById<TextView>(R.id.tvBiometricStatus)
        val btnToggle = findViewById<MaterialButton>(R.id.btnToggleBiometric)

        if (!helper.canAuthenticate()) {
            tvStatus.text = getString(R.string.biometric_status_unavailable)
            btnToggle.visibility = View.GONE
            return
        }

        btnToggle.visibility = View.VISIBLE
        val hasBio = currentUser?.bioDekEncrypted != null
        if (hasBio) {
            tvStatus.text = getString(R.string.biometric_status_enabled)
            btnToggle.text = getString(R.string.biometric_disable)
        } else {
            tvStatus.text = getString(R.string.biometric_status_disabled)
            btnToggle.text = getString(R.string.biometric_enable)
        }
    }

    private fun setupAutoLockSection(prefs: AppPreferences) {
        val radioGroup = findViewById<RadioGroup>(R.id.radioGroupAutoLock)

        val checkedId = when (prefs.getAutoLockTimeout()) {
            AppPreferences.AUTO_LOCK_30S -> R.id.radioLock30s
            AppPreferences.AUTO_LOCK_1MIN -> R.id.radioLock1min
            AppPreferences.AUTO_LOCK_5MIN -> R.id.radioLock5min
            else -> R.id.radioLockImmediate
        }
        radioGroup.check(checkedId)

        radioGroup.setOnCheckedChangeListener { _, id ->
            val timeout = when (id) {
                R.id.radioLock30s -> AppPreferences.AUTO_LOCK_30S
                R.id.radioLock1min -> AppPreferences.AUTO_LOCK_1MIN
                R.id.radioLock5min -> AppPreferences.AUTO_LOCK_5MIN
                else -> AppPreferences.AUTO_LOCK_IMMEDIATE
            }
            prefs.setAutoLockTimeout(timeout)
        }
    }

    private fun setupThemeSection(prefs: AppPreferences) {
        val radioGroup = findViewById<RadioGroup>(R.id.radioGroupTheme)

        val checkedId = when (prefs.getTheme()) {
            AppPreferences.THEME_LIGHT -> R.id.radioThemeLight
            AppPreferences.THEME_DARK -> R.id.radioThemeDark
            else -> R.id.radioThemeSystem
        }
        radioGroup.check(checkedId)

        radioGroup.setOnCheckedChangeListener { _, id ->
            val theme = when (id) {
                R.id.radioThemeLight -> AppPreferences.THEME_LIGHT
                R.id.radioThemeDark -> AppPreferences.THEME_DARK
                else -> AppPreferences.THEME_SYSTEM
            }
            prefs.setTheme(theme)
            val nightMode = when (theme) {
                AppPreferences.THEME_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                AppPreferences.THEME_DARK -> AppCompatDelegate.MODE_NIGHT_YES
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
            AppCompatDelegate.setDefaultNightMode(nightMode)
        }
    }

    private fun setupAboutSection() {
        val tvVersion = findViewById<TextView>(R.id.tvVersion)
        try {
            val versionName = packageManager.getPackageInfo(packageName, 0).versionName
            tvVersion.text = getString(R.string.settings_version_format, versionName)
        } catch (e: Exception) {
            tvVersion.text = getString(R.string.settings_version_format, "1.0")
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }
}
