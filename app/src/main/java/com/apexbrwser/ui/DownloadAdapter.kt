package com.apexbrwser.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.apexbrwser.databinding.ItemDownloadBinding

data class DownloadItem(
    val id: Long,
    val title: String,
    val status: String,
    val progress: Int,
    val running: Boolean,
    val canOpen: Boolean
)

class DownloadAdapter(
    private val onOpen: (DownloadItem) -> Unit
) : RecyclerView.Adapter<DownloadAdapter.DownloadViewHolder>() {

    private val items = mutableListOf<DownloadItem>()

    fun submit(downloads: List<DownloadItem>) {
        items.clear()
        items.addAll(downloads)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DownloadViewHolder {
        val binding = ItemDownloadBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return DownloadViewHolder(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: DownloadViewHolder, position: Int) {
        holder.bind(items[position])
    }

    inner class DownloadViewHolder(
        private val binding: ItemDownloadBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: DownloadItem) {
            binding.downloadTitle.text = item.title
            binding.downloadStatus.text = item.status
            binding.downloadProgress.isVisible = item.running
            binding.downloadProgress.progress = item.progress.coerceIn(0, 100)
            binding.downloadOpen.isEnabled = item.canOpen
            binding.downloadOpen.alpha = if (item.canOpen) 1f else 0.45f
            binding.downloadOpen.setOnClickListener { onOpen(item) }
        }
    }
}
