package com.example.password_manager_app.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.core.content.ContextCompat
import com.example.password_manager_app.R
import com.example.password_manager_app.data.local.AppDatabase
import com.example.password_manager_app.data.local.entity.PasswordEntry
import com.example.password_manager_app.data.repository.PasswordRepository
import com.example.password_manager_app.databinding.FragmentReportTabBinding
import com.example.password_manager_app.PasswordManagerApp
import com.example.password_manager_app.security.CryptoManager
import com.example.password_manager_app.ui.adapter.ReportEntryAdapter
import com.example.password_manager_app.ui.adapter.ReportItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

class ReportTabFragment : Fragment() {

    private var _binding: FragmentReportTabBinding? = null
    private val binding get() = _binding!!

    companion object {
        private const val ARG_TAB = "tab"
        const val TAB_WEAK = 0
        const val TAB_DUPLICATE = 1
        const val TAB_OLD = 2
        const val TAB_SYSTEM_OVERVIEW = 3

        fun newInstance(tab: Int): ReportTabFragment {
            return ReportTabFragment().apply {
                arguments = Bundle().apply { putInt(ARG_TAB, tab) }
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentReportTabBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.recyclerReport.layoutManager = LinearLayoutManager(requireContext())
        loadData()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun loadData() {
        val tab = arguments?.getInt(ARG_TAB) ?: TAB_WEAK
        binding.progressBar.visibility = View.VISIBLE
        binding.tvEmpty.visibility = View.GONE

        lifecycleScope.launch {
            val items = withContext(Dispatchers.IO) {
                val db = AppDatabase.getDatabase(requireContext().applicationContext)
                val repo = PasswordRepository(db.passwordDao())
                val entries = repo.getSystemAllPasswordsList()
                val crypto = PasswordManagerApp.cryptoManager

                when (tab) {
                    TAB_WEAK -> buildWeakReport(entries, crypto)
                    TAB_DUPLICATE -> buildDuplicateReport(entries, crypto)
                    TAB_OLD -> buildOldReport(entries)
                    TAB_SYSTEM_OVERVIEW -> buildSystemOverviewReport(db)
                    else -> emptyList()
                }
            }

            binding.progressBar.visibility = View.GONE
            if (items.isEmpty()) {
                binding.tvEmpty.visibility = View.VISIBLE
            } else {
                binding.recyclerReport.adapter = ReportEntryAdapter(items)
            }
        }
    }

    private fun buildWeakReport(entries: List<PasswordEntry>, crypto: CryptoManager): List<ReportItem> {
        val items = mutableListOf<ReportItem>()
        val errorColor = ContextCompat.getColor(requireContext(), R.color.strength_weak)
        for (entry in entries) {
            if (entry.isWeak) {
                items.add(ReportItem(entry.title, entry.username, "Độ mạnh: Yếu", errorColor))
            }
        }
        return items
    }

    private fun buildDuplicateReport(entries: List<PasswordEntry>, crypto: CryptoManager): List<ReportItem> {
        val items = mutableListOf<ReportItem>()
        val warnColor = ContextCompat.getColor(requireContext(), R.color.strength_medium)
        for (entry in entries) {
            if (entry.isDuplicate) {
                items.add(ReportItem(entry.title, entry.username, "Mật khẩu trùng lặp", warnColor))
            }
        }
        return items
    }

    private fun buildOldReport(entries: List<PasswordEntry>): List<ReportItem> {
        val ninetyDaysMs = TimeUnit.DAYS.toMillis(90)
        val cutoff = System.currentTimeMillis() - ninetyDaysMs
        val items = mutableListOf<ReportItem>()
        val oldColor = ContextCompat.getColor(requireContext(), R.color.strength_weak)

        for (entry in entries) {
            if (entry.updatedAt < cutoff) {
                val daysSince = TimeUnit.MILLISECONDS.toDays(
                    System.currentTimeMillis() - entry.updatedAt
                )
                val dateStr = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.US)
                    .format(java.util.Date(entry.updatedAt))
                items.add(ReportItem(
                    entry.title,
                    entry.username,
                    "Đổi lần cuối: $dateStr ($daysSince ngày trước)",
                    oldColor
                ))
            }
        }
        return items
    }

    private suspend fun buildSystemOverviewReport(db: AppDatabase): List<ReportItem> {
        val items = mutableListOf<ReportItem>()
        val users = db.userDao().getAllUsersList()
        val warnColor = ContextCompat.getColor(requireContext(), R.color.strength_medium)
        val errorColor = ContextCompat.getColor(requireContext(), R.color.strength_weak)
        val safeColor = ContextCompat.getColor(requireContext(), R.color.strength_strong)

        for (user in users) {
            val weakCount = db.passwordDao().getWeakCountForUser(user.id)
            val duplicateCount = db.passwordDao().getDuplicateCountForUser(user.id)
            val color = if (weakCount > 0 || duplicateCount > 0) errorColor else safeColor
            items.add(
                ReportItem(
                    title = "Tài khoản: ${user.username}",
                    username = "$weakCount mật khẩu yếu, $duplicateCount trùng lặp",
                    detail = "Vai trò: ${user.role}",
                    detailColor = color
                )
            )
        }
        return items
    }
}
