package com.liam.takeout.cloud

import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPReply
import org.apache.commons.net.ftp.FTPSClient
import java.io.File
import java.io.FileInputStream

class FtpBackend(private val s: Storage, private val secret: String) : Backend {
    private fun <T> session(block: (FTPClient) -> T): T {
        // FTPS explicite ; certificats vérifiés par le magasin du système (pas le contrôle laxiste par défaut de commons-net)
        val c = if (s.tls) FTPSClient(false).apply { trustManager = null; isEndpointCheckingEnabled = true } else FTPClient()
        c.connectTimeout = 20_000
        c.defaultTimeout = 30_000
        c.controlEncoding = "UTF-8"
        try {
            c.connect(s.host.trim(), if (s.port > 0) s.port else 21)
            if (!FTPReply.isPositiveCompletion(c.replyCode)) throw CloudException(Reason.HTTP, c.replyCode, c.replyString?.trim())
            if (!c.login(s.user.ifBlank { "anonymous" }, secret)) throw CloudException(Reason.AUTH, c.replyCode)
            if (c is FTPSClient) { c.execPBSZ(0); c.execPROT("P") }
            c.enterLocalPassiveMode()
            c.setFileType(FTP.BINARY_FILE_TYPE)
            c.soTimeout = 60_000
            return block(c)
        } finally {
            runCatching { if (c.isConnected) c.logout() }
            runCatching { c.disconnect() }
        }
    }

    override fun upload(file: File, key: String, resume: Resume, progress: (Long) -> Unit): Unit = session { c ->
        val dir = key.substringBeforeLast('/', "")
        if (dir.isNotEmpty()) {
            val parts = dir.split("/")
            for (i in parts.indices) parts.take(i + 1).joinToString("/").takeIf { it.isNotEmpty() }?.let { c.makeDirectory(it) }
        }
        // reprise : seulement si un essai précédent a déjà écrit ce fichier (sinon on écrase)
        val size = file.length()
        val off = if (resume.started) runCatching { c.getSize(key)?.trim()?.toLong() }.getOrNull()?.takeIf { it in 1..size } ?: 0L else 0L
        if (off == size && size > 0) { progress(size); return@session }
        if (off > 0) c.restartOffset = off
        val out = c.storeFileStream(key) ?: throw CloudException(Reason.HTTP, c.replyCode, c.replyString?.trim())
        resume.started = true
        FileInputStream(file).use { inp ->
            inp.channel.position(off)
            out.use { copy(inp, it, off, progress) }
        }
        if (!c.completePendingCommand()) throw CloudException(Reason.HTTP, c.replyCode, c.replyString?.trim())
    }

    override fun delete(key: String): Unit = session { c ->
        if (!c.deleteFile(key) && c.replyCode != 550) throw CloudException(Reason.HTTP, c.replyCode, c.replyString?.trim())
    }

    override fun link(key: String): String {
        val p = if (s.port > 0 && s.port != 21) ":${s.port}" else ""
        return "ftp://${SigV4.encode(s.user)}@${s.host.trim()}$p/${SigV4.encodePath(key.trimStart('/'))}"
    }

    // MLST, sinon SIZE (serveurs sans MLST) ; 550 = absent, tout autre refus est une erreur.
    override fun exists(key: String): Boolean = session { c ->
        if (c.mlistFile(key) != null) return@session true
        if (c.replyCode == 550) return@session false
        if (c.getSize(key) != null) return@session true
        if (c.replyCode == 550) false else throw CloudException(Reason.HTTP, c.replyCode, c.replyString?.trim())
    }
}
