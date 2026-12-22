package com.liam.takeout.cloud

import java.io.EOFException
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URI
import java.net.URL
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

internal object Http {
    class Resp(val code: Int, val body: String, private val headers: Map<String?, List<String>>) {
        fun header(n: String) = headers.entries.firstOrNull { it.key.equals(n, true) }?.value?.firstOrNull()
    }

    /** Requête HTTP ; avec [file], le corps est lu en streaming depuis [offset] sur [length] octets. */
    fun call(method: String, url: String, headers: Map<String, String>, body: ByteArray? = null,
             file: File? = null, offset: Long = 0, length: Long = 0, progress: ((Long) -> Unit)? = null, readTimeoutMs: Int = 120_000): Resp {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 20_000
            c.readTimeout = readTimeoutMs
            c.instanceFollowRedirects = false
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (file != null) {
                c.doOutput = true
                c.setFixedLengthStreamingMode(length)
                RandomAccessFile(file, "r").use { raf ->
                    raf.seek(offset)
                    c.outputStream.use { out ->
                        val buf = ByteArray(256 shl 10)
                        var left = length
                        var sent = 0L
                        while (left > 0) {
                            val n = raf.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                            if (n < 0) throw EOFException()
                            out.write(buf, 0, n)
                            left -= n; sent += n
                            progress?.invoke(sent)
                        }
                    }
                }
            } else if (body != null) {
                c.doOutput = true
                c.setFixedLengthStreamingMode(body.size)
                c.outputStream.use { it.write(body) }
            }
            val code = c.responseCode
            val text = runCatching { (if (code >= 400) c.errorStream else c.inputStream)?.use { it.readBytes().decodeToString() } }
                .getOrNull() ?: ""
            return Resp(code, text, c.headerFields)
        } finally { c.disconnect() }
    }

    /**
     * Méthode que HttpURLConnection refuse (MKCOL) : requête minimale sans corps sur une socket, renvoie le code.
     * ponytail: pas de proxy ni de redirection, suffisant pour créer un dossier.
     */
    fun rawStatus(method: String, url: String, headers: Map<String, String>): Int {
        val u = URI(url)
        val https = u.scheme == "https"
        val port = if (u.port != -1) u.port else if (https) 443 else 80
        val sock: Socket = if (https) (SSLSocketFactory.getDefault().createSocket(u.host, port) as SSLSocket).apply {
            sslParameters = sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
            startHandshake()
        } else Socket(u.host, port)
        sock.use { s ->
            s.soTimeout = 30_000
            val host = if (u.port == -1) u.host else "${u.host}:${u.port}"
            val req = buildString {
                append("$method ${u.rawPath} HTTP/1.1\r\nHost: $host\r\nContent-Length: 0\r\nConnection: close\r\n")
                headers.forEach { (k, v) -> append("$k: $v\r\n") }
                append("\r\n")
            }
            s.getOutputStream().apply { write(req.toByteArray()); flush() }
            val line = s.getInputStream().bufferedReader().readLine() ?: throw EOFException()
            return line.split(" ").getOrNull(1)?.toIntOrNull() ?: throw CloudException(Reason.BAD_RESPONSE, detail = line)
        }
    }

    fun tag(name: String, body: String) = Regex("<$name>([^<]*)</$name>").find(body)?.groupValues?.get(1)

    fun error(code: Int, body: String) = when (code) {
        401 -> CloudException(Reason.AUTH, code)
        403 -> CloudException(Reason.DENIED, code, tag("Message", body))
        404 -> CloudException(Reason.NOT_FOUND, code)
        else -> CloudException(Reason.HTTP, code,
            listOfNotNull(tag("Code", body), tag("Message", body)).joinToString(" : ").ifEmpty { null })
    }
}
