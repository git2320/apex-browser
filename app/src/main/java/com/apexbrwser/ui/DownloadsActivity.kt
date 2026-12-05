package com.apexbrwser.ui

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.database.Cursor
import android.os.Bundle
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import com.apexbrwser.R
import com.apexbrwser.databinding.ActivityDownloadsBinding

class DownloadsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDownloadsBinding
    private lateinit var manager: DownloadManager
    private lateinit var adapter: DownloadAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityDownloadsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBarInsets(binding.root)

        binding.toolbar.setNavigationOnClickListener { finish() }
        manager = getSystemService(DOWNLOAD_SERVICE) as DownloadManager

        adapter = DownloadAdapter { item -> openDownload(item) }
        binding.downloadList.layoutManager = LinearLayoutManager(this)
        binding.downloadList.adapter = adapter
        loadDownloads()
    }

    override fun onResume() {
        super.onResume()
        loadDownloads()
    }

    private fun loadDownloads() {
        val items = mutableListOf<DownloadItem>()
        val cursor: Cursor? = manager.query(DownloadManager.Query())
        cursor?.use {
            val idColumn = it.getColumnIndex(DownloadManager.COLUMN_ID)
            val titleColumn = it.getColumnIndex(DownloadManager.COLUMN_TITLE)
            val statusColumn = it.getColumnIndex(DownloadManager.COLUMN_STATUS)
            val downloadedColumn =
                it.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
            val totalColumn = it.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
            while (it.moveToNext()) {
                val id = if (idColumn >= 0) it.getLong(idColumn) else continue
                val title = if (titleColumn >= 0) {
                    it.getString(titleColumn).orEmpty()
                } else {
                    getString(R.string.downloads)
                }
                val status = if (statusColumn >= 0) {
                    it.getInt(statusColumn)
                } else {
                    DownloadManager.STATUS_PENDING
                }
                val downloaded = if (downloadedColumn >= 0) {
                    it.getLong(downloadedColumn)
                } else {
                    0L
                }
                val total = if (totalColumn >= 0) {
                    it.getLong(totalColumn)
                } else {
                    -1L
                }
                val running = status == DownloadManager.STATUS_RUNNING ||
                    status == DownloadManager.STATUS_PENDING ||
                    status == DownloadManager.STATUS_PAUSED
                val progress = when {
                    total > 0 -> ((downloaded * 100) / total).toInt().coerceIn(0, 100)
                    status == DownloadManager.STATUS_SUCCESSFUL -> 100
                    else -> 0
                }
                val statusText = buildStatusText(status, progress, total)
                items.add(
                    DownloadItem(
                        id = id,
                        title = title.ifBlank { getString(R.string.downloads) },
                        status = statusText,
                        progress = progress,
                        running = running,
                        canOpen = status == DownloadManager.STATUS_SUCCESSFUL &&
                            manager.getUriForDownloadedFile(id) != null
                    )
                )
            }
        }
        items.sortByDescending { it.id }
        adapter.submit(items)
        binding.emptyView.isVisible = items.isEmpty()
    }

    private fun buildStatusText(status: Int, progress: Int, total: Long): String {
        val label = when (status) {
            DownloadManager.STATUS_SUCCESSFUL -> getString(R.string.download_complete)
            DownloadManager.STATUS_RUNNING -> getString(R.string.download_running)
            DownloadManager.STATUS_PENDING -> getString(R.string.download_pending)
            DownloadManager.STATUS_PAUSED -> getString(R.string.download_paused)
            DownloadManager.STATUS_FAILED -> getString(R.string.download_failed_status)
            else -> getString(R.string.download_unknown)
        }
        return when {
            status == DownloadManager.STATUS_SUCCESSFUL && total > 0 ->
                "$label · ${Formatter.formatShortFileSize(this, total)}"
            status == DownloadManager.STATUS_RUNNING ->
                "$label · $progress%"
            else -> label
        }
    }

    private fun openDownload(item: DownloadItem) {
        val uri = manager.getUriForDownloadedFile(item.id)
        if (uri == null) {
            Toast.makeText(this, R.string.download_failed, Toast.LENGTH_SHORT).show()
            return
        }
        val mime = contentResolver.getType(uri) ?: "*/*"
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.download_failed, Toast.LENGTH_SHORT).show()
        }
    }
}
