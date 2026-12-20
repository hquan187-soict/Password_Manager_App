package com.example.password_manager_app.ui

import android.os.Bundle
import android.view.View
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.password_manager_app.PasswordManagerApp
import com.example.password_manager_app.R
import com.example.password_manager_app.data.local.AppDatabase
import com.example.password_manager_app.data.local.entity.PasswordEntry
import com.example.password_manager_app.data.local.entity.User
import com.example.password_manager_app.data.local.entity.Category
import com.example.password_manager_app.data.repository.PasswordRepository
import com.example.password_manager_app.data.repository.UserRepository
import com.example.password_manager_app.data.repository.CategoryRepository
import com.example.password_manager_app.databinding.ActivityBackupBinding
import com.example.password_manager_app.security.BackupCrypto
import com.example.password_manager_app.security.CryptoManager
import com.example.password_manager_app.security.SessionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import androidx.core.view.WindowCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BackupActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBackupBinding
    private lateinit var passwordRepo: PasswordRepository
    private lateinit var userRepo: UserRepository
    private lateinit var categoryRepo: CategoryRepository
    private lateinit var crypto: CryptoManager

    private var isGlobalMode = false

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            performExport(uri)
        }
    }

    private val importLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            performImport(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setFlags(FLAG_SECURE, FLAG_SECURE)
        binding = ActivityBackupBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val db = AppDatabase.getDatabase(application)
        passwordRepo = PasswordRepository(db.passwordDao())
        userRepo = UserRepository(db.userDao())
        categoryRepo = CategoryRepository(db.categoryDao())
        crypto = PasswordManagerApp.cryptoManager

        binding.toolbar.setNavigationOnClickListener { finish() }

        binding.btnExport.setOnClickListener { startExport() }
        binding.btnImport.setOnClickListener { startImport() }

        // Setup Global Admin Backup options if ADMIN
        val isAdmin = SessionManager.isAdmin(this)
        if (isAdmin) {
            binding.cardGlobalBackup.visibility = View.VISIBLE
            binding.btnGlobalExport.setOnClickListener { startGlobalExport() }
            binding.btnGlobalImport.setOnClickListener { startGlobalImport() }
        } else {
            binding.cardGlobalBackup.visibility = View.GONE
        }
    }

    private fun startExport() {
        val password = binding.etExportPassword.text?.toString() ?: ""
        if (password.length < 6) {
            binding.tilExportPassword.error = "Mật khẩu bảo vệ phải có ít nhất 6 ký tự"
            return
        }
        binding.tilExportPassword.error = null
        isGlobalMode = false

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        exportLauncher.launch("password_backup_$timestamp.pmbackup")
    }

    private fun startImport() {
        val password = binding.etImportPassword.text?.toString() ?: ""
        if (password.length < 6) {
            binding.tilImportPassword.error = "Vui lòng nhập mật khẩu bảo vệ"
            return
        }
        binding.tilImportPassword.error = null
        isGlobalMode = false

        AlertDialog.Builder(this)
            .setTitle("Lưu ý quan trọng")
            .setMessage(
                "File backup cá nhân chứa mật khẩu được mã hóa bằng khóa riêng của tài khoản gốc. " +
                "Nếu bạn nhập vào tài khoản khác, các mật khẩu sẽ KHÔNG giải mã được.\n\n" +
                "Chỉ nhập file backup vào đúng tài khoản đã xuất nó."
            )
            .setPositiveButton("Đã hiểu, tiếp tục") { _, _ ->
                importLauncher.launch("*/*")
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    private fun startGlobalExport() {
        if (!SessionManager.isAdmin(this)) {
            Toast.makeText(this, "Không có quyền", Toast.LENGTH_SHORT).show()
            return
        }
        val password = binding.etGlobalPassword.text?.toString() ?: ""
        if (password.length < 6) {
            binding.tilGlobalPassword.error = "Mật khẩu bảo vệ phải có ít nhất 6 ký tự"
            return
        }
        binding.tilGlobalPassword.error = null
        isGlobalMode = true

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        exportLauncher.launch("global_backup_$timestamp.pmbackup")
    }

    private fun startGlobalImport() {
        if (!SessionManager.isAdmin(this)) {
            Toast.makeText(this, "Không có quyền", Toast.LENGTH_SHORT).show()
            return
        }
        val password = binding.etGlobalPassword.text?.toString() ?: ""
        if (password.length < 6) {
            binding.tilGlobalPassword.error = "Vui lòng nhập mật khẩu bảo vệ"
            return
        }
        binding.tilGlobalPassword.error = null
        isGlobalMode = true

        importLauncher.launch("*/*")
    }

    private fun performExport(uri: android.net.Uri) {
        if (isGlobalMode) {
            performGlobalExport(uri)
        } else {
            performStandardExport(uri)
        }
    }

    private fun performImport(uri: android.net.Uri) {
        if (isGlobalMode) {
            performGlobalImport(uri)
        } else {
            performStandardImport(uri)
        }
    }

    private fun performStandardExport(uri: android.net.Uri) {
        val userId = SessionManager.getCurrentUserId(this@BackupActivity)
        setLoading(true)
        lifecycleScope.launch {
            try {
                val entries = withContext(Dispatchers.IO) {
                    passwordRepo.getAllPasswordsList(userId)
                }

                val jsonArray = JSONArray()
                for (entry in entries) {
                    val obj = JSONObject().apply {
                        put("title", entry.title)
                        put("username", entry.username)
                        put("encryptedPassword", entry.encryptedPassword)
                        put("iv", entry.iv)
                        put("category", entry.category)
                        put("notes", entry.notes)
                        put("packageName", entry.packageName)
                        put("domain", entry.domain)
                        put("isWeak", entry.isWeak)
                        put("isDuplicate", entry.isDuplicate)
                        put("createdAt", entry.createdAt)
                        put("updatedAt", entry.updatedAt)
                    }
                    jsonArray.put(obj)
                }

                val currentUser = withContext(Dispatchers.IO) {
                    userRepo.getUserById(userId)
                }

                val exportJson = JSONObject().apply {
                    put("version", 1)
                    put("exportedAt", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date()))
                    put("ownerUserId", userId)
                    put("ownerUsername", currentUser?.username ?: "")
                    put("ownerDekSalt", currentUser?.dekSalt ?: "")
                    put("entryCount", entries.size)
                    put("entries", jsonArray)
                }

                val masterPassword = binding.etExportPassword.text.toString()
                val encrypted = withContext(Dispatchers.IO) {
                    BackupCrypto.encrypt(exportJson.toString(), masterPassword)
                }

                val fileJson = JSONObject().apply {
                    put("format", "pm_backup")
                    put("version", 1)
                    put("salt", encrypted.salt)
                    put("iv", encrypted.iv)
                    put("data", encrypted.data)
                }

                withContext(Dispatchers.IO) {
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(fileJson.toString().toByteArray(Charsets.UTF_8))
                    }
                }

                setLoading(false)
                showResult("Xuất thành công!", "Đã xuất ${entries.size} bản ghi mật khẩu.")
                binding.etExportPassword.text?.clear()
            } catch (e: Exception) {
                setLoading(false)
                showResult("Lỗi khi xuất!", e.message ?: "Lỗi không xác định", false)
            }
        }
    }

    private fun performStandardImport(uri: android.net.Uri) {
        val userId = SessionManager.getCurrentUserId(this@BackupActivity)
        setLoading(true)
        lifecycleScope.launch {
            try {
                val fileContent = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.bufferedReader()?.readText()
                        ?: throw Exception("Không đọc được file")
                }

                val fileJson = JSONObject(fileContent)
                if (fileJson.optString("format") != "pm_backup") {
                    throw Exception("File không đúng định dạng backup")
                }

                val encryptedBackup = BackupCrypto.EncryptedBackup(
                    salt = fileJson.getString("salt"),
                    iv = fileJson.getString("iv"),
                    data = fileJson.getString("data")
                )

                val masterPassword = binding.etImportPassword.text.toString()
                val decryptedJson = withContext(Dispatchers.IO) {
                    BackupCrypto.decrypt(encryptedBackup, masterPassword)
                }

                val exportData = JSONObject(decryptedJson)
                val version = exportData.optInt("version", 0)
                if (version != 1) {
                    throw Exception("Phiên bản backup không tương thích (v$version)")
                }

                val ownerDekSalt = exportData.optString("ownerDekSalt", "")
                val ownerUsername = exportData.optString("ownerUsername", "")
                if (ownerDekSalt.isNotEmpty()) {
                    val currentUser = withContext(Dispatchers.IO) {
                        userRepo.getUserById(userId)
                    }
                    if (currentUser != null && currentUser.dekSalt != ownerDekSalt) {
                        val proceed = showCrossAccountWarning(ownerUsername)
                        if (!proceed) {
                            setLoading(false)
                            showResult("Đã hủy", "Nhập file backup bị hủy do không khớp tài khoản.", false)
                            return@launch
                        }
                    }
                }

                val entriesArray = exportData.getJSONArray("entries")
                var imported = 0
                var skipped = 0

                for (i in 0 until entriesArray.length()) {
                    val obj = entriesArray.getJSONObject(i)
                    val title = obj.getString("title")
                    val username = obj.getString("username")
                    val domain = obj.optString("domain", "")

                    val existing = if (domain.isNotEmpty()) {
                        withContext(Dispatchers.IO) {
                            passwordRepo.findByDomainAndUsername(userId, domain, username)
                        }
                    } else null

                    if (existing != null) {
                        val action = showConflictDialog(title, username)
                        when (action) {
                            ConflictAction.OVERWRITE -> {
                                val entry = existing.copy(
                                    title = title,
                                    encryptedPassword = obj.getString("encryptedPassword"),
                                    iv = obj.getString("iv"),
                                    category = obj.optString("category", "Mặc định"),
                                    notes = obj.optString("notes", ""),
                                    packageName = obj.optString("packageName", ""),
                                    domain = domain,
                                    isWeak = obj.optBoolean("isWeak", false),
                                    isDuplicate = obj.optBoolean("isDuplicate", false),
                                    updatedAt = System.currentTimeMillis()
                                )
                                withContext(Dispatchers.IO) { passwordRepo.update(entry) }
                                imported++
                            }
                            ConflictAction.SKIP -> {
                                skipped++
                            }
                            ConflictAction.CANCEL -> {
                                setLoading(false)
                                showResult("Nhập hủy bỏ", "Đã nhập $imported, bỏ qua $skipped bản ghi.", false)
                                return@launch
                            }
                        }
                    } else {
                        val entry = PasswordEntry(
                            userId = userId,
                            title = title,
                            username = username,
                            encryptedPassword = obj.getString("encryptedPassword"),
                            iv = obj.getString("iv"),
                            category = obj.optString("category", "Mặc định"),
                            notes = obj.optString("notes", ""),
                            packageName = obj.optString("packageName", ""),
                            domain = domain,
                            isWeak = obj.optBoolean("isWeak", false),
                            isDuplicate = obj.optBoolean("isDuplicate", false),
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                            updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                        )
                        withContext(Dispatchers.IO) { passwordRepo.insert(entry) }
                        imported++
                    }
                }

                setLoading(false)
                showResult("Nhập thành công!", "Đã nhập $imported bản ghi, bỏ qua $skipped bản ghi.")
                binding.etImportPassword.text?.clear()
            } catch (e: javax.crypto.AEADBadTagException) {
                setLoading(false)
                showResult("Sai mật khẩu!", "Mật khẩu bảo vệ không đúng. Vui lòng thử lại.", false)
            } catch (e: Exception) {
                setLoading(false)
                showResult("Lỗi khi nhập!", e.message ?: "Lỗi không xác định", false)
            }
        }
    }

    private fun performGlobalExport(uri: android.net.Uri) {
        if (!SessionManager.isAdmin(this)) {
            Toast.makeText(this, "Không có quyền", Toast.LENGTH_SHORT).show()
            return
        }
        setLoading(true)
        lifecycleScope.launch {
            try {
                val users = withContext(Dispatchers.IO) { userRepo.getAllUsersList() }
                val entries = withContext(Dispatchers.IO) { passwordRepo.getSystemAllPasswordsList() }
                val categories = withContext(Dispatchers.IO) { categoryRepo.getAllCategoriesList() }

                val usersArray = JSONArray()
                for (u in users) {
                    val obj = JSONObject().apply {
                        put("id", u.id)
                        put("username", u.username)
                        put("passwordHash", u.passwordHash)
                        put("salt", u.salt)
                        put("role", u.role)
                        put("dekEncrypted", u.dekEncrypted)
                        put("dekIv", u.dekIv)
                        put("dekSalt", u.dekSalt)
                        put("encryptionIterations", u.encryptionIterations)
                        put("bioDekEncrypted", u.bioDekEncrypted ?: JSONObject.NULL)
                        put("bioDekIv", u.bioDekIv ?: JSONObject.NULL)
                        put("createdAt", u.createdAt)
                    }
                    usersArray.put(obj)
                }

                val entriesArray = JSONArray()
                for (entry in entries) {
                    val obj = JSONObject().apply {
                        put("id", entry.id)
                        put("userId", entry.userId)
                        put("title", entry.title)
                        put("username", entry.username)
                        put("encryptedPassword", entry.encryptedPassword)
                        put("iv", entry.iv)
                        put("category", entry.category)
                        put("notes", entry.notes)
                        put("packageName", entry.packageName)
                        put("domain", entry.domain)
                        put("isWeak", entry.isWeak)
                        put("isDuplicate", entry.isDuplicate)
                        put("createdAt", entry.createdAt)
                        put("updatedAt", entry.updatedAt)
                    }
                    entriesArray.put(obj)
                }

                val categoriesArray = JSONArray()
                for (c in categories) {
                    val obj = JSONObject().apply {
                        put("id", c.id)
                        put("name", c.name)
                    }
                    categoriesArray.put(obj)
                }

                val exportJson = JSONObject().apply {
                    put("version", 1)
                    put("exportedAt", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date()))
                    put("users", usersArray)
                    put("entries", entriesArray)
                    put("categories", categoriesArray)
                }

                val globalPassword = binding.etGlobalPassword.text.toString()
                val encrypted = withContext(Dispatchers.IO) {
                    BackupCrypto.encrypt(exportJson.toString(), globalPassword)
                }

                val fileJson = JSONObject().apply {
                    put("format", "pm_global_backup")
                    put("version", 1)
                    put("salt", encrypted.salt)
                    put("iv", encrypted.iv)
                    put("data", encrypted.data)
                }

                withContext(Dispatchers.IO) {
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(fileJson.toString().toByteArray(Charsets.UTF_8))
                    }
                }

                setLoading(false)
                showResult("Xuất toàn hệ thống thành công!", "Đã xuất toàn bộ dữ liệu.")
                binding.etGlobalPassword.text?.clear()
            } catch (e: Exception) {
                setLoading(false)
                showResult("Lỗi khi xuất hệ thống!", e.message ?: "Lỗi không xác định", false)
            }
        }
    }

    private fun performGlobalImport(uri: android.net.Uri) {
        if (!SessionManager.isAdmin(this)) {
            Toast.makeText(this, "Không có quyền", Toast.LENGTH_SHORT).show()
            return
        }
        setLoading(true)
        lifecycleScope.launch {
            try {
                val fileContent = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.bufferedReader()?.readText()
                        ?: throw Exception("Không đọc được file")
                }

                val fileJson = JSONObject(fileContent)
                if (fileJson.optString("format") != "pm_global_backup") {
                    throw Exception("File không phải là file Sao lưu toàn hệ thống")
                }

                val encryptedBackup = BackupCrypto.EncryptedBackup(
                    salt = fileJson.getString("salt"),
                    iv = fileJson.getString("iv"),
                    data = fileJson.getString("data")
                )

                val globalPassword = binding.etGlobalPassword.text.toString()
                val decryptedJson = withContext(Dispatchers.IO) {
                    BackupCrypto.decrypt(encryptedBackup, globalPassword)
                }

                val exportData = JSONObject(decryptedJson)
                val version = exportData.optInt("version", 0)
                if (version != 1) {
                    throw Exception("Phiên bản backup không tương thích (v$version)")
                }

                val db = AppDatabase.getDatabase(applicationContext)

                // 1. Restore categories
                val categoriesArray = exportData.optJSONArray("categories")
                if (categoriesArray != null) {
                    for (i in 0 until categoriesArray.length()) {
                        val obj = categoriesArray.getJSONObject(i)
                        val name = obj.getString("name")
                        withContext(Dispatchers.IO) {
                            categoryRepo.insertCategory(Category(name = name))
                        }
                    }
                }

                // 2. Restore users & Map user IDs (oldId -> newId)
                val usersArray = exportData.getJSONArray("users")
                val userIdMap = mutableMapOf<Int, Int>()

                for (i in 0 until usersArray.length()) {
                    val obj = usersArray.getJSONObject(i)
                    val oldId = obj.getInt("id")
                    val username = obj.getString("username")
                    val passwordHash = obj.getString("passwordHash")
                    val salt = obj.getString("salt")
                    val role = obj.getString("role")
                    val dekEncrypted = obj.getString("dekEncrypted")
                    val dekIv = obj.getString("dekIv")
                    val dekSalt = obj.getString("dekSalt")
                    val encryptionIterations = obj.optInt("encryptionIterations", 100_000)
                    val bioDekEncrypted = if (obj.isNull("bioDekEncrypted")) null else obj.getString("bioDekEncrypted")
                    val bioDekIv = if (obj.isNull("bioDekIv")) null else obj.getString("bioDekIv")
                    val createdAt = obj.optLong("createdAt", System.currentTimeMillis())

                    val existing = withContext(Dispatchers.IO) {
                        userRepo.getUserByUsername(username)
                    }

                    if (existing != null) {
                        val action = showUserConflictDialog(username)
                        when (action) {
                            ConflictAction.OVERWRITE -> {
                                val updatedUser = existing.copy(
                                    passwordHash = passwordHash,
                                    salt = salt,
                                    role = role,
                                    dekEncrypted = dekEncrypted,
                                    dekIv = dekIv,
                                    dekSalt = dekSalt,
                                    encryptionIterations = encryptionIterations,
                                    bioDekEncrypted = bioDekEncrypted,
                                    bioDekIv = bioDekIv
                                )
                                withContext(Dispatchers.IO) {
                                    userRepo.updateUser(updatedUser)
                                }
                                userIdMap[oldId] = existing.id
                            }
                            ConflictAction.SKIP -> {
                                userIdMap[oldId] = existing.id
                            }
                            ConflictAction.CANCEL -> {
                                setLoading(false)
                                showResult("Hủy khôi phục", "Khôi phục toàn hệ thống bị hủy bởi Admin.", false)
                                return@launch
                            }
                        }
                    } else {
                        val newUser = User(
                            username = username,
                            passwordHash = passwordHash,
                            salt = salt,
                            role = role,
                            dekEncrypted = dekEncrypted,
                            dekIv = dekIv,
                            dekSalt = dekSalt,
                            encryptionIterations = encryptionIterations,
                            bioDekEncrypted = bioDekEncrypted,
                            bioDekIv = bioDekIv,
                            createdAt = createdAt
                        )
                        val newId = withContext(Dispatchers.IO) {
                            userRepo.insertUser(newUser)
                        }
                        userIdMap[oldId] = newId.toInt()
                    }
                }

                // 3. Restore password entries
                val entriesArray = exportData.getJSONArray("entries")
                var imported = 0

                for (i in 0 until entriesArray.length()) {
                    val obj = entriesArray.getJSONObject(i)
                    val oldUserId = obj.getInt("userId")
                    val newUserId = userIdMap[oldUserId] ?: continue

                    val title = obj.getString("title")
                    val username = obj.getString("username")
                    val encryptedPassword = obj.getString("encryptedPassword")
                    val iv = obj.getString("iv")
                    val category = obj.optString("category", "Mặc định")
                    val notes = obj.optString("notes", "")
                    val packageName = obj.optString("packageName", "")
                    val domain = obj.optString("domain", "")
                    val isWeak = obj.optBoolean("isWeak", false)
                    val isDuplicate = obj.optBoolean("isDuplicate", false)
                    val createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    val updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())

                    // Overwrite if exact match for this mapped user exists
                    val existing = if (domain.isNotEmpty()) {
                        withContext(Dispatchers.IO) {
                            passwordRepo.findByDomainAndUsername(newUserId, domain, username)
                        }
                    } else null

                    if (existing != null) {
                        val entry = existing.copy(
                            title = title,
                            encryptedPassword = encryptedPassword,
                            iv = iv,
                            category = category,
                            notes = notes,
                            packageName = packageName,
                            domain = domain,
                            isWeak = isWeak,
                            isDuplicate = isDuplicate,
                            updatedAt = updatedAt
                        )
                        withContext(Dispatchers.IO) { passwordRepo.update(entry) }
                    } else {
                        val entry = PasswordEntry(
                            userId = newUserId,
                            title = title,
                            username = username,
                            encryptedPassword = encryptedPassword,
                            iv = iv,
                            category = category,
                            notes = notes,
                            packageName = packageName,
                            domain = domain,
                            isWeak = isWeak,
                            isDuplicate = isDuplicate,
                            createdAt = createdAt,
                            updatedAt = updatedAt
                        )
                        withContext(Dispatchers.IO) { passwordRepo.insert(entry) }
                    }
                    imported++
                }

                setLoading(false)
                showResult("Khôi phục toàn hệ thống thành công!", "Đã nạp thành công $imported bản ghi mật khẩu.")
                binding.etGlobalPassword.text?.clear()
            } catch (e: javax.crypto.AEADBadTagException) {
                setLoading(false)
                showResult("Sai mật khẩu!", "Mật khẩu bảo vệ không đúng. Vui lòng thử lại.", false)
            } catch (e: Exception) {
                setLoading(false)
                showResult("Lỗi khi nhập toàn hệ thống!", e.message ?: "Lỗi không xác định", false)
            }
        }
    }

    private suspend fun showCrossAccountWarning(ownerUsername: String): Boolean {
        return withContext(Dispatchers.Main) {
            kotlin.coroutines.suspendCoroutine { cont ->
                AlertDialog.Builder(this@BackupActivity)
                    .setTitle("Cảnh báo: File backup không tương thích")
                    .setMessage(getString(R.string.backup_cross_account_warning, ownerUsername))
                    .setNegativeButton("Hủy bỏ") { _, _ -> cont.resumeWith(Result.success(false)) }
                    .setPositiveButton("Vẫn tiếp tục") { _, _ -> cont.resumeWith(Result.success(true)) }
                    .setCancelable(false)
                    .show()
            }
        }
    }

    private enum class ConflictAction { OVERWRITE, SKIP, CANCEL }

    private suspend fun showConflictDialog(title: String, username: String): ConflictAction {
        return withContext(Dispatchers.Main) {
            kotlin.coroutines.suspendCoroutine { cont ->
                AlertDialog.Builder(this@BackupActivity)
                    .setTitle("Bản ghi đã tồn tại")
                    .setMessage("\"$title\" ($username) đã có trong dữ liệu. Bạn muốn làm gì?")
                    .setPositiveButton("Ghi đè") { _, _ -> cont.resumeWith(Result.success(ConflictAction.OVERWRITE)) }
                    .setNegativeButton("Bỏ qua") { _, _ -> cont.resumeWith(Result.success(ConflictAction.SKIP)) }
                    .setNeutralButton("Hủy tất cả") { _, _ -> cont.resumeWith(Result.success(ConflictAction.CANCEL)) }
                    .setCancelable(false)
                    .show()
            }
        }
    }

    private suspend fun showUserConflictDialog(username: String): ConflictAction {
        return withContext(Dispatchers.Main) {
            kotlin.coroutines.suspendCoroutine { cont ->
                AlertDialog.Builder(this@BackupActivity)
                    .setTitle("Người dùng đã tồn tại")
                    .setMessage("Tài khoản \"$username\" đã tồn tại trên hệ thống. Bạn muốn làm gì?")
                    .setPositiveButton("Ghi đè") { _, _ -> cont.resumeWith(Result.success(ConflictAction.OVERWRITE)) }
                    .setNegativeButton("Bỏ qua") { _, _ -> cont.resumeWith(Result.success(ConflictAction.SKIP)) }
                    .setNeutralButton("Hủy tất cả") { _, _ -> cont.resumeWith(Result.success(ConflictAction.CANCEL)) }
                    .setCancelable(false)
                    .show()
            }
        }
    }

    private fun setLoading(loading: Boolean) {
        binding.progressBar.visibility = if (loading) View.VISIBLE else View.GONE
        binding.btnExport.isEnabled = !loading
        binding.btnImport.isEnabled = !loading
        if (SessionManager.isAdmin(this)) {
            binding.btnGlobalExport.isEnabled = !loading
            binding.btnGlobalImport.isEnabled = !loading
        }
    }

    private fun showResult(title: String, detail: String, success: Boolean = true) {
        binding.cardResult.visibility = View.VISIBLE
        binding.tvResultTitle.text = title
        binding.tvResultDetail.text = detail
        val iconRes = if (success) R.drawable.ic_check_circle else R.drawable.ic_warning
        val colorRes = if (success) R.color.strength_strong else R.color.danger
        binding.ivResultIcon.setImageResource(iconRes)
        binding.ivResultIcon.setColorFilter(
            androidx.core.content.ContextCompat.getColor(this, colorRes)
        )
    }
}
