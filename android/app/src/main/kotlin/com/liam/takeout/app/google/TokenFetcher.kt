package com.liam.takeout.app.google

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import android.webkit.WebViewClient
import com.liam.takeout.google.CreateTokens
import com.liam.takeout.google.takeoutHomeUrl
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Blocking (call off the main thread): loads the page in an offscreen WebView sharing the session cookies and reads its globals. */
@SuppressLint("SetJavaScriptEnabled")
fun fetchTokensBlocking(context: Context): CreateTokens {
    val latch = CountDownLatch(1)
    var out: CreateTokens? = null
    Handler(Looper.getMainLooper()).post {
        val w = WebView(context)
        w.settings.javaScriptEnabled = true // the page's own scripts populate the globals
        w.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String?) {
                if (latch.count == 0L) return
                Tokens.read(view) { out = it; latch.countDown(); view.destroy() }
            }
        }
        w.loadUrl(takeoutHomeUrl())
    }
    latch.await(30, TimeUnit.SECONDS)
    return out ?: throw java.io.IOException("HTTP 401 (no session tokens)") // maps to Expired
}
