package com.apexbrwser.ui

import android.content.Intent
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.apexbrwser.R
import com.apexbrwser.databinding.ActivityReaderBinding

class ReaderActivity : AppCompatActivity() {

    private lateinit var binding: ActivityReaderBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityReaderBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBarInsets(binding.root)

        binding.toolbar.setNavigationOnClickListener { finish() }
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank {
            getString(R.string.reader_mode)
        }
        binding.toolbar.title = title

        val content = intent.getStringExtra(EXTRA_HTML).orEmpty()
        val sourceUrl = intent.getStringExtra(EXTRA_URL).orEmpty()

        binding.readerWeb.settings.apply {
            javaScriptEnabled = false
            loadsImagesAutomatically = true
            allowFileAccess = false
            allowContentAccess = false
            builtInZoomControls = true
            displayZoomControls = false
        }
        binding.readerWeb.setBackgroundColor(
            ContextCompat.getColor(this, R.color.surface)
        )
        binding.readerWeb.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                startActivity(Intent(Intent.ACTION_VIEW, request.url))
                return true
            }
        }
        binding.readerWeb.loadDataWithBaseURL(
            sourceUrl,
            wrapContent(title, content),
            "text/html",
            "utf-8",
            null
        )
    }

    private fun wrapContent(title: String, content: String): String {
        val safeTitle = title
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
        return """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width, initial-scale=1">
              <style>
                :root {
                  color-scheme: light dark;
                  --bg: #f8fafc;
                  --fg: #0f172a;
                  --muted: #475569;
                  --rule: #cbd5e1;
                  --accent: #2563eb;
                }
                @media (prefers-color-scheme: dark) {
                  :root {
                    --bg: #0f172a;
                    --fg: #e2e8f0;
                    --muted: #94a3b8;
                    --rule: #334155;
                    --accent: #93c5fd;
                  }
                }
                * { box-sizing: border-box; }
                body {
                  margin: 0;
                  background: var(--bg);
                  color: var(--fg);
                  font-family: Georgia, 'Noto Serif', serif;
                  font-size: 19px;
                  line-height: 1.75;
                }
                article {
                  max-width: 720px;
                  margin: 0 auto;
                  padding: 28px 22px 72px;
                }
                h1, h2, h3 {
                  line-height: 1.25;
                  letter-spacing: -0.02em;
                }
                h1 { font-size: 2rem; margin: 0 0 0.6em; }
                h2 { font-size: 1.5rem; margin-top: 1.6em; }
                h3 { font-size: 1.2rem; margin-top: 1.4em; }
                p { margin: 0 0 1.1em; }
                a { color: var(--accent); }
                img, video, svg {
                  max-width: 100%;
                  height: auto;
                  border-radius: 10px;
                }
                figure { margin: 1.5em 0; }
                figcaption { color: var(--muted); font-size: 0.85rem; }
                blockquote {
                  margin: 1.5em 0;
                  padding: 0.2em 0 0.2em 1.1em;
                  border-left: 3px solid var(--accent);
                  color: var(--muted);
                }
                pre, code {
                  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
                  font-size: 0.85em;
                }
                pre {
                  overflow-x: auto;
                  padding: 14px;
                  border: 1px solid var(--rule);
                  border-radius: 10px;
                }
                hr { border: 0; border-top: 1px solid var(--rule); margin: 2em 0; }
                .reader-title { color: var(--muted); font-family: sans-serif; font-size: 0.8rem; letter-spacing: 0.08em; text-transform: uppercase; }
              </style>
            </head>
            <body>
              <article>
                <div class="reader-title">$safeTitle</div>
                $content
              </article>
            </body>
            </html>
        """.trimIndent()
    }

    companion object {
        const val EXTRA_TITLE = "title"
        const val EXTRA_HTML = "html"
        const val EXTRA_URL = "url"
    }
}
