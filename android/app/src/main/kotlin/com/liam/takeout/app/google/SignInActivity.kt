package com.liam.takeout.app.google

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Bitmap
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import com.liam.takeout.google.takeoutHomeUrl

/** Hosts Google's own sign-in page. No JS injected, no field reading; only the cookie jar is checked. */
class SignInActivity : ComponentActivity() {
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val web = WebView(this)
        web.settings.javaScriptEnabled = true // required by Google's sign-in page itself
        web.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) = check()
            override fun onPageFinished(view: WebView, url: String?) = check()
        }
        setContentView(web)
        web.loadUrl(takeoutHomeUrl())
    }

    private fun check() {
        val c = CookieManager.getInstance().getCookie(takeoutHomeUrl()).orEmpty()
        if (hasSessionCookie(c)) {
            setResult(Activity.RESULT_OK)
            finish()
        }
    }
}

internal fun hasSessionCookie(cookies: String): Boolean =
    cookies.split("; ").any { it.substringBefore('=') in setOf("SID", "__Secure-1PSID") }
