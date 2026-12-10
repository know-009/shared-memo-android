package com.know.sharedmemo

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.Executors

/**
 * 우리 공유 메모장
 *
 * A single full-screen WebView that renders file:///android_asset/index.html.
 * The page keeps every note in localStorage and, when a Firebase Realtime Database
 * URL is configured in the app settings, polls and saves the shared room itself.
 * A tiny optional bridge below mirrors the same GET/PUT requests natively, used
 * only when the page's fetch() is blocked by the WebView's file:// origin policy.
 */
class MainActivity : Activity() {

    private lateinit var webView: WebView
    private val io = Executors.newFixedThreadPool(3)

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        webView = WebView(this)
        webView.setBackgroundColor(resolveWindowBackground())
        WebView.setWebContentsDebuggingEnabled(false)

        val s = webView.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.databaseEnabled = true
        s.loadsImagesAutomatically = true
        s.useWideViewPort = true
        s.loadWithOverviewMode = true
        s.setSupportZoom(false)
        s.builtInZoomControls = false
        s.mediaPlaybackRequiresUserGesture = true
        s.cacheMode = android.webkit.WebSettings.LOAD_DEFAULT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            s.isAlgorithmicDarkeningAllowed = true
        }
        @Suppress("DEPRECATION")
        run {
            // Lets the file:// page make the Firebase requests itself on older WebViews.
            s.allowFileAccess = true
            s.allowContentAccess = false
            s.allowFileAccessFromFileURLs = true
            s.allowUniversalAccessFromFileURLs = true
        }

        webView.addJavascriptInterface(SyncBridge(), "AndroidSync")

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val uri: Uri = request.url
                val scheme = uri.scheme ?: return false
                if (scheme == "file" || scheme == "about" || scheme == "data") return false
                if (scheme == "http" || scheme == "https") {
                    openExternally(uri)
                    return true
                }
                return true
            }
        }

        setContentView(webView)
        if (savedInstanceState == null) {
            webView.loadUrl("file:///android_asset/index.html")
        } else {
            webView.restoreState(savedInstanceState)
        }
    }

    private fun openExternally(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: Exception) {
            // No browser installed; keep the user in the app instead of crashing.
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
    }

    override fun onPause() {
        webView.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        // The page owns the back gesture: it closes a memo, a settings sheet or an
        // inline editor first and answers "1" when it handled the press.
        webView.evaluateJavascript("(window.appBack?window.appBack():false)?'1':'0'") { result ->
            val handled = result != null && result.trim().trim('"') == "1"
            if (!handled) {
                finish()
            }
        }
    }

    /** Native GET/PUT for the Firebase room, used only when fetch() is unavailable. */
    inner class SyncBridge {
        @JavascriptInterface
        fun request(method: String, url: String, body: String): String {
            val id = UUID.randomUUID().toString()
            val m = method.uppercase()
            if (m != "GET" && m != "PUT" && m != "PATCH") {
                deliver(id, false, "unsupported method")
                return id
            }
            io.execute { perform(id, m, url, body ?: "") }
            return id
        }
    }

    private fun perform(id: String, method: String, url: String, body: String) {
        var ok = false
        var text = ""
        var conn: HttpURLConnection? = null
        try {
            val u = URL(url)
            val protocol = u.protocol ?: ""
            if (protocol != "https" && protocol != "http") {
                throw IllegalArgumentException("unsupported scheme: $protocol")
            }
            conn = u.openConnection() as HttpURLConnection
            conn.requestMethod = method
            conn.connectTimeout = 10000
            conn.readTimeout = 10000
            conn.setRequestProperty("Accept", "application/json")
            if (body.isNotEmpty()) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            ok = code in 200..299
            if (!ok && text.isEmpty()) text = "HTTP $code"
        } catch (e: Exception) {
            text = e.message ?: e.javaClass.simpleName
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Exception) {
            }
        }
        deliver(id, ok, text)
    }

    private fun deliver(id: String, ok: Boolean, text: String) {
        val js = "window.__nativeSyncResult&&window.__nativeSyncResult(" +
            JSONObject.quote(id) + "," + ok + "," + JSONObject.quote(text) + ");"
        runOnUiThread {
            try {
                webView.evaluateJavascript(js, null)
            } catch (_: Exception) {
            }
        }
    }

    /** Matches @color/window_bg (light and night) so the WebView never flashes the wrong colour. */
    private fun resolveWindowBackground(): Int {
        val attrs = obtainStyledAttributes(intArrayOf(android.R.attr.windowBackground))
        return try {
            val color = attrs.getColor(0, Color.rgb(0xFB, 0xF7, 0xF1))
            color
        } finally {
            attrs.recycle()
        }
    }
}
