package com.example.password_manager_app.ui

import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.password_manager_app.databinding.DialogPickAppBinding
import com.example.password_manager_app.databinding.ItemAppPickBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.lifecycleScope
import java.util.Locale

/**
 * Bottom sheet hiển thị danh sách app có launcher đã cài (icon + tên + package).
 * Trả về package name của app được chọn qua [onAppSelected].
 */
class AppPickerDialog : BottomSheetDialogFragment() {

    private var _binding: DialogPickAppBinding? = null
    private val binding get() = _binding!!

    var onAppSelected: ((packageName: String, appName: String) -> Unit)? = null

    private data class AppInfo(val label: String, val packageName: String, val icon: Drawable)

    private val allApps = mutableListOf<AppInfo>()
    private lateinit var adapter: AppAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = DialogPickAppBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        adapter = AppAdapter { app ->
            onAppSelected?.invoke(app.packageName, app.label)
            dismiss()
        }
        binding.recyclerApps.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerApps.adapter = adapter

        binding.etAppSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                filter(s?.toString().orEmpty())
            }
        })

        loadApps()
    }

    private fun loadApps() {
        binding.progressApps.visibility = View.VISIBLE
        binding.recyclerApps.visibility = View.GONE
        viewLifecycleOwner.lifecycleScope.launch {
            val apps = withContext(Dispatchers.IO) { queryLaunchableApps() }
            if (_binding == null) return@launch
            allApps.clear()
            allApps.addAll(apps)
            binding.progressApps.visibility = View.GONE
            binding.recyclerApps.visibility = View.VISIBLE
            filter(binding.etAppSearch.text?.toString().orEmpty())
        }
    }

    private fun queryLaunchableApps(): List<AppInfo> {
        val pm = requireContext().packageManager
        val packages = pm.getInstalledApplications(PackageManager.GET_META_DATA)
        return packages
            // Chỉ giữ app có launcher (mở được), bỏ app hệ thống nền.
            .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
            .map { appInfo ->
                AppInfo(
                    label = pm.getApplicationLabel(appInfo).toString(),
                    packageName = appInfo.packageName,
                    icon = pm.getApplicationIcon(appInfo)
                )
            }
            .sortedBy { it.label.lowercase(Locale.getDefault()) }
    }

    private fun filter(query: String) {
        val q = query.trim().lowercase(Locale.getDefault())
        val filtered = if (q.isEmpty()) {
            allApps
        } else {
            allApps.filter {
                it.label.lowercase(Locale.getDefault()).contains(q) ||
                    it.packageName.lowercase(Locale.getDefault()).contains(q)
            }
        }
        adapter.submit(filtered)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private class AppAdapter(
        private val onClick: (AppInfo) -> Unit
    ) : RecyclerView.Adapter<AppAdapter.AppViewHolder>() {

        private var items = emptyList<AppInfo>()

        fun submit(list: List<AppInfo>) {
            items = list
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
            val binding = ItemAppPickBinding.inflate(
                LayoutInflater.from(parent.context), parent, false
            )
            return AppViewHolder(binding)
        }

        override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
            holder.bind(items[position], onClick)
        }

        override fun getItemCount(): Int = items.size

        class AppViewHolder(private val binding: ItemAppPickBinding) :
            RecyclerView.ViewHolder(binding.root) {
            fun bind(app: AppInfo, onClick: (AppInfo) -> Unit) {
                binding.ivAppIcon.setImageDrawable(app.icon)
                binding.tvAppName.text = app.label
                binding.tvAppPackage.text = app.packageName
                binding.root.setOnClickListener { onClick(app) }
            }
        }
    }

    companion object {
        const val TAG = "AppPickerDialog"
    }
}
