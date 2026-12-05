package com.apexbrwser.ui

import android.text.format.DateFormat
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.apexbrwser.R
import com.apexbrwser.browser.UrlUtils
import com.apexbrwser.data.UrlEntry
import com.apexbrwser.databinding.ItemUrlBinding
import java.util.Date

class UrlAdapter(
    private val showTime: Boolean,
    private val onClick: (UrlEntry) -> Unit,
    private val onDelete: (UrlEntry) -> Unit
) : RecyclerView.Adapter<UrlAdapter.UrlViewHolder>() {

    private val items = mutableListOf<UrlEntry>()

    fun submit(entries: List<UrlEntry>) {
        items.clear()
        items.addAll(entries)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): UrlViewHolder {
        val binding = ItemUrlBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return UrlViewHolder(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: UrlViewHolder, position: Int) {
        holder.bind(items[position])
    }

    inner class UrlViewHolder(
        private val binding: ItemUrlBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(entry: UrlEntry) {
            val context = binding.root.context
            binding.urlTitle.text = entry.title.ifBlank {
                UrlUtils.host(entry.url).ifBlank { entry.url }
            }
            binding.urlAddress.text = UrlUtils.displayUrl(entry.url)
            binding.urlTime.isVisible = showTime && entry.time > 0
            if (binding.urlTime.isVisible) {
                binding.urlTime.text = DateFormat.getDateTimeInstance(
                    DateFormat.MEDIUM,
                    DateFormat.SHORT
                ).format(Date(entry.time))
            }
            binding.urlDelete.setImageResource(R.drawable.ic_close)
            binding.root.setOnClickListener { onClick(entry) }
            binding.urlDelete.setOnClickListener { onDelete(entry) }
        }
    }
}
