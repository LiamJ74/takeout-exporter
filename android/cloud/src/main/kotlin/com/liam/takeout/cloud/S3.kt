package com.liam.takeout.cloud

import java.io.File
import java.net.URI

interface Backend {
    /** Envoie [file] vers [key]. [progress] reçoit le total envoyé ; une exception levée dedans interrompt l'envoi. */
    fun upload(file: File, key: String, resume: Resume, progress: (Long) -> Unit)
    fun delete(key: String)
    fun link(key: String): String
    /** Abandonne un envoi resté à moitié (parties S3 facturées). */
    fun abort(key: String, resume: Resume) {}
    /** L'objet existe-t-il ? Toute erreur autre que « absent » est levée en [CloudException]. */
    fun exists(key: String): Boolean
}

class S3Backend(
    private val s: Storage, secret: String,
    /** Au-delà : multipart. ponytail: seuil fixe (comme sur Mac), à exposer si un fournisseur limite plus bas. */
    private val threshold: Long = 100L shl 20,
    private val partMin: Long = 16L shl 20,
) : Backend {
    private val signer = SigV4(s.accessKey.trim(), secret, s.region.trim().ifEmpty { "us-east-1" })

    fun url(key: String, query: List<Pair<String, String>> = emptyList()): String {
        var e = s.endpoint.trim().trimEnd('/')
        if (!e.contains("://")) e = "https://$e"
        val u = runCatching { URI(e) }.getOrNull()
        val bucket = s.bucket.trim()
        if (u?.host.isNullOrEmpty() || bucket.isEmpty()) throw CloudException(Reason.BAD_CONFIG)
        val port = if (u!!.port == -1) "" else ":${u.port}"
        val k = SigV4.encodePath(key)
        val base = if (s.pathStyle) "${u.scheme}://${u.host}$port/${SigV4.encode(bucket)}/$k"
                   else "${u.scheme}://$bucket.${u.host}$port/$k"
        return if (query.isEmpty()) base
               else base + "?" + query.joinToString("&") { "${SigV4.encode(it.first)}=${SigV4.encode(it.second)}" }
    }

    private fun req(method: String, url: String, body: ByteArray? = null, file: File? = null, off: Long = 0,
                    len: Long = 0, progress: ((Long) -> Unit)? = null): Http.Resp {
        val payload = if (body != null) SigV4.sha256Hex(body) else SigV4.UNSIGNED
        val r = Http.call(method, url, signer.sign(method, url, payload = payload), body, file, off, len, progress)
        if (r.code !in 200..299) throw Http.error(r.code, r.body)
        return r
    }

    override fun upload(file: File, key: String, resume: Resume, progress: (Long) -> Unit) {
        val size = file.length()
        if (size <= threshold) { req("PUT", url(key), file = file, len = size, progress = progress); return }
        // multipart : parties de 16 Mio (plus si > 10 000 parties) ; les parties déjà envoyées sont gardées pour la reprise
        val partSize = maxOf(partMin, (size + 9_999) / 10_000)
        val id = resume.uploadId ?: run {
            val r = req("POST", url(key, listOf("uploads" to "")), body = ByteArray(0))
            (Http.tag("UploadId", r.body) ?: throw CloudException(Reason.BAD_RESPONSE)).also {
                resume.uploadId = it; resume.etags.clear()
            }
        }
        var offset = resume.etags.size * partSize
        progress(offset)
        try {
            while (offset < size) {
                val n = resume.etags.size + 1
                val len = minOf(partSize, size - offset)
                val base = offset
                val r = req("PUT", url(key, listOf("partNumber" to "$n", "uploadId" to id)), file = file, off = offset,
                    len = len) { progress(base + it) }
                resume.etags += r.header("ETag") ?: ""
                offset += len
            }
            val xml = "<CompleteMultipartUpload>" + resume.etags.mapIndexed { i, e ->
                "<Part><PartNumber>${i + 1}</PartNumber><ETag>$e</ETag></Part>"
            }.joinToString("") + "</CompleteMultipartUpload>"
            val r = req("POST", url(key, listOf("uploadId" to id)), body = xml.toByteArray())
            // S3 peut répondre 200 avec une erreur dans le corps
            if (Http.tag("Code", r.body) != null) throw Http.error(500, r.body)
        } catch (e: CloudException) {
            // envoi inconnu du serveur (expiré, annulé) : le prochain essai repart de zéro
            if (e.reason == Reason.NOT_FOUND) { resume.uploadId = null; resume.etags.clear() }
            throw e
        }
        resume.uploadId = null; resume.etags.clear()
    }

    override fun abort(key: String, resume: Resume) {
        val id = resume.uploadId ?: return
        runCatching { req("DELETE", url(key, listOf("uploadId" to id))) }
        resume.uploadId = null; resume.etags.clear()
    }

    override fun delete(key: String) { req("DELETE", url(key)) }
    override fun link(key: String) = signer.presign(url(key))

    override fun exists(key: String): Boolean {
        val u = url(key)
        val r = Http.call("HEAD", u, signer.sign("HEAD", u, payload = SigV4.UNSIGNED))
        return when (r.code) {
            200 -> true
            404 -> false
            else -> throw Http.error(r.code, r.body)
        }
    }
}
