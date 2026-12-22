package com.liam.takeout.app.google

import java.io.File
import java.net.HttpURLConnection
import java.net.URL

interface HttpTransport {
    fun get(url: String, headers: Map<String, String>): String
    fun post(url: String, headers: Map<String, String>, body: String): String
    fun download(url: String, headers: Map<String, String>, dest: File, range: Long?, onBytes: (Long) -> Unit)
}

/** Single place that attaches Cookie (per host, per hop) and User-Agent. HTTPS only, manual redirects. */
class UrlConnectionTransport(
    private val userAgent: () -> String,
    private val cookie: (String) -> String?,
) : HttpTransport {

    private fun <T> open(
        url: String, method: String, headers: Map<String, String>, body: String?, range: Long?,
        use: (HttpURLConnection) -> T,
    ): T {
        var cur = url
        var m = method
        var b = body
        repeat(10) {
            require(cur.startsWith("https://")) { "HTTPS only" }
            val c = URL(cur).openConnection() as HttpURLConnection
            try {
                c.instanceFollowRedirects = false
                c.connectTimeout = 30_000
                c.readTimeout = 30_000
                c.requestMethod = m
                headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
                c.setRequestProperty("User-Agent", userAgent())
                cookie(cur)?.let { c.setRequestProperty("Cookie", it) }
                if (range != null) c.setRequestProperty("Range", "bytes=$range-")
                if (b != null) {
                    c.doOutput = true
                    c.outputStream.use { it.write(b!!.toByteArray()) }
                }
                if (c.responseCode in 300..399) {
                    cur = URL(URL(cur), c.getHeaderField("Location") ?: error("redirect without Location")).toString()
                    if (c.responseCode != 307 && c.responseCode != 308) { m = "GET"; b = null }
                    return@repeat
                }
                if (c.responseCode !in 200..299) throw java.io.IOException("HTTP ${c.responseCode} for $cur")
                return use(c)
            } finally {
                c.disconnect()
            }
        }
        error("too many redirects")
    }

    private fun text(c: HttpURLConnection): String = c.inputStream.use { String(it.readBytes()) }

    override fun get(url: String, headers: Map<String, String>) =
        open(url, "GET", headers, null, null, ::text)

    override fun post(url: String, headers: Map<String, String>, body: String) =
        open(url, "POST", headers, body, null, ::text)

    override fun download(url: String, headers: Map<String, String>, dest: File, range: Long?, onBytes: (Long) -> Unit) {
        open(url, "GET", headers, null, range) { c ->
            val append = range != null && c.responseCode == 206
            var total = if (append) range!! else 0L
            java.io.FileOutputStream(dest, append).use { out ->
                c.inputStream.use { ins ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = ins.read(buf); if (n < 0) break
                        out.write(buf, 0, n); total += n; onBytes(total)
                    }
                }
            }
        }
    }
}
