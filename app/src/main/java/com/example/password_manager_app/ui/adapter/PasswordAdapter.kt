package com.example.password_manager_app.ui.adapter

import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.password_manager_app.R
import com.example.password_manager_app.data.local.entity.PasswordEntry
import com.example.password_manager_app.databinding.ItemPasswordBinding
import kotlin.math.abs

class PasswordAdapter(
    private val onItemClick: (PasswordEntry) -> Unit,
    private val onItemLongClick: (PasswordEntry) -> Unit,
    private val onCopyClick: (PasswordEntry) -> Unit,
    private val onFavoriteClick: (PasswordEntry) -> Unit = {}
) : ListAdapter<PasswordEntry, PasswordAdapter.ViewHolder>(DiffCallback()) {

    companion object {
        private const val EXPIRY_DAYS = 90
        private const val MILLIS_PER_DAY = 86_400_000L

        private val AVATAR_COLORS = intArrayOf(
            R.color.avatar_1, R.color.avatar_2, R.color.avatar_3, R.color.avatar_4,
            R.color.avatar_5, R.color.avatar_6, R.color.avatar_7, R.color.avatar_8
        )

        /** Color-coded labels: maps each category name to a (background, text) pastel pair. */
        private val LABEL_COLORS = mapOf(
            "Mặc định" to (R.color.label_default_bg to R.color.label_default_text),
            "Mạng xã hội" to (R.color.label_social_bg to R.color.label_social_text),
            "Công việc" to (R.color.label_work_bg to R.color.label_work_text),
            "Mua sắm" to (R.color.label_shopping_bg to R.color.label_shopping_text),
            "Học tập" to (R.color.label_study_bg to R.color.label_study_text)
        )
        private val LABEL_FALLBACK = R.color.label_other_bg to R.color.label_other_text

        fun categoryColors(category: String): Pair<Int, Int> =
            LABEL_COLORS[category.trim()] ?: LABEL_FALLBACK
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemPasswordBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(private val binding: ItemPasswordBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(entry: PasswordEntry) {
            binding.tvTitle.text = entry.title
            binding.tvUsername.text = entry.username
            binding.tvCategory.text = entry.category

            val (labelBgRes, labelTextRes) = categoryColors(entry.category)
            binding.tvCategory.setTextColor(
                ContextCompat.getColor(binding.root.context, labelTextRes)
            )
            (binding.tvCategory.background.mutate() as GradientDrawable)
                .setColor(ContextCompat.getColor(binding.root.context, labelBgRes))

            val firstChar = entry.title.firstOrNull()?.uppercase() ?: "?"
            binding.tvAvatar.text = firstChar

            val colorIndex = abs(entry.title.hashCode()) % AVATAR_COLORS.size
            val color = ContextCompat.getColor(binding.root.context, AVATAR_COLORS[colorIndex])
            val bg = binding.tvAvatar.background.mutate() as GradientDrawable
            bg.setColor(color)

            if (entry.isWeak || entry.isDuplicate) {
                binding.warningDot.visibility = View.VISIBLE
                val dotBg = binding.warningDot.background.mutate() as GradientDrawable
                val dotColor = if (entry.isWeak) R.color.strength_weak else R.color.strength_medium
                dotBg.setColor(ContextCompat.getColor(binding.root.context, dotColor))
            } else {
                binding.warningDot.visibility = View.GONE
            }

            binding.btnFavorite.setImageResource(
                if (entry.isFavorite) R.drawable.ic_star else R.drawable.ic_star_outline
            )
            binding.btnFavorite.setOnClickListener { onFavoriteClick(entry) }

            val daysSinceUpdate = (System.currentTimeMillis() - entry.updatedAt) / MILLIS_PER_DAY
            if (daysSinceUpdate > EXPIRY_DAYS) {
                binding.ivExpiryWarning.visibility = View.VISIBLE
                binding.ivExpiryWarning.contentDescription =
                    binding.root.context.getString(R.string.expiry_warning_format, daysSinceUpdate.toInt())
            } else {
                binding.ivExpiryWarning.visibility = View.GONE
            }

            binding.root.setOnClickListener { onItemClick(entry) }
            binding.root.setOnLongClickListener {
                onItemLongClick(entry)
                true
            }
            binding.btnCopy.setOnClickListener { onCopyClick(entry) }
        }
    }

    class DiffCallback : DiffUtil.ItemCallback<PasswordEntry>() {
        override fun areItemsTheSame(oldItem: PasswordEntry, newItem: PasswordEntry) =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: PasswordEntry, newItem: PasswordEntry) =
            oldItem == newItem
    }
}
