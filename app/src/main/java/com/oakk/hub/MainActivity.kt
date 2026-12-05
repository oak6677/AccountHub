package com.oakk.hub

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

class MainActivity : Activity() {

    private val services = listOf(
        "Gmail" to "https://mail.google.com/",
        "Claude" to "https://claude.ai/",
        "TeraBox" to "https://www.terabox.com/"
    )
    private val accountCount = 5
    private val chromeUa =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/124.0.0.0 Mobile Safari/537.36"

    private lateinit var prefs: SharedPreferences
    private lateinit var container: FrameLayout
    private lateinit var chipRow: LinearLayout
    private lateinit var navRow: LinearLayout
    private val views = HashMap<String, WebView>()
    private var acc = 0
    private var svc = 0
    private var fileCallback: ValueCallback<Array<Uri>>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("hub", MODE_PRIVATE)
        acc = prefs.getInt("acc", 0).coerceIn(0, accountCount - 1)
        svc = prefs.getInt("svc", 0).coerceIn(0, services.size - 1)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            fitsSystemWindows = true
        }
        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        chipRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        scroll.addView(chipRow)
        container = FrameLayout(this)
        navRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#F5F5F5"))
        }
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        root.addView(scroll, LinearLayout.LayoutParams(match, wrap))
        root.addView(container, LinearLayout.LayoutParams(match, 0, 1f))
        root.addView(navRow, LinearLayout.LayoutParams(match, dp(52)))
        setContentView(root)
        refresh()
    }

    private fun name(i: Int): String = prefs.getString("name$i", "Account ${i + 1}") ?: "Account ${i + 1}"

    private fun save() {
        prefs.edit().putInt("acc", acc).putInt("svc", svc).apply()
    }

    private fun refresh() {
        chipRow.removeAllViews()
        for (i in 0 until accountCount) {
            val selected = i == acc
            val chip = TextView(this).apply {
                text = name(i)
                textSize = 13f
                setPadding(dp(14), dp(8), dp(14), dp(8))
                setTextColor(if (selected) Color.WHITE else Color.parseColor("#333333"))
                background = pill(if (selected) "#1A73E8" else "#EEEEEE")
                setOnClickListener { acc = i; save(); refresh() }
                setOnLongClickListener { rename(i); true }
            }
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dp(8) }
            chipRow.addView(chip, lp)
        }

        navRow.removeAllViews()
        services.forEachIndexed { i, s ->
            val selected = i == svc
            val item = TextView(this).apply {
                text = s.first
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(if (selected) Color.parseColor("#1A73E8") else Color.parseColor("#666666"))
                setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
                setOnClickListener { svc = i; save(); refresh() }
            }
            navRow.addView(item, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }
        show()
    }

    private fun show() {
        for (v in views.values) v.visibility = View.GONE
        val key = "$acc-$svc"
        var wv = views[key]
        if (wv == null) {
            wv = makeWebView(acc)
            views[key] = wv
            container.addView(wv, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            wv.loadUrl(services[svc].second)
        }
        wv.visibility = View.VISIBLE
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun makeWebView(a: Int): WebView {
        val wv = WebView(this)
        var cookies: CookieManager = CookieManager.getInstance()
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                val profile = ProfileStore.getInstance().getOrCreateProfile("acc$a")
                WebViewCompat.setProfile(wv, "acc$a")
                cookies = profile.cookieManager
            }
        } catch (e: Exception) {
        }
        cookies.setAcceptCookie(true)
        cookies.setAcceptThirdPartyCookies(wv, true)

        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            userAgentString = chromeUa
            allowFileAccess = false
            mediaPlaybackRequiresUserGesture = false
        }
        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val u = request.url
                if (u.scheme == "http" || u.scheme == "https") return false
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, u))
                } catch (e: Exception) {
                }
                return true
            }
        }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                w: WebView,
                cb: ValueCallback<Array<Uri>>,
                params: FileChooserParams
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = cb
                return try {
                    startActivityForResult(params.createIntent(), 1)
                    true
                } catch (e: Exception) {
                    fileCallback = null
                    false
                }
            }
        }
        wv.setDownloadListener { url, _, _, _, _ ->
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            } catch (e: Exception) {
            }
        }
        return wv
    }

    private fun rename(i: Int) {
        val input = EditText(this).apply { setText(name(i)); setSelection(text.length) }
        AlertDialog.Builder(this)
            .setTitle("Rename account")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val n = input.text.toString().trim()
                prefs.edit().putString("name$i", if (n.isEmpty()) "Account ${i + 1}" else n).apply()
                refresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1) {
            fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data))
            fileCallback = null
        }
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        val wv = views["$acc-$svc"]
        if (wv != null && wv.canGoBack()) wv.goBack() else super.onBackPressed()
    }

    private fun pill(color: String) = GradientDrawable().apply {
        cornerRadius = dp(20).toFloat()
        setColor(Color.parseColor(color))
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
