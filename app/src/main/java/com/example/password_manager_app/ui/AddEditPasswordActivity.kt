package com.example.password_manager_app.ui

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.MenuItem
import android.view.View
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.transition.TransitionManager
import com.example.password_manager_app.PasswordManagerApp
import com.example.password_manager_app.R
import com.example.password_manager_app.data.local.AppDatabase
import com.example.password_manager_app.data.local.entity.PasswordEntry
import com.example.password_manager_app.data.remote.BreachCheckResult
import com.example.password_manager_app.data.remote.HibpApiClient
import com.example.password_manager_app.data.repository.BreachRepository
import com.example.password_manager_app.data.repository.CategoryRepository
import com.example.password_manager_app.data.repository.PasswordRepository
import com.example.password_manager_app.databinding.ActivityAddEditPasswordBinding
import com.example.password_manager_app.security.CryptoManager
import com.example.password_manager_app.utils.PasswordStrength
import com.example.password_manager_app.utils.PasswordStrengthEvaluator
import android.widget.ArrayAdapter
import androidx.lifecycle.lifecycleScope
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AddEditPasswordActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAddEditPasswordBinding
    private lateinit var viewModel: MainViewModel
    private lateinit var crypto: CryptoManager

    private var editEntryId: Int = 0
    private var existingEntry: PasswordEntry? = null
    private var autofillExpanded = false

    companion object {
        const val EXTRA_ENTRY_ID          = "extra_entry_id"
        const val EXTRA_PREFILL_USERNAME  = "prefill_username"
        const val EXTRA_PREFILL_PASSWORD  = "prefill_password"
        const val EXTRA_PREFILL_PACKAGE   = "prefill_package"
        const val EXTRA_PREFILL_DOMAIN    = "prefill_domain"

        val LABEL_OPTIONS = arrayOf(
            "Mặc định", "Mạng xã hội", "Công việc", "Mua sắm", "Học tập", "Khác"
        )
    }

    override fun onResume() {
        super.onResume()
        if (PasswordManagerApp.lockManager.shouldLockNow() || !PasswordManagerApp.cryptoManager.isUnlocked()) {
            val pendingExtras = Bundle().apply {
                intent.extras?.let { putAll(it) }
            }
            startActivity(
                LockActivity.buildLockIntent(
                    this,
                    pendingTarget = AddEditPasswordActivity::class.java,
                    pendingExtras = pendingExtras
                )
            )
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setFlags(FLAG_SECURE, FLAG_SECURE)
        binding = ActivityAddEditPasswordBinding.inflate(layoutInflater)
        setContentView(binding.root)

        crypto = PasswordManagerApp.cryptoManager
        setupToolbar()
        setupViewModel()
        setupAutofillSection()
        setupLabelDropdown()

        editEntryId = intent.getIntExtra(EXTRA_ENTRY_ID, 0)

        if (editEntryId > 0) {
            binding.toolbar.title = getString(R.string.edit_password_title)
            viewModel.loadPasswordById(editEntryId)
            viewModel.currentPassword.observe(this) { entry ->
                entry?.let {
                    existingEntry = it
                    populateForm(it)
                }
            }
        } else {
            binding.toolbar.title = getString(R.string.add_password_title)
            intent.getStringExtra(EXTRA_PREFILL_USERNAME)?.let { binding.etUsername.setText(it) }
            intent.getStringExtra(EXTRA_PREFILL_PASSWORD)?.let { binding.etPassword.setText(it) }
            intent.getStringExtra(EXTRA_PREFILL_PACKAGE)?.let { binding.etPackageName.setText(it) }
            intent.getStringExtra(EXTRA_PREFILL_DOMAIN)?.let { domain ->
                binding.etDomain.setText(domain)
                if (binding.etTitle.text.isNullOrBlank()) {
                    binding.etTitle.setText(domain.replaceFirstChar { it.uppercase() })
                }
            }
            val hasPrefillAutofill = intent.getStringExtra(EXTRA_PREFILL_DOMAIN) != null ||
                    intent.getStringExtra(EXTRA_PREFILL_PACKAGE) != null
            if (hasPrefillAutofill) {
                setAutofillExpanded(true)
            }
        }

        setupGenerateButton()
        setupPasswordStrengthWatcher()
        setupBreachCheckObserver()

        binding.btnSave.setOnClickListener {
            if (validateForm()) saveEntry()
        }
    }

    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
    }

    private fun setupViewModel() {
        val db           = AppDatabase.getDatabase(application)
        val passwordRepo = PasswordRepository(db.passwordDao())
        val categoryRepo = CategoryRepository(db.categoryDao())
        val breachRepo   = BreachRepository(HibpApiClient())
        val factory      = MainViewModelFactory(application, passwordRepo, categoryRepo, breachRepo)
        viewModel        = ViewModelProvider(this, factory)[MainViewModel::class.java]
    }

    private fun setupAutofillSection() {
        binding.headerAutofill.setOnClickListener {
            setAutofillExpanded(!autofillExpanded)
        }
        binding.btnPickApp.setOnClickListener {
            val dialog = AppPickerDialog()
            dialog.onAppSelected = { packageName, appName ->
                binding.etPackageName.setText(packageName)
                if (binding.etTitle.text.isNullOrBlank()) {
                    binding.etTitle.setText(appName)
                }
            }
            dialog.show(supportFragmentManager, AppPickerDialog.TAG)
        }
    }

    private fun setupLabelDropdown() {
        val adapter = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, LABEL_OPTIONS)
        binding.actvLabel.setAdapter(adapter)
        binding.actvLabel.setText(LABEL_OPTIONS[0], false)
    }

    private fun setAutofillExpanded(expanded: Boolean) {
        autofillExpanded = expanded
        TransitionManager.beginDelayedTransition(binding.cardAutofill)
        binding.contentAutofill.visibility = if (expanded) View.VISIBLE else View.GONE
        binding.ivAutofillArrow.animate()
            .rotation(if (expanded) 270f else 90f)
            .setDuration(200)
            .start()
    }

    private fun populateForm(entry: PasswordEntry) {
        binding.etTitle.setText(entry.title)
        binding.etUsername.setText(entry.username)
        binding.etNotes.setText(entry.notes)
        binding.etDomain.setText(entry.domain)
        binding.etPackageName.setText(entry.packageName)
        binding.actvLabel.setText(entry.category, false)
        try {
            val decrypted = crypto.decrypt(entry.encryptedPassword, entry.iv)
            binding.etPassword.setText(decrypted)
        } catch (e: Exception) {
            binding.etPassword.setText("")
        }
        if (!entry.domain.isNullOrBlank() || !entry.packageName.isNullOrBlank()) {
            setAutofillExpanded(true)
        }
    }

    private fun validateForm(): Boolean {
        var isValid = true

        val title    = binding.etTitle.text?.toString()?.trim() ?: ""
        val username = binding.etUsername.text?.toString()?.trim() ?: ""
        val password = binding.etPassword.text?.toString() ?: ""

        binding.tilTitle.error    = null
        binding.tilUsername.error = null
        binding.tilPassword.error = null

        if (title.isEmpty()) {
            binding.tilTitle.error = "Tên tài khoản không được để trống"
            isValid = false
        }
        if (username.isEmpty()) {
            binding.tilUsername.error = "Username không được để trống"
            isValid = false
        }
        if (password.isEmpty()) {
            binding.tilPassword.error = "Mật khẩu không được để trống"
            isValid = false
        } else if (password.length < 6) {
            binding.tilPassword.error = "Mật khẩu phải có ít nhất 6 ký tự"
            isValid = false
        }

        return isValid
    }

    private fun saveEntry() {
        val title    = binding.etTitle.text.toString().trim()
        val username = binding.etUsername.text.toString().trim()
        val password = binding.etPassword.text.toString()
        val notes    = binding.etNotes.text?.toString()?.trim() ?: ""
        val label    = binding.actvLabel.text?.toString()?.trim().let {
            if (it.isNullOrBlank() || it !in LABEL_OPTIONS) LABEL_OPTIONS[0] else it
        }

        val rawDomain = binding.etDomain.text?.toString()?.trim() ?: ""
        val domain = normalizeDomain(rawDomain)

        val pkgName = binding.etPackageName.text?.toString()?.trim()?.lowercase() ?: ""

        binding.btnSave.isEnabled = false

        lifecycleScope.launch {
            val db = AppDatabase.getDatabase(applicationContext)
            val passwordRepo = PasswordRepository(db.passwordDao())
            val currentUserId = com.example.password_manager_app.security.SessionManager.getCurrentUserId(this@AddEditPasswordActivity)

            val isWeak = PasswordStrengthEvaluator.evaluate(password) == PasswordStrength.WEAK

            val otherEntries = withContext(Dispatchers.IO) {
                passwordRepo.getAllPasswordsList(currentUserId)
            }
            val decryptedPasswords = otherEntries.mapNotNull { entry ->
                if (entry.id == editEntryId) null
                else {
                    try {
                        crypto.decrypt(entry.encryptedPassword, entry.iv)
                    } catch (e: Exception) {
                        null
                    }
                }
            }
            val isDuplicate = decryptedPasswords.contains(password)

            val (encryptedPwd, iv) = crypto.encrypt(password)

            if (editEntryId > 0 && existingEntry != null) {
                val updated = existingEntry!!.copy(
                    title             = title,
                    username          = username,
                    encryptedPassword = encryptedPwd,
                    iv                = iv,
                    category          = label,
                    notes             = notes,
                    domain            = domain,
                    packageName       = pkgName,
                    isWeak            = isWeak,
                    isDuplicate       = isDuplicate,
                    updatedAt         = System.currentTimeMillis()
                )
                withContext(Dispatchers.IO) {
                    passwordRepo.update(updated)
                }
            } else {
                val newEntry = PasswordEntry(
                    userId            = currentUserId,
                    title             = title,
                    username          = username,
                    encryptedPassword = encryptedPwd,
                    iv                = iv,
                    category          = label,
                    notes             = notes,
                    domain            = domain,
                    packageName       = pkgName,
                    isWeak            = isWeak,
                    isDuplicate       = isDuplicate
                )
                withContext(Dispatchers.IO) {
                    passwordRepo.insert(newEntry)
                }
            }

            withContext(Dispatchers.IO) {
                val allUserEntries = passwordRepo.getAllPasswordsList(currentUserId)
                val digest = java.security.MessageDigest.getInstance("SHA-256")

                data class EntryMeta(val hash: ByteArray, val isWeak: Boolean)

                val metaMap = allUserEntries.associateWith { entry ->
                    try {
                        val plain = crypto.decrypt(entry.encryptedPassword, entry.iv)
                        val weak = PasswordStrengthEvaluator.evaluate(plain) == PasswordStrength.WEAK
                        val hash = digest.digest(plain.toByteArray(Charsets.UTF_8))
                        EntryMeta(hash, weak)
                    } catch (e: Exception) {
                        null
                    }
                }

                val hashCounts = mutableMapOf<String, Int>()
                for ((_, meta) in metaMap) {
                    if (meta == null) continue
                    val hexHash = meta.hash.joinToString("") { "%02x".format(it) }
                    hashCounts[hexHash] = (hashCounts[hexHash] ?: 0) + 1
                }

                for ((entry, meta) in metaMap) {
                    if (meta == null) continue
                    val hexHash = meta.hash.joinToString("") { "%02x".format(it) }
                    val newIsDuplicate = (hashCounts[hexHash] ?: 0) > 1
                    if (entry.isWeak != meta.isWeak || entry.isDuplicate != newIsDuplicate) {
                        passwordRepo.update(entry.copy(isWeak = meta.isWeak, isDuplicate = newIsDuplicate))
                    }
                }
            }

            finish()
        }
    }

    private fun normalizeDomain(raw: String): String {
        return raw
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
            .lowercase()
            .split("/")
            .first()
            .trim()
    }

    private fun setupGenerateButton() {
        binding.btnGeneratePassword.setOnClickListener {
            val sheet = PasswordGeneratorBottomSheet()
            sheet.onPasswordSelected = { generatedPassword ->
                binding.etPassword.setText(generatedPassword)
                updateStrengthIndicator(generatedPassword)
                binding.cardStrength.visibility = View.VISIBLE
            }
            sheet.show(supportFragmentManager, PasswordGeneratorBottomSheet.TAG)
        }
    }

    private fun setupPasswordStrengthWatcher() {
        binding.etPassword.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val text = s?.toString() ?: ""
                if (text.isEmpty()) {
                    binding.cardStrength.visibility = View.GONE
                    viewModel.resetBreachCheck()
                } else {
                    binding.cardStrength.visibility = View.VISIBLE
                    updateStrengthIndicator(text)
                    viewModel.checkPasswordBreach(text)
                }
            }
        })
    }

    private fun updateStrengthIndicator(password: String) {
        val strength = PasswordStrengthEvaluator.evaluate(password)
        val (progress, colorRes, labelRes) = when (strength) {
            PasswordStrength.WEAK   -> Triple(33,  R.color.strength_weak,   R.string.strength_weak)
            PasswordStrength.MEDIUM -> Triple(66,  R.color.strength_medium, R.string.strength_medium)
            PasswordStrength.STRONG -> Triple(100, R.color.strength_strong, R.string.strength_strong)
        }
        val color = ContextCompat.getColor(this, colorRes)
        binding.progressStrength.setIndicatorColor(color)
        binding.progressStrength.setProgressCompat(progress, true)
        binding.tvStrengthLabel.text = getString(labelRes)
        binding.tvStrengthLabel.setTextColor(color)
        binding.ivStrengthIcon.setColorFilter(color)
    }

    private fun setupBreachCheckObserver() {
        viewModel.breachResult.observe(this) { result ->
            when (result) {
                is BreachCheckResult.Idle -> {
                    binding.cardBreachCheck.visibility = View.GONE
                }
                is BreachCheckResult.Checking -> {
                    binding.cardBreachCheck.visibility = View.VISIBLE
                    binding.progressBreachCheck.visibility = View.VISIBLE
                    binding.ivBreachIcon.visibility = View.GONE
                    binding.tvBreachResult.text = getString(R.string.breach_checking)
                    binding.tvBreachResult.setTextColor(
                        ContextCompat.getColor(this, R.color.breach_error)
                    )
                }
                is BreachCheckResult.Safe -> {
                    binding.cardBreachCheck.visibility = View.VISIBLE
                    binding.progressBreachCheck.visibility = View.GONE
                    binding.ivBreachIcon.visibility = View.VISIBLE
                    binding.ivBreachIcon.setImageResource(R.drawable.ic_check_circle)
                    binding.ivBreachIcon.setColorFilter(
                        ContextCompat.getColor(this, R.color.breach_safe)
                    )
                    binding.tvBreachResult.text = getString(R.string.breach_safe)
                    binding.tvBreachResult.setTextColor(
                        ContextCompat.getColor(this, R.color.breach_safe)
                    )
                }
                is BreachCheckResult.Compromised -> {
                    binding.cardBreachCheck.visibility = View.VISIBLE
                    binding.progressBreachCheck.visibility = View.GONE
                    binding.ivBreachIcon.visibility = View.VISIBLE
                    binding.ivBreachIcon.setImageResource(R.drawable.ic_warning)
                    binding.ivBreachIcon.setColorFilter(
                        ContextCompat.getColor(this, R.color.breach_compromised)
                    )
                    binding.tvBreachResult.text = getString(R.string.breach_compromised, result.count)
                    binding.tvBreachResult.setTextColor(
                        ContextCompat.getColor(this, R.color.breach_compromised)
                    )
                }
                is BreachCheckResult.Error -> {
                    binding.cardBreachCheck.visibility = View.VISIBLE
                    binding.progressBreachCheck.visibility = View.GONE
                    binding.ivBreachIcon.visibility = View.GONE
                    binding.tvBreachResult.text = getString(R.string.breach_error)
                    binding.tvBreachResult.setTextColor(
                        ContextCompat.getColor(this, R.color.breach_error)
                    )
                }
            }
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
