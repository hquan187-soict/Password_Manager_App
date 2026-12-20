package com.example.password_manager_app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.widget.SearchView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.password_manager_app.data.local.AppDatabase
import com.example.password_manager_app.data.remote.HibpApiClient
import com.example.password_manager_app.data.repository.BreachRepository
import com.example.password_manager_app.data.repository.CategoryRepository
import com.example.password_manager_app.data.repository.PasswordRepository
import com.example.password_manager_app.databinding.ActivityMainBinding
import com.example.password_manager_app.security.SessionManager
import com.example.password_manager_app.ui.AddEditPasswordActivity
import com.example.password_manager_app.ui.AdminCategoriesActivity
import com.example.password_manager_app.ui.AdminConfigActivity
import com.example.password_manager_app.ui.BackupActivity
import com.example.password_manager_app.ui.LockActivity
import com.example.password_manager_app.ui.LoginActivity
import com.example.password_manager_app.ui.MainViewModel
import com.example.password_manager_app.ui.MainViewModelFactory
import com.example.password_manager_app.ui.SecurityReportActivity
import com.example.password_manager_app.ui.SettingsActivity
import com.example.password_manager_app.ui.AdminUsersActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.shape.RelativeCornerSize
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.password_manager_app.ui.adapter.PasswordAdapter

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var viewModel: MainViewModel
    private lateinit var adapter: PasswordAdapter

    private val clipboardHandler = Handler(Looper.getMainLooper())
    private var clipboardClearRunnable: Runnable? = null
    private var isSearchActive = false

    private enum class Tab { VAULT, SECURITY, SETTINGS, ADMIN }
    private var currentTab = Tab.VAULT

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setFlags(FLAG_SECURE, FLAG_SECURE)

        if (!SessionManager.isLoggedIn(this)) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupToolbar()
        setupViewModel()
        setupRecyclerView()
        observeData()
        setupFab()
        setupBottomNav()
        bindProfile()
    }

    override fun onResume() {
        super.onResume()
        if (PasswordManagerApp.lockManager.shouldLockNow() || !PasswordManagerApp.cryptoManager.isUnlocked()) {
            startActivity(LockActivity.buildLockIntent(this))
            finish()
            return
        }
        lifecycleScope.launch {
            val userId = SessionManager.getCurrentUserId(this@MainActivity)
            if (userId != -1) {
                val db = AppDatabase.getDatabase(applicationContext)
                val user = withContext(Dispatchers.IO) {
                    db.userDao().getUserById(userId)
                }
                if (user == null) {
                    SessionManager.logout(this@MainActivity)
                    PasswordManagerApp.cryptoManager.lock()
                    Toast.makeText(this@MainActivity, "Tài khoản không tồn tại", Toast.LENGTH_SHORT).show()
                    startActivity(Intent(this@MainActivity, LoginActivity::class.java))
                    finish()
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        clipboardClearRunnable?.let { clipboardHandler.removeCallbacks(it) }
    }

    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        val displayName = SessionManager.getDisplayName(this)
        val name = if (!displayName.isNullOrBlank()) displayName else SessionManager.getCurrentUsername(this)
        if (!name.isNullOrBlank()) {
            binding.toolbar.subtitle = getString(R.string.greeting_format, name)
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_main, menu)

        val searchItem = menu.findItem(R.id.action_search)
        val searchView = searchItem.actionView as SearchView

        searchView.queryHint = getString(R.string.search_hint)

        searchView.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean {
                viewModel.setSearchQuery(query?.trim() ?: "")
                return true
            }
            override fun onQueryTextChange(newText: String?): Boolean {
                viewModel.setSearchQuery(newText?.trim() ?: "")
                return true
            }
        })

        searchItem.setOnActionExpandListener(object : MenuItem.OnActionExpandListener {
            override fun onMenuItemActionExpand(item: MenuItem): Boolean {
                isSearchActive = true
                binding.chipScrollView.visibility = View.GONE
                return true
            }
            override fun onMenuItemActionCollapse(item: MenuItem): Boolean {
                isSearchActive = false
                if (currentTab == Tab.VAULT) {
                    binding.chipScrollView.visibility = View.VISIBLE
                }
                viewModel.setSearchQuery("")
                return true
            }
        })

        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        menu.findItem(R.id.action_search)?.isVisible = currentTab == Tab.VAULT
        return super.onPrepareOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_profile -> {
                binding.bottomNav.selectedItemId = R.id.nav_settings
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun setupViewModel() {
        val db = AppDatabase.getDatabase(application)
        val passwordRepo = PasswordRepository(db.passwordDao())
        val categoryRepo = CategoryRepository(db.categoryDao())
        val breachRepo = BreachRepository(HibpApiClient())
        val factory = MainViewModelFactory(application, passwordRepo, categoryRepo, breachRepo)
        viewModel = ViewModelProvider(this, factory)[MainViewModel::class.java]
    }

    private fun setupRecyclerView() {
        adapter = PasswordAdapter(
            onItemClick = { entry ->
                val intent = Intent(this, AddEditPasswordActivity::class.java)
                intent.putExtra(AddEditPasswordActivity.EXTRA_ENTRY_ID, entry.id)
                startActivity(intent)
            },
            onItemLongClick = { entry ->
                AlertDialog.Builder(this)
                    .setTitle("Xóa mật khẩu")
                    .setMessage("Bạn có chắc muốn xóa \"${entry.title}\" không?")
                    .setPositiveButton("Xóa") { _, _ -> viewModel.delete(entry) }
                    .setNegativeButton("Hủy", null)
                    .show()
            },
            onFavoriteClick = { entry ->
                val db = AppDatabase.getDatabase(applicationContext)
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        db.passwordDao().setFavorite(entry.id, !entry.isFavorite)
                    }
                    val msgRes = if (!entry.isFavorite) R.string.favorite_pinned else R.string.favorite_unpinned
                    Snackbar.make(binding.root, msgRes, Snackbar.LENGTH_SHORT)
                        .setAnchorView(binding.bottomNav)
                        .show()
                }
            },
            onCopyClick = { entry ->
                try {
                    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val decryptedPassword = PasswordManagerApp.cryptoManager.decrypt(entry.encryptedPassword, entry.iv)
                    val clip = ClipData.newPlainText("password", decryptedPassword)
                    clipboard.setPrimaryClip(clip)

                    clipboardClearRunnable?.let { clipboardHandler.removeCallbacks(it) }

                    val clipTimeout = PasswordManagerApp.appPreferences.getClipboardTimeout()
                    val message = if (clipTimeout > 0) {
                        clipboardClearRunnable = Runnable { clearClipboard() }
                        clipboardHandler.postDelayed(clipboardClearRunnable!!, clipTimeout)
                        getString(R.string.copied_autoclear_format, entry.title, clipTimeout / 1000)
                    } else {
                        getString(R.string.copied_format, entry.title)
                    }
                    Snackbar.make(binding.root, message, Snackbar.LENGTH_SHORT)
                        .setAnchorView(binding.bottomNav)
                        .show()
                } catch (e: Exception) {
                    Snackbar.make(binding.root, "Lỗi khi giải mã mật khẩu", Snackbar.LENGTH_SHORT)
                        .setAnchorView(binding.bottomNav)
                        .show()
                }
            }
        )
        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.adapter = adapter
        attachSwipeToDelete()
    }

    /** Swipe-left to delete with undo Snackbar (uses existing ViewModel delete/insert). */
    private fun attachSwipeToDelete() {
        val deleteIcon = AppCompatResources.getDrawable(this, R.drawable.ic_delete)!!
        val swipeBackground = ColorDrawable(ContextCompat.getColor(this, R.color.danger))

        val callback = object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT) {
            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ) = false

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                val position = viewHolder.bindingAdapterPosition
                if (position == RecyclerView.NO_POSITION) return
                val entry = adapter.currentList[position]
                viewModel.delete(entry)
                Snackbar.make(binding.root, getString(R.string.deleted_format, entry.title), Snackbar.LENGTH_LONG)
                    .setAnchorView(binding.bottomNav)
                    .setAction(R.string.undo) { viewModel.insert(entry) }
                    .show()
            }

            override fun onChildDraw(
                c: Canvas,
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                dX: Float,
                dY: Float,
                actionState: Int,
                isCurrentlyActive: Boolean
            ) {
                val itemView = viewHolder.itemView
                if (dX < 0) {
                    swipeBackground.setBounds(
                        itemView.right + dX.toInt(), itemView.top,
                        itemView.right, itemView.bottom
                    )
                    swipeBackground.draw(c)

                    val iconMargin = (itemView.height - deleteIcon.intrinsicHeight) / 2
                    val iconTop = itemView.top + iconMargin
                    deleteIcon.setBounds(
                        itemView.right - iconMargin - deleteIcon.intrinsicWidth,
                        iconTop,
                        itemView.right - iconMargin,
                        iconTop + deleteIcon.intrinsicHeight
                    )
                    deleteIcon.draw(c)
                }
                super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
            }
        }
        ItemTouchHelper(callback).attachToRecyclerView(binding.recyclerView)
    }

    private fun clearClipboard() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            clipboard.clearPrimaryClip()
        } else {
            clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
        }
        Toast.makeText(this, "Clipboard đã được xóa", Toast.LENGTH_SHORT).show()
    }

    private fun observeData() {
        viewModel.allPasswords.observe(this) { passwords ->
            adapter.submitList(passwords)
            binding.emptyState.visibility =
                if (passwords.isEmpty()) View.VISIBLE else View.GONE
        }

        buildLabelChips()
    }

    private fun buildLabelChips() {
        val chipGroup = binding.chipGroupCategories
        chipGroup.removeAllViews()

        val allChip = Chip(this).apply {
            text = getString(R.string.category_all)
            isCheckable = true
            isChecked = viewModel.getSelectedCategory().isBlank()
            applyPillFilterStyle()
            setOnClickListener {
                viewModel.setSelectedCategory("")
            }
        }
        chipGroup.addView(allChip)

        val labels = com.example.password_manager_app.ui.AddEditPasswordActivity.LABEL_OPTIONS
        for (name in labels) {
            val chip = Chip(this).apply {
                text = name
                isCheckable = true
                isChecked = viewModel.getSelectedCategory() == name
                applyPillFilterStyle()
                setOnClickListener {
                    viewModel.setSelectedCategory(name)
                }
            }
            chipGroup.addView(chip)
        }
    }

    /** Pill-shape filter chip: borderless, fully filled when selected. */
    private fun Chip.applyPillFilterStyle() {
        chipBackgroundColor = AppCompatResources.getColorStateList(context, R.color.chip_filter_bg)
        setTextColor(AppCompatResources.getColorStateList(context, R.color.chip_filter_text))
        chipStrokeWidth = 0f
        isCheckedIconVisible = false
        shapeAppearanceModel = shapeAppearanceModel.toBuilder()
            .setAllCornerSizes(RelativeCornerSize(0.5f))
            .build()
    }

    private fun setupFab() {
        if (SessionManager.isAdmin(this)) {
            binding.fab.hide()
            binding.fab.isEnabled = false
            return
        }
        binding.fab.setOnClickListener {
            startActivity(Intent(this, AddEditPasswordActivity::class.java))
        }
        binding.btnEmptyAdd.setOnClickListener {
            startActivity(Intent(this, AddEditPasswordActivity::class.java))
        }
    }

    private fun setupBottomNav() {
        val isAdmin = SessionManager.isAdmin(this)
        binding.bottomNav.menu.findItem(R.id.nav_admin).isVisible = isAdmin
        binding.cardSecurityReport.visibility = if (isAdmin) View.VISIBLE else View.GONE

        if (isAdmin) {
            binding.bottomNav.menu.findItem(R.id.nav_vault).isVisible = false
            binding.bottomNav.menu.findItem(R.id.nav_security).isVisible = false
            binding.bottomNav.selectedItemId = R.id.nav_admin
            showTab(Tab.ADMIN)
        }

        binding.bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_vault -> showTab(Tab.VAULT)
                R.id.nav_security -> showTab(Tab.SECURITY)
                R.id.nav_settings -> showTab(Tab.SETTINGS)
                R.id.nav_admin -> showTab(Tab.ADMIN)
            }
            true
        }

        binding.cardSecurityReport.setOnClickListener {
            startActivity(Intent(this, SecurityReportActivity::class.java))
        }
        binding.cardBackup.setOnClickListener {
            startActivity(Intent(this, BackupActivity::class.java))
        }
        binding.cardOpenSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        binding.cardAdminUsers.setOnClickListener {
            startActivity(Intent(this, AdminUsersActivity::class.java))
        }
        binding.cardAdminCategories.setOnClickListener {
            startActivity(Intent(this, AdminCategoriesActivity::class.java))
        }
        binding.cardAdminConfig.setOnClickListener {
            startActivity(Intent(this, AdminConfigActivity::class.java))
        }
        binding.btnLogoutProfile.setOnClickListener {
            SessionManager.logout(this)
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
        }
    }

    private fun showTab(tab: Tab) {
        currentTab = tab
        setTabContainerVisible(binding.vaultContainer, tab == Tab.VAULT)
        setTabContainerVisible(binding.securityContainer, tab == Tab.SECURITY)
        setTabContainerVisible(binding.settingsContainer, tab == Tab.SETTINGS)
        setTabContainerVisible(binding.adminContainer, tab == Tab.ADMIN)
        binding.chipScrollView.visibility =
            if (tab == Tab.VAULT && !isSearchActive) View.VISIBLE else View.GONE

        if (tab == Tab.VAULT) binding.fab.show() else binding.fab.hide()
        if (tab == Tab.ADMIN) loadAdminDashboard()
        binding.appBarLayout.setExpanded(true, false)

        supportActionBar?.title = when (tab) {
            Tab.VAULT -> getString(R.string.app_name)
            Tab.SECURITY -> getString(R.string.nav_security)
            Tab.SETTINGS -> getString(R.string.profile_title)
            Tab.ADMIN -> getString(R.string.nav_admin)
        }
        val displayName = SessionManager.getDisplayName(this)
        val name = if (!displayName.isNullOrBlank()) displayName else SessionManager.getCurrentUsername(this)
        binding.toolbar.subtitle = if (tab == Tab.VAULT && !name.isNullOrBlank()) {
            getString(R.string.greeting_format, name)
        } else {
            null
        }
        invalidateOptionsMenu()
    }

    /** Short fade-in when a tab container becomes visible. */
    private fun setTabContainerVisible(view: View, visible: Boolean) {
        if (visible && view.visibility != View.VISIBLE) {
            view.alpha = 0f
            view.visibility = View.VISIBLE
            view.animate().alpha(1f).setDuration(180).start()
        } else if (!visible && view.visibility == View.VISIBLE) {
            view.animate().cancel()
            view.alpha = 1f
            view.visibility = View.GONE
        }
    }

    private fun loadAdminDashboard() {
        val db = AppDatabase.getDatabase(applicationContext)
        lifecycleScope.launch {
            val userCount = withContext(Dispatchers.IO) { db.userDao().getUserCount() }
            val passwordCount = withContext(Dispatchers.IO) { db.passwordDao().getSystemPasswordCount() }
            val weakCount = withContext(Dispatchers.IO) { db.passwordDao().getSystemWeakCount() }
            val duplicateCount = withContext(Dispatchers.IO) { db.passwordDao().getSystemDuplicateCount() }

            binding.tvDashboardUserCount.text = userCount.toString()
            binding.tvDashboardPasswordCount.text = passwordCount.toString()
            binding.tvDashboardWeakCount.text = weakCount.toString()
            binding.tvDashboardDuplicateCount.text = duplicateCount.toString()
        }
    }

    private companion object {
        val AVATAR_COLORS = intArrayOf(
            R.color.avatar_1, R.color.avatar_2, R.color.avatar_3, R.color.avatar_4,
            R.color.avatar_5, R.color.avatar_6, R.color.avatar_7, R.color.avatar_8
        )
    }

    private fun bindProfile() {
        val username = SessionManager.getCurrentUsername(this) ?: "User"
        val displayName = SessionManager.getDisplayName(this)
        val name = if (!displayName.isNullOrBlank()) displayName else username

        binding.profileHeader.tvProfileAvatar.text = name.firstOrNull()?.uppercase() ?: "?"
        applyAvatarColor(SessionManager.getAvatarColor(this))
        binding.profileHeader.tvProfileName.text = name
        binding.profileHeader.tvProfileUsername.text = username
        binding.profileHeader.tvProfileRole.text = getString(
            if (SessionManager.isAdmin(this)) R.string.admin_badge else R.string.user_badge
        )

        binding.profileHeader.btnChangeAvatar.setOnClickListener { showAvatarColorDialog() }
        binding.profileHeader.btnEditDisplayName.setOnClickListener { showEditDisplayNameDialog() }
    }

    private fun applyAvatarColor(colorIndex: Int) {
        val safeIndex = colorIndex.coerceIn(0, AVATAR_COLORS.size - 1)
        val color = ContextCompat.getColor(this, AVATAR_COLORS[safeIndex])
        val bg = binding.profileHeader.tvProfileAvatar.background.mutate() as GradientDrawable
        bg.setColor(color)
    }

    private fun showAvatarColorDialog() {
        val size = resources.getDimensionPixelSize(android.R.dimen.app_icon_size)
        val padding = (8 * resources.displayMetrics.density).toInt()

        val grid = android.widget.GridLayout(this).apply {
            columnCount = 4
            setPadding(padding, padding, padding, padding)
        }

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.profile_avatar_color_title)
            .setView(grid)
            .setNegativeButton(android.R.string.cancel, null)
            .create()

        for (i in AVATAR_COLORS.indices) {
            val swatch = View(this).apply {
                val params = android.widget.GridLayout.LayoutParams().apply {
                    width = size
                    height = size
                    setMargins(padding, padding, padding, padding)
                }
                layoutParams = params
                val oval = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(ContextCompat.getColor(this@MainActivity, AVATAR_COLORS[i]))
                }
                background = oval
                setOnClickListener { onAvatarColorSelected(i); dialog.dismiss() }
            }
            grid.addView(swatch)
        }

        dialog.show()
    }

    private fun onAvatarColorSelected(colorIndex: Int) {
        val userId = SessionManager.getCurrentUserId(this)
        val db = AppDatabase.getDatabase(applicationContext)
        lifecycleScope.launch {
            val user = withContext(Dispatchers.IO) { db.userDao().getUserById(userId) } ?: return@launch
            val updated = user.copy(avatarColor = colorIndex)
            withContext(Dispatchers.IO) { db.userDao().updateUser(updated) }
            SessionManager.updateProfile(this@MainActivity, updated.displayName, colorIndex)
            applyAvatarColor(colorIndex)
            Toast.makeText(this@MainActivity, R.string.profile_avatar_color_saved, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showEditDisplayNameDialog() {
        val inputLayout = TextInputLayout(this, null, com.google.android.material.R.attr.textInputOutlinedStyle).apply {
            hint = getString(R.string.profile_display_name_hint)
            counterMaxLength = 30
            isCounterEnabled = true
            setPadding(
                (24 * resources.displayMetrics.density).toInt(),
                (16 * resources.displayMetrics.density).toInt(),
                (24 * resources.displayMetrics.density).toInt(),
                0
            )
        }
        val editText = TextInputEditText(inputLayout.context).apply {
            val current = SessionManager.getDisplayName(this@MainActivity)
            if (!current.isNullOrBlank()) setText(current)
        }
        inputLayout.addView(editText)

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.profile_edit_display_name)
            .setView(inputLayout)
            .setPositiveButton(R.string.save) { _, _ ->
                val newName = editText.text?.toString()?.trim() ?: ""
                if (newName.isBlank() || newName.length > 30) return@setPositiveButton
                onDisplayNameSaved(newName)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun onDisplayNameSaved(newName: String) {
        val userId = SessionManager.getCurrentUserId(this)
        val db = AppDatabase.getDatabase(applicationContext)
        lifecycleScope.launch {
            val user = withContext(Dispatchers.IO) { db.userDao().getUserById(userId) } ?: return@launch
            val updated = user.copy(displayName = newName)
            withContext(Dispatchers.IO) { db.userDao().updateUser(updated) }
            SessionManager.updateProfile(this@MainActivity, newName, updated.avatarColor)
            bindProfile()
            setupToolbar()
            Toast.makeText(this@MainActivity, R.string.profile_display_name_saved, Toast.LENGTH_SHORT).show()
        }
    }
}
