package com.example.password_manager_app.ui.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.password_manager_app.databinding.ItemReportEntryBinding

data class ReportItem(
    val title: String,
    val username: String,
    val detail: String,
    val detailColor: Int
)

class ReportEntryAdapter(
    private val items: List<ReportItem>
) : RecyclerView.Adapter<ReportEntryAdapter.ViewHolder>() {

    inner class ViewHolder(private val binding: ItemReportEntryBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(item: ReportItem) {
            binding.tvTitle.text = item.title
            binding.tvUsername.text = item.username
            binding.tvDetail.text = item.detail
            binding.tvDetail.setTextColor(item.detailColor)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemReportEntryBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(items[position])
    override fun getItemCount() = items.size
}
