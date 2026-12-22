package com.liam.takeout.cloud

import java.io.File
import java.io.IOException
import java.net.URLEncoder

data class KDriveOptions(
    val api: String = "https://api.infomaniak.com",
    val chunkSize: Long = 256L shl 20,                  // limite API : 1 Go/morceau
    val retryDelaysMs: List<Long> = listOf(5_000, 20_000), // entre tentatives sur erreur réseau d'un morceau
    val timeoutMs: Int = 10 * 60_000,                   // un morceau de 256 Mo peut mettre >1 min à répondre
)

/** kDrive (Infomaniak) : port de galet/kdrive.ts. Le jeton n'est jamais journalisé ni mis dans une exception. */
class KDriveBackend(driveId: String, token: String, private val opts: KDriveOptions = KDriveOptions()) : Backend {
    private val api = opts.api.trimEnd('/')
    private val d = driveId.trim().also { if (!it.matches(Regex("\\d+"))) throw CloudException(Reason.BAD_CONFIG, detail = "drive id") }
    private val auth = mapOf("Authorization" to "Bearer ${token.trim()}")
    private val dirIds = mutableMapOf("" to ROOT)   // cache chemin-dossier → id
    private val ids = mutableMapOf<String, String>() // clé → id du dernier envoi (pour link)

    // --- HTTP + {result,data,error} ---
    private class Notfound(val ex: CloudException) : Exception()

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20").replace("*", "%2A").replace("%7E", "~")

    @Suppress("UNCHECKED_CAST")
    private fun call(method: String, url: String, json: String? = null, file: File? = null, off: Long = 0, len: Long = 0): Map<String, Any?> {
        val h = auth + (if (file != null) mapOf("Content-Type" to "application/octet-stream")
                        else if (json != null) mapOf("Content-Type" to "application/json") else emptyMap())
        val body = if (file == null) (json ?: if (method == "POST") "" else null)?.toByteArray() else null
        val r = Http.call(method, url, h, body, file, off, len, readTimeoutMs = opts.timeoutMs)
        val o = runCatching { Json(r.body).value() as? Map<String, Any?> }.getOrNull() ?: emptyMap()
        if (r.code in 200..299 && o["result"] != "error") return (o["data"] as? Map<String, Any?>) ?: emptyMap()
        val err = o["error"] as? Map<String, Any?>
        val code = err?.get("code") as? String ?: ""
        val desc = listOf(code, err?.get("description") as? String ?: "").filter { it.isNotEmpty() }.joinToString(" : ").ifEmpty { null }
        if (r.code == 401) throw CloudException(Reason.AUTH, 401)
        val ex = CloudException(if (r.code == 403) Reason.DENIED else if (r.code == 404) Reason.NOT_FOUND else Reason.HTTP, r.code, desc)
        if (r.code == 404 || "not_found" in code || "session" in code) throw Notfound(ex).also { it.initCause(ex) }
        throw ex
    }

    /** Appel public : une erreur « introuvable/session » ressort en CloudException. */
    private fun <T> unwrap(f: () -> T): T = try { f() } catch (e: Notfound) { throw e.ex }

    /** Réessaie sur erreur réseau (IOException hors CloudException) ; une erreur HTTP est définitive. */
    private fun <T> withRetry(f: () -> T): T {
        var i = 0
        while (true) {
            try { return f() } catch (e: Notfound) { throw e } catch (e: CloudException) { throw e }
            catch (e: IOException) {
                if (i >= opts.retryDelaysMs.size) throw e
                Thread.sleep(opts.retryDelaysMs[i++])
            }
        }
    }

    private fun fileId(data: Map<String, Any?>): String? {
        @Suppress("UNCHECKED_CAST") val o = (data["file"] as? Map<String, Any?>) ?: data
        val id = (o["id"] as? Double)?.toLong() ?: 0
        return if (id > 0) id.toString() else null
    }

    private fun dirname(p: String) = p.substringBeforeLast('/', "")
    private fun basename(p: String) = p.substringAfterLast('/')

    private fun smallUpload(f: File, key: String, size: Long, progress: (Long) -> Unit): String? {
        val dir = dirname(key)
        val q = mutableListOf("directory_id=$ROOT")
        if (dir.isNotEmpty()) q += "directory_path=${enc(dir)}"
        q += listOf("file_name=${enc(basename(key))}", "total_size=$size", "conflict=version")
        return fileId(unwrap { withRetry { call("POST", "$api/3/drive/$d/upload?${q.joinToString("&")}", file = f, len = size) } })
            .also { progress(size) }
    }

    private fun sessionUpload(f: File, key: String, size: Long, progress: (Long) -> Unit): String? {
        val chunk = opts.chunkSize
        val dir = dirname(key)
        val total = maxOf(1L, (size + chunk - 1) / chunk)
        val start = buildString {
            append("{\"conflict\":\"version\",\"directory_id\":$ROOT,\"file_name\":${Json.str(basename(key))},\"total_size\":$size,\"total_chunks\":$total")
            if (dir.isNotEmpty()) append(",\"directory_path\":${Json.str(dir)}")
            append("}")
        }
        val s = call("POST", "$api/3/drive/$d/upload/session/start", start)
        val tok = s["token"] as? String ?: ""
        if (tok.isEmpty()) throw CloudException(Reason.BAD_RESPONSE, detail = "session")
        val host = ((s["upload_url"] as? String)?.takeIf { it.isNotEmpty() } ?: api).trimEnd('/')
        var offset = 0L
        var n = 1
        while (offset < size) {
            val count = minOf(chunk, size - offset)
            val off = offset
            withRetry { call("POST", "$host/3/drive/$d/upload/session/$tok/chunk?chunk_number=$n&chunk_size=$count", file = f, off = off, len = count) }
            offset += count; n++
            progress(offset)
        }
        return fileId(call("POST", "$api/3/drive/$d/upload/session/$tok/finish", "{}"))
    }

    /** Comme [upload] mais renvoie l'id du fichier créé. */
    fun uploadId(file: File, key: String, progress: (Long) -> Unit): String? {
        val size = file.length()
        val id = unwrap {
            if (size <= opts.chunkSize) smallUpload(file, key, size, progress)
            else try { sessionUpload(file, key, size, progress) }
            // session expirée (~4 h) : on recommence tout une seule fois
            catch (e: Notfound) { sessionUpload(file, key, size, progress) }
        }
        if (id != null) ids[key] = id
        return id
    }

    override fun upload(file: File, key: String, resume: Resume, progress: (Long) -> Unit) { uploadId(file, key, progress) }

    private fun lookup(parent: Long, name: String): Long? = try {
        ((call("GET", "$api/3/drive/$d/files/$parent/name?name=${enc(name)}")["id"] as? Double)?.toLong() ?: 0).takeIf { it > 0 }
    } catch (e: Notfound) { null }

    private fun dirId(dir: String): Long? {
        dirIds[dir]?.let { return it }
        var id = ROOT
        var prefix = ""
        for (seg in dir.split('/').filter { it.isNotEmpty() }) {
            prefix = if (prefix.isEmpty()) seg else "$prefix/$seg"
            val cached = dirIds[prefix]
            if (cached != null) { id = cached; continue }
            val next = lookup(id, seg) ?: return null
            dirIds[prefix] = next; id = next
        }
        return id
    }

    private fun idOf(key: String): Long? = dirId(dirname(key))?.let { lookup(it, basename(key)) }

    override fun exists(key: String) = unwrap { idOf(key) != null }

    override fun delete(key: String) { unwrap { idOf(key)?.let { call("DELETE", "$api/2/drive/$d/files/$it") } } }

    override fun link(key: String) = "https://ksuite.infomaniak.com/kdrive/app/drive/$d" + (ids[key]?.let { "/redirect/$it" } ?: "")

    private companion object { const val ROOT = 1L }
}

/** Mini-parseur JSON (objets, tableaux, chaînes, nombres → Double, booléens, null). */
internal class Json(private val s: String) {
    private var i = 0
    private fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
    fun value(): Any? {
        ws()
        return when (val c = s[i]) {
            '{' -> { i++; val m = linkedMapOf<String, Any?>(); ws()
                if (s[i] == '}') i++ else while (true) { ws(); val k = string(); ws(); i++; m[k] = value(); ws(); if (s[i++] == '}') break }
                m }
            '[' -> { i++; val l = mutableListOf<Any?>(); ws()
                if (s[i] == ']') i++ else while (true) { l += value(); ws(); if (s[i++] == ']') break }
                l }
            '"' -> string()
            't' -> { i += 4; true }
            'f' -> { i += 5; false }
            'n' -> { i += 4; null }
            else -> { val st = i; while (i < s.length && s[i] in "+-.eE0123456789") i++; check(i > st) { "json $c" }; s.substring(st, i).toDouble() }
        }
    }
    private fun string(): String {
        i++ // "
        val b = StringBuilder()
        while (s[i] != '"') {
            if (s[i] == '\\') {
                i++
                when (val e = s[i]) {
                    'n' -> b.append('\n'); 't' -> b.append('\t'); 'r' -> b.append('\r'); 'b' -> b.append('\b'); 'f' -> b.append('\u000c')
                    'u' -> { b.append(s.substring(i + 1, i + 5).toInt(16).toChar()); i += 4 }
                    else -> b.append(e)
                }
            } else b.append(s[i])
            i++
        }
        i++
        return b.toString()
    }
    companion object {
        fun str(v: String) = buildString {
            append('"')
            for (c in v) when {
                c == '"' -> append("\\\""); c == '\\' -> append("\\\\"); c < ' ' -> append("\\u%04x".format(c.code)); else -> append(c)
            }
            append('"')
        }
    }
}
