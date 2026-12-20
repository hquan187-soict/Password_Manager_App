package com.example.password_manager_app.ui

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.password_manager_app.R
import com.example.password_manager_app.data.local.AppDatabase
import com.example.password_manager_app.data.local.entity.User
import com.example.password_manager_app.data.repository.UserRepository
import com.example.password_manager_app.databinding.ActivityAdminUsersBinding
import com.example.password_manager_app.security.SessionManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import android.graphics.drawable.GradientDrawable
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.core.view.WindowCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AdminUsersActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAdminUsersBinding
    private lateinit var userRepo: UserRepository
    private lateinit var adapter: UserAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setFlags(FLAG_SECURE, FLAG_SECURE)

        if (!SessionManager.isAdmin(this)) {
            Toast.makeText(this, "Không có quyền", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        binding = ActivityAdminUsersBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val db = AppDatabase.getDatabase(application)
        userRepo = UserRepository(db.userDao())

        binding.toolbar.setNavigationOnClickListener { finish() }

        setupRecyclerView()
        observeUsers()
    }

    private fun setupRecyclerView() {
        val currentAdminId = SessionManager.getCurrentUserId(this)
        adapter = UserAdapter(
            currentAdminId = currentAdminId,
            onDeleteClick = { user ->
                confirmDeleteUser(user)
            }
        )
        binding.recyclerViewUsers.layoutManager = LinearLayoutManager(this)
        binding.recyclerViewUsers.adapter = adapter
    }

    private fun observeUsers() {
        lifecycleScope.launch {
            userRepo.getAllUsers().collectLatest { users ->
                adapter.submitList(users)
            }
        }
    }

    private fun confirmDeleteUser(user: User) {
        AlertDialog.Builder(this)
            .setTitle("Xác nhận xóa")
            .setMessage("Xóa tài khoản này sẽ xóa vĩnh viễn toàn bộ mật khẩu thuộc sở hữu của họ. Tiếp tục?")
            .setPositiveButton("Xóa") { _, _ ->
                deleteUser(user)
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    private fun deleteUser(user: User) {
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    userRepo.deleteUser(user)
                }
                Toast.makeText(this@AdminUsersActivity, "Đã xóa tài khoản ${user.username}", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this@AdminUsersActivity, "Lỗi khi xóa tài khoản: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private class UserAdapter(
        private val currentAdminId: Int,
        private val onDeleteClick: (User) -> Unit
    ) : RecyclerView.Adapter<UserAdapter.UserViewHolder>() {

        private var usersList = emptyList<User>()

        fun submitList(list: List<User>) {
            usersList = list
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): UserViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_user, parent, false)
            return UserViewHolder(view)
        }

        override fun onBindViewHolder(holder: UserViewHolder, position: Int) {
            val user = usersList[position]
            holder.bind(user, currentAdminId, onDeleteClick)
        }

        override fun getItemCount(): Int = usersList.size

        class UserViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val tvAvatar: TextView = itemView.findViewById(R.id.tvAvatar)
            private val tvUsername: TextView = itemView.findViewById(R.id.tvUsername)
            private val chipRole: Chip = itemView.findViewById(R.id.chipRole)
            private val tvRegDate: TextView = itemView.findViewById(R.id.tvRegDate)
            private val btnDeleteUser: MaterialButton = itemView.findViewById(R.id.btnDeleteUser)

            companion object {
                private val AVATAR_COLORS = intArrayOf(
                    R.color.avatar_1, R.color.avatar_2, R.color.avatar_3, R.color.avatar_4,
                    R.color.avatar_5, R.color.avatar_6, R.color.avatar_7, R.color.avatar_8
                )
            }

            fun bind(user: User, currentAdminId: Int, onDeleteClick: (User) -> Unit) {
                val ctx = itemView.context
                tvUsername.text = user.username

                val firstChar = user.username.firstOrNull()?.uppercase() ?: "?"
                tvAvatar.text = firstChar
                val colorIndex = kotlin.math.abs(user.username.hashCode()) % AVATAR_COLORS.size
                val avatarColor = ContextCompat.getColor(ctx, AVATAR_COLORS[colorIndex])
                val bg = tvAvatar.background.mutate() as GradientDrawable
                bg.setColor(avatarColor)

                val isAdmin = user.role == User.ROLE_ADMIN
                chipRole.text = if (isAdmin) ctx.getString(R.string.admin_badge) else ctx.getString(R.string.user_badge)
                chipRole.setChipBackgroundColorResource(if (isAdmin) R.color.md_theme_light_primaryContainer else R.color.md_theme_light_secondaryContainer)

                val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date(user.createdAt))
                tvRegDate.text = "Ngày đăng ký: $dateStr"

                if (user.id == currentAdminId || user.role == User.ROLE_ADMIN) {
                    btnDeleteUser.visibility = View.GONE
                } else {
                    btnDeleteUser.visibility = View.VISIBLE
                    btnDeleteUser.setOnClickListener { onDeleteClick(user) }
                }
            }
        }
    }
}
