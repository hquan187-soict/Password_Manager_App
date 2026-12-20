package com.example.password_manager_app.autofill

import android.content.Intent
import android.os.Bundle
import android.service.autofill.Dataset
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricPrompt
import androidx.lifecycle.lifecycleScope
import com.example.password_manager_app.PasswordManagerApp
import com.example.password_manager_app.R
import com.example.password_manager_app.data.local.AppDatabase
import com.example.password_manager_app.data.local.entity.PasswordEntry
import com.example.password_manager_app.security.BiometricHelper
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AutofillAuthActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_ENTRY_IDS = "entry_ids"
        const val EXTRA_USERNAME_ID = "username_id"
        const val EXTRA_PASSWORD_ID = "password_id"
    }

    private val biometricHelper by lazy { BiometricHelper(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_autofill_auth)

        val crypto = PasswordManagerApp.cryptoManager
        if (crypto.isUnlocked()) {
            handleAuthSuccess()
            return
        }

        lifecycleScope.launch {
            val userId = com.example.password_manager_app.security.SessionManager.getCurrentUserId(this@AutofillAuthActivity)
            val user = withContext(Dispatchers.IO) {
                AppDatabase.getDatabase(this@AutofillAuthActivity).userDao().getUserById(userId)
            }
            if (user != null && biometricHelper.canAuthenticate() && user.bioDekEncrypted != null) {
                showBiometricPrompt()
            } else {
                showPasswordInput()
            }
        }
    }

    private fun showBiometricPrompt() {
        val crypto = PasswordManagerApp.cryptoManager
        lifecycleScope.launch {
            try {
                val userId = com.example.password_manager_app.security.SessionManager.getCurrentUserId(this@AutofillAuthActivity)
                val user = withContext(Dispatchers.IO) {
                    AppDatabase.getDatabase(this@AutofillAuthActivity).userDao().getUserById(userId)
                } ?: throw Exception("User not found")

                val bioDekIv = user.bioDekIv ?: throw Exception("Biometric not enrolled")
                val cipher = crypto.getBiometricCipherForDecrypt(bioDekIv)

                biometricHelper.showPrompt(
                    activity = this@AutofillAuthActivity,
                    cipher = cipher,
                    onSuccess = { authenticatedCipher ->
                        crypto.unlockWithBiometric(authenticatedCipher, user.bioDekEncrypted!!)
                        PasswordManagerApp.lockManager.unlock()
                        handleAuthSuccess()
                    },
                    onError = { code, msg ->
                        if (code == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                            code == BiometricPrompt.ERROR_USER_CANCELED
                        ) {
                            showPasswordInput()
                        } else {
                            Toast.makeText(
                                this@AutofillAuthActivity,
                                getString(R.string.autofill_no_screen_lock),
                                Toast.LENGTH_LONG
                            ).show()
                            setResult(RESULT_CANCELED)
                            finish()
                        }
                    }
                )
            } catch (e: Exception) {
                showPasswordInput()
            }
        }
    }

    private fun showPasswordInput() {
        setContentView(R.layout.activity_autofill_auth)
        val tilPassword = findViewById<TextInputLayout>(R.id.tilAutofillPassword)
        val etPassword = findViewById<TextInputEditText>(R.id.etAutofillPassword)
        val btnUnlock = findViewById<com.google.android.material.button.MaterialButton>(R.id.btnAutofillUnlock)

        tilPassword?.visibility = android.view.View.VISIBLE
        btnUnlock?.visibility = android.view.View.VISIBLE

        btnUnlock?.setOnClickListener {
            val password = etPassword?.text?.toString() ?: ""
            if (password.isEmpty()) {
                tilPassword?.error = "Vui lòng nhập Master Password"
                return@setOnClickListener
            }
            lifecycleScope.launch {
                try {
                    val userId = com.example.password_manager_app.security.SessionManager.getCurrentUserId(this@AutofillAuthActivity)
                    val user = withContext(Dispatchers.IO) {
                        AppDatabase.getDatabase(this@AutofillAuthActivity).userDao().getUserById(userId)
                    } ?: throw Exception("User not found")

                    PasswordManagerApp.cryptoManager.unlockWithPassword(
                        password,
                        user.dekEncrypted,
                        user.dekIv,
                        user.dekSalt,
                        user.encryptionIterations
                    )
                    PasswordManagerApp.lockManager.unlock()
                    handleAuthSuccess()
                } catch (e: Exception) {
                    tilPassword?.error = "Sai mật khẩu"
                }
            }
        }
    }

    private fun handleAuthSuccess() {
        val entryIds = intent.getIntArrayExtra(EXTRA_ENTRY_IDS) ?: run {
            setResult(RESULT_CANCELED)
            finish()
            return
        }
        val usernameId = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_USERNAME_ID, AutofillId::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_USERNAME_ID)
        }
        val passwordId = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_PASSWORD_ID, AutofillId::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_PASSWORD_ID)
        }

        lifecycleScope.launch {
            val userId = com.example.password_manager_app.security.SessionManager.getCurrentUserId(this@AutofillAuthActivity)
            val db = AppDatabase.getDatabase(this@AutofillAuthActivity)
            val entries = entryIds.toList().mapNotNull { db.passwordDao().getPasswordById(it, userId) }

            when {
                entries.isEmpty() -> {
                    setResult(RESULT_CANCELED)
                    finish()
                }
                entries.size == 1 -> fillWithEntry(entries[0], usernameId, passwordId)
                else -> showEntrySelectionDialog(entries, usernameId, passwordId)
            }
        }
    }

    private fun fillWithEntry(
        entry: PasswordEntry,
        usernameId: AutofillId?,
        passwordId: AutofillId?
    ) {

        val plainPassword = try {
            PasswordManagerApp.cryptoManager.decrypt(entry.encryptedPassword, entry.iv)
        } catch (e: Exception) {
            Toast.makeText(this, R.string.autofill_decrypt_error, Toast.LENGTH_LONG).show()
            setResult(RESULT_CANCELED)
            finish()
            return
        }

        val presentation = android.widget.RemoteViews(packageName, R.layout.autofill_suggestion_item).apply {
            setTextViewText(R.id.tv_suggestion_title, entry.title)
            setTextViewText(R.id.tv_suggestion_username, entry.username)
        }

        val datasetBuilder = Dataset.Builder()
        usernameId?.let {
            datasetBuilder.setValue(it, AutofillValue.forText(entry.username), presentation)
        }
        passwordId?.let {
            datasetBuilder.setValue(it, AutofillValue.forText(plainPassword), presentation)
        }

        val replyIntent = Intent().apply {
            putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, datasetBuilder.build())
        }
        setResult(RESULT_OK, replyIntent)
        finish()
    }

    private fun showEntrySelectionDialog(
        entries: List<PasswordEntry>,
        usernameId: AutofillId?,
        passwordId: AutofillId?
    ) {
        val items = entries.map { "${it.title} (${it.username})" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.autofill_select_account))
            .setItems(items) { _, which ->
                fillWithEntry(entries[which], usernameId, passwordId)
            }
            .setOnCancelListener {
                setResult(RESULT_CANCELED)
                finish()
            }
            .show()
    }
}
