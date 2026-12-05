package com.apexbrwser.ui

import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.apexbrwser.R
import com.apexbrwser.browser.BrowserTab
import com.apexbrwser.browser.UrlUtils
import com.apexbrwser.databinding.ItemTabBinding
import com.google.android.material.color.MaterialColors

class TabAdapter(
    private val tabs: MutableList<BrowserTab>,
    private val onSelect: (Int) -> Unit,
    private val onClose: (BrowserTab) -> Unit
) : RecyclerView.Adapter<TabAdapter.TabViewHolder>() {

    var currentIndex: Int = 0

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TabViewHolder {
        val binding = ItemTabBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return TabViewHolder(binding)
    }

    override fun getItemCount(): Int = tabs.size

    override fun onBindViewHolder(holder: TabViewHolder, position: Int) {
        holder.bind(tabs[position], position == currentIndex)
    }

    fun refresh(index: Int) {
        currentIndex = index
        notifyDataSetChanged()
    }

    inner class TabViewHolder(
        private val binding: ItemTabBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(tab: BrowserTab, isCurrent: Boolean) {
            val context = binding.root.context
            val fallback = context.getString(R.string.new_tab)
            val title = tab.title.ifBlank {
                if (UrlUtils.isHome(tab.url)) fallback
                else UrlUtils.host(tab.url).ifBlank { fallback }
            }
            binding.tabTitle.text = if (tab.incognito) {
                "${context.getString(R.string.private_label)} · $title"
            } else {
                title
            }
            binding.tabUrl.text = if (UrlUtils.isHome(tab.url)) {
                context.getString(R.string.home)
            } else {
                UrlUtils.displayUrl(tab.url)
            }

            binding.tabInitial.text = UrlUtils.initial(tab.url)
            binding.tabInitial.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(initialColor(UrlUtils.host(tab.url), tab.incognito))
            }

            val density = context.resources.displayMetrics.density
            binding.tabCard.strokeWidth = if (isCurrent) (2 * density).toInt() else 0
            binding.tabCard.strokeColor = MaterialColors.getColor(
                binding.root,
                com.google.android.material.R.attr.colorPrimary
            )

            binding.root.setOnClickListener { onSelect(bindingAdapterPosition) }
            binding.tabClose.setOnClickListener { onClose(tab) }
        }

        private fun initialColor(host: String, incognito: Boolean): Int {
            if (incognito) return 0xFF475569.toInt()
            if (host.isBlank()) return 0xFF2563EB.toInt()
            val palette = intArrayOf(
                0xFF2563EB.toInt(),
                0xFF0891B2.toInt(),
                0xFF7C3AED.toInt(),
                0xFFDB2777.toInt(),
                0xFFD97706.toInt(),
                0xFF059669.toInt(),
                0xFFDC2626.toInt(),
                0xFF4F46E5.toInt()
            )
            return palette[(host.hashCode() and Int.MAX_VALUE) % palette.size]
        }
    }
}
