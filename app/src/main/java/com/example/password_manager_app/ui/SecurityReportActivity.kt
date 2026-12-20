package com.example.password_manager_app.ui

import android.os.Bundle
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.example.password_manager_app.databinding.ActivitySecurityReportBinding
import com.example.password_manager_app.security.SessionManager
import androidx.core.view.WindowCompat
import com.google.android.material.tabs.TabLayoutMediator

class SecurityReportActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySecurityReportBinding

    private val tabTitles = listOf("Mật khẩu yếu", "Trùng lặp", "Lâu chưa đổi", "Tổng quan hệ thống")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setFlags(FLAG_SECURE, FLAG_SECURE)

        if (!SessionManager.isAdmin(this)) {
            Toast.makeText(this, "Không có quyền", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        binding = ActivitySecurityReportBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbar.setNavigationOnClickListener { finish() }

        binding.viewPager.adapter = object : FragmentStateAdapter(this) {
            override fun getItemCount() = 4
            override fun createFragment(position: Int): Fragment {
                return ReportTabFragment.newInstance(position)
            }
        }

        TabLayoutMediator(binding.tabLayout, binding.viewPager) { tab, position ->
            tab.text = tabTitles[position]
        }.attach()
    }
}
