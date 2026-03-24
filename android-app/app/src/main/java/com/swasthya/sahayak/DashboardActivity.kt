package com.swasthya.sahayak

import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebChromeClient
import androidx.appcompat.app.AppCompatActivity

/**
 * Supervisor / Doctor Dashboard — loads the backend HTML dashboard in a WebView.
 * Shows triage stats, photo review queue, and outbreak radar.
 */
class DashboardActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
        }
        setContentView(webView)

        val url = BuildConfig.BACKEND_URL
        webView.loadUrl(url)
    }
}
