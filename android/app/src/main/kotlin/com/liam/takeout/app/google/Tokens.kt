package com.liam.takeout.app.google

import android.webkit.WebView
import com.liam.takeout.google.CreateTokens
import org.json.JSONObject

/** Reads page globals only (no DOM piloting). The WebView must be on a loaded Takeout page. */
object Tokens {
    private const val JS =
        "(function(){var g=window.WIZ_global_data||{};return {at:g.SNlM0e,fsid:g.FdrFJe,bl:g.cfb2h};})()"

    fun read(webView: WebView, done: (CreateTokens?) -> Unit) =
        webView.evaluateJavascript(JS) { raw ->
            done(runCatching {
                val o = JSONObject(raw)
                CreateTokens(o.getString("at"), o.getString("fsid"), o.getString("bl"))
            }.getOrNull())
        }
}
