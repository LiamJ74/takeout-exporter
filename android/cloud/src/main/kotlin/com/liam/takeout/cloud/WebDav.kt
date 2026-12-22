package com.liam.takeout.cloud

import java.io.File
import java.io.InputStream
import java.net.URI
import java.util.Base64

class WebDavBackend(private val s: Storage, secret: String) : Backend {
    private val auth = mapOf("Authorization" to "Basic " + Base64.getEncoder().encodeToString("${s.user}:$secret".toByteArray()))

    fun url(key: String): String {
        val base = s.url.trim().trimEnd('/')
        if (runCatching { URI(base).host }.getOrNull().isNullOrEmpty()) throw CloudException(Reason.BAD_CONFIG)
        return base + "/" + SigV4.encodePath(key)
    }

    override fun upload(file: File, key: String, resume: Resume, progress: (Long) -> Unit) {
        // dossiers manquants un par un (405 = existe déjà ; le PUT dira s'il y a vraiment un souci)
        val dirs = key.split("/").dropLast(1).filter { it.isNotEmpty() }
        for (i in dirs.indices) runCatching { Http.rawStatus("MKCOL", url(dirs.take(i + 1).joinToString("/") + "/"), auth) }
        val r = Http.call("PUT", url(key), auth, file = file, length = file.length(), progress = progress)
        if (r.code !in 200..299) throw Http.error(r.code, r.body)
    }

    override fun delete(key: String) {
        val r = Http.call("DELETE", url(key), auth)
        if (r.code !in 200..299 && r.code != 404) throw Http.error(r.code, r.body)
    }

    /** Lien direct (il faut les identifiants WebDAV pour l'ouvrir). */
    override fun link(key: String) = url(key)

    override fun exists(key: String): Boolean {
        val r = Http.call("HEAD", url(key), auth)
        return when (r.code) {
            in 200..299 -> true
            404 -> false
            else -> throw Http.error(r.code, r.body)
        }
    }
}

/** Pompe InputStream → OutputStream ; [progress] reçoit le total (départ = [start]). Partagé par FTP. */
internal fun copy(inp: InputStream, out: java.io.OutputStream, start: Long, progress: (Long) -> Unit) {
    val buf = ByteArray(256 shl 10)
    var total = start
    while (true) {
        val n = inp.read(buf)
        if (n < 0) break
        out.write(buf, 0, n)
        total += n
        progress(total)
    }
    out.flush()
}
