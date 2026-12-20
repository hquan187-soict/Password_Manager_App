package com.example.password_manager_app.ui

import android.os.Bundle
import android.view.View
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.password_manager_app.data.local.AppDatabase
import com.example.password_manager_app.data.local.entity.Category
import com.example.password_manager_app.data.repository.CategoryRepository
import com.example.password_manager_app.data.repository.PasswordRepository
import com.example.password_manager_app.databinding.ActivityAdminCategoriesBinding
import com.example.password_manager_app.security.SessionManager
import com.example.password_manager_app.ui.adapter.CategoryAdapter
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AdminCategoriesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAdminCategoriesBinding
    private lateinit var categoryRepo: CategoryRepository
    private lateinit var passwordRepo: PasswordRepository
    private lateinit var adapter: CategoryAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setFlags(FLAG_SECURE, FLAG_SECURE)

        if (!SessionManager.isAdmin(this)) {
            Toast.makeText(this, "Không có quyền truy cập", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        binding = ActivityAdminCategoriesBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val db = AppDatabase.getDatabase(application)
        categoryRepo = CategoryRepository(db.categoryDao())
        passwordRepo = PasswordRepository(db.passwordDao())

        binding.toolbar.setNavigationOnClickListener { finish() }

        setupRecyclerView()
        observeData()

        binding.fabAdd.setOnClickListener { showAddDialog() }
    }

    private fun setupRecyclerView() {
        adapter = CategoryAdapter(
            onEditClick = { category -> showEditDialog(category) },
            onDeleteClick = { category -> confirmDelete(category) }
        )
        binding.recyclerCategories.layoutManager = LinearLayoutManager(this)
        binding.recyclerCategories.adapter = adapter
    }

    private fun observeData() {
        lifecycleScope.launch {
            categoryRepo.allCategories.collect { categories ->
                adapter.submitList(categories)
                binding.emptyState.visibility =
                    if (categories.isEmpty()) View.VISIBLE else View.GONE
            }
        }
    }

    private fun showAddDialog() {
        val input = EditText(this).apply {
            hint = "Tên danh mục"
            setPadding(60, 40, 60, 20)
        }
        AlertDialog.Builder(this)
            .setTitle("Thêm danh mục mới")
            .setView(input)
            .setPositiveButton("Thêm") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    lifecycleScope.launch {
                        withContext(Dispatchers.IO) {
                            categoryRepo.insertCategory(Category(name = name))
                        }
                    }
                }
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    private fun showEditDialog(category: Category) {
        val input = EditText(this).apply {
            setText(category.name)
            setPadding(60, 40, 60, 20)
        }
        AlertDialog.Builder(this)
            .setTitle("Sửa danh mục")
            .setView(input)
            .setPositiveButton("Lưu") { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isNotEmpty() && newName != category.name) {
                    lifecycleScope.launch {
                        withContext(Dispatchers.IO) {
                            passwordRepo.updateCategoryNameAllUsers(category.name, newName)
                            categoryRepo.updateCategory(category.copy(name = newName))
                        }
                    }
                }
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    private fun confirmDelete(category: Category) {
        lifecycleScope.launch {
            val count = withContext(Dispatchers.IO) {
                passwordRepo.getPasswordCountByCategoryAllUsers(category.name)
            }
            val message = if (count > 0) {
                "Danh mục \"${category.name}\" đang được dùng bởi $count mật khẩu (tất cả người dùng). " +
                    "Xóa sẽ chuyển các mật khẩu đó về 'Mặc định'. Tiếp tục?"
            } else {
                "Bạn có chắc muốn xóa danh mục \"${category.name}\"?"
            }

            AlertDialog.Builder(this@AdminCategoriesActivity)
                .setTitle("Xóa danh mục")
                .setMessage(message)
                .setPositiveButton("Xóa") { _, _ ->
                    lifecycleScope.launch {
                        withContext(Dispatchers.IO) {
                            if (count > 0) {
                                passwordRepo.updateCategoryNameAllUsers(category.name, "Mặc định")
                            }
                            categoryRepo.deleteCategory(category)
                        }
                    }
                }
                .setNegativeButton("Hủy", null)
                .show()
        }
    }
}
