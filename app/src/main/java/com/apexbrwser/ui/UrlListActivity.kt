package com.apexbrwser.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import com.apexbrwser.R
import com.apexbrwser.data.BrowserStore
import com.apexbrwser.data.UrlEntry
import com.apexbrwser.databinding.ActivityUrlListBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class UrlListActivity : AppCompatActivity() {

    private lateinit var binding: ActivityUrlListBinding
    private lateinit var store: BrowserStore
    private lateinit var adapter: UrlAdapter
    private var mode: String = MODE_BOOKMARKS

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityUrlListBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBarInsets(binding.root)

        store = BrowserStore(this)
        mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_BOOKMARKS

        binding.toolbar.title = if (mode == MODE_HISTORY) {
            getString(R.string.history)
        } else {
            getString(R.string.bookmarks)
        }
        binding.toolbar.setNavigationOnClickListener { finish() }

        adapter = UrlAdapter(
            showTime = mode == MODE_HISTORY,
            onClick = { entry ->
                setResult(
                    RESULT_OK,
                    Intent().putExtra(EXTRA_URL, entry.url)
                )
                finish()
            },
            onDelete = { entry -> deleteEntry(entry) }
        )
        binding.urlList.layoutManager = LinearLayoutManager(this)
        binding.urlList.adapter = adapter

        binding.clearButton.isVisible = mode == MODE_HISTORY
        binding.clearButton.setOnClickListener { confirmClear() }
        load()
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        val entries = if (mode == MODE_HISTORY) store.history() else store.bookmarks()
        adapter.submit(entries)
        binding.emptyView.isVisible = entries.isEmpty()
        binding.emptyView.setText(
            if (mode == MODE_HISTORY) R.string.no_history else R.string.no_bookmarks
        )
    }

    private fun deleteEntry(entry: UrlEntry) {
        if (mode == MODE_HISTORY) {
            store.removeHistory(entry.url, entry.time)
        } else {
            store.removeBookmark(entry.url)
        }
        load()
    }

    private fun confirmClear() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.clear_history)
            .setMessage(R.string.clear_history_message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.clear) { _, _ ->
                store.clearHistory()
                load()
            }
            .show()
    }

    companion object {
        const val EXTRA_MODE = "mode"
        const val EXTRA_URL = "url"
        const val MODE_BOOKMARKS = "bookmarks"
        const val MODE_HISTORY = "history"
    }
}
