package com.liam.takeout.cloud

import java.net.URI
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.TreeMap
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

class SigV4(val accessKey: String, private val secret: String, val region: String, val service: String = "s3") {
    companion object {
        const val UNSIGNED = "UNSIGNED-PAYLOAD"
        private const val UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"

        /** Encodage URI strict d'AWS (tout sauf A-Z a-z 0-9 - . _ ~). */
        fun encode(s: String) = buildString {
            for (b in s.toByteArray(Charsets.UTF_8)) {
                val c = b.toInt() and 0xff
                if (c < 128 && c.toChar() in UNRESERVED) append(c.toChar()) else append("%%%02X".format(c))
            }
        }
        /** Idem en gardant les « / » d'une clé. */
        fun encodePath(s: String) = s.split("/").joinToString("/") { encode(it) }
        fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
        fun sha256Hex(b: ByteArray) = hex(MessageDigest.getInstance("SHA-256").digest(b))
        private fun hmac(key: ByteArray, s: String): ByteArray =
            Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(s.toByteArray()) }
        private fun dec(s: String) = java.net.URLDecoder.decode(s.replace("+", "%2B"), "UTF-8")
        fun queryItems(u: URI): List<Pair<String, String>> =
            u.rawQuery?.split("&")?.filter { it.isNotEmpty() }?.map { dec(it.substringBefore('=')) to dec(it.substringAfter('=', "")) }
                ?: emptyList()
        /** Paramètres ré-encodés strictement, triés par clé puis valeur. */
        fun canonicalQuery(items: List<Pair<String, String>>) = items.map { encode(it.first) to encode(it.second) }
            .sortedWith(compareBy({ it.first }, { it.second })).joinToString("&") { "${it.first}=${it.second}" }
    }

    private fun stamps(date: Long): Pair<String, String> {
        val f = SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val full = f.format(Date(date))
        return full to full.take(8)
    }

    private fun hostHeader(u: URI) =
        if (u.port == -1 || (u.scheme == "https" && u.port == 443) || (u.scheme == "http" && u.port == 80)) u.host
        else "${u.host}:${u.port}"

    private fun signature(method: String, u: URI, query: List<Pair<String, String>>, headers: Map<String, String>,
                          payload: String, full: String, day: String): Pair<String, String> {
        val h = TreeMap<String, String>()
        headers.forEach { (k, v) -> h[k.lowercase()] = v.trim() }
        h["host"] = hostHeader(u)
        val signed = h.keys.joinToString(";")
        val canonical = listOf(method, u.rawPath.ifEmpty { "/" }, canonicalQuery(query),
            h.entries.joinToString("") { "${it.key}:${it.value}\n" }, signed, payload).joinToString("\n")
        val scope = "$day/$region/$service/aws4_request"
        val toSign = listOf("AWS4-HMAC-SHA256", full, scope, sha256Hex(canonical.toByteArray())).joinToString("\n")
        var k = ("AWS4$secret").toByteArray()
        for (p in listOf(day, region, service, "aws4_request")) k = hmac(k, p)
        return hex(hmac(k, toSign)) to signed
    }

    /** En-têtes à poser (les vôtres + x-amz-date + x-amz-content-sha256 + Authorization). Host est mis par HttpURLConnection. */
    fun sign(method: String, url: String, headers: Map<String, String> = emptyMap(), payload: String = UNSIGNED,
             date: Long = System.currentTimeMillis()): Map<String, String> {
        val u = URI(url)
        val (full, day) = stamps(date)
        val h = headers.toMutableMap()
        if (h.keys.none { it.equals("x-amz-content-sha256", true) }) h["x-amz-content-sha256"] = payload
        h["x-amz-date"] = full
        val (sig, signed) = signature(method, u, queryItems(u), h, payload, full, day)
        h["Authorization"] = "AWS4-HMAC-SHA256 Credential=$accessKey/$day/$region/$service/aws4_request, SignedHeaders=$signed, Signature=$sig"
        return h
    }

    /** URL pré-signée (GET, 7 jours = maximum AWS). */
    fun presign(url: String, method: String = "GET", expires: Int = 604_800, date: Long = System.currentTimeMillis()): String {
        val u = URI(url)
        val (full, day) = stamps(date)
        val q = queryItems(u) + listOf(
            "X-Amz-Algorithm" to "AWS4-HMAC-SHA256",
            "X-Amz-Credential" to "$accessKey/$day/$region/$service/aws4_request",
            "X-Amz-Date" to full, "X-Amz-Expires" to "$expires", "X-Amz-SignedHeaders" to "host",
        )
        val (sig, _) = signature(method, u, q, emptyMap(), UNSIGNED, full, day)
        return url.substringBefore('?') + "?" + canonicalQuery(q) + "&X-Amz-Signature=" + sig
    }
}
