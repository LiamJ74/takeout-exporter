package com.liam.takeout.cloud

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.Session
import com.jcraft.jsch.SftpException
import com.jcraft.jsch.SftpProgressMonitor
import com.jcraft.jsch.UIKeyboardInteractive
import com.jcraft.jsch.UserInfo
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Base64

class SshBackend(private val s: Storage, private val secret: String, private val onHostKey: (String) -> Unit) : Backend {
    companion object {
        /** Empreinte affichable d'une clé d'hôte (format OpenSSH « SHA256:… »). */
        fun fingerprint(b64: String): String = "SHA256:" + Base64.getEncoder().withoutPadding()
            .encodeToString(MessageDigest.getInstance("SHA-256").digest(Base64.getDecoder().decode(b64)))
        private fun q(p: String) = "'" + p.replace("'", "'\\''") + "'"
    }

    /** Clé d'hôte : acceptée et mémorisée la 1re fois, refusée si elle change ensuite. */
    private inner class Repo : HostKeyRepository {
        var seen: String? = null
        var changed = false
        override fun check(host: String?, key: ByteArray?): Int {
            val k = Base64.getEncoder().encodeToString(key)
            return when (s.hostKey) {
                null -> { seen = k; HostKeyRepository.OK }
                k -> HostKeyRepository.OK
                else -> { changed = true; HostKeyRepository.CHANGED }
            }
        }
        override fun add(hostkey: HostKey?, ui: UserInfo?) {}
        override fun remove(host: String?, type: String?) {}
        override fun remove(host: String?, type: String?, key: ByteArray?) {}
        override fun getKnownHostsRepositoryID() = "takeout"
        override fun getHostKey(): Array<HostKey> = emptyArray()
        override fun getHostKey(host: String?, type: String?): Array<HostKey> = emptyArray()
    }

    /** Mot de passe aussi pour « keyboard-interactive » (macOS, PAM). */
    private inner class Ui : UserInfo, UIKeyboardInteractive {
        override fun getPassphrase(): String? = null
        override fun getPassword() = secret
        override fun promptPassword(message: String?) = true
        override fun promptPassphrase(message: String?) = false
        override fun promptYesNo(message: String?) = false
        override fun showMessage(message: String?) {}
        override fun promptKeyboardInteractive(destination: String?, name: String?, instruction: String?,
                                               prompt: Array<out String>?, echo: BooleanArray?) =
            Array(prompt?.size ?: 0) { secret }
    }

    private fun <T> session(block: (Session) -> T): T {
        val j = JSch()
        val key = secret.trim().startsWith("-----BEGIN")
        // ponytail: clé privée sans phrase de passe seulement
        if (key) j.addIdentity("takeout", secret.trim().toByteArray(), null, null)
        val repo = Repo()
        j.hostKeyRepository = repo
        val ss = j.getSession(s.user.trim(), s.host.trim(), if (s.port > 0) s.port else 22)
        if (!key) { ss.setPassword(secret); ss.userInfo = Ui() }
        ss.setConfig("StrictHostKeyChecking", "yes")
        ss.setConfig("PreferredAuthentications", if (key) "publickey" else "password,keyboard-interactive")
        ss.timeout = 60_000
        try {
            ss.connect(20_000)
        } catch (e: JSchException) {
            if (repo.changed) throw CloudException(Reason.HOST_KEY_CHANGED)
            if (e.message?.contains("Auth fail", true) == true || e.message?.contains("Auth cancel", true) == true)
                throw CloudException(Reason.AUTH)
            throw (e.cause as? IOException) ?: IOException(e.message, e)
        }
        repo.seen?.let(onHostKey)
        try { return block(ss) } finally { ss.disconnect() }
    }

    private fun exec(ss: Session, cmd: String): Int {
        val ch = ss.openChannel("exec") as ChannelExec
        ch.setCommand(cmd)
        val out = ch.inputStream
        ch.connect(20_000)
        out.readBytes()
        while (!ch.isClosed) Thread.sleep(20)
        ch.disconnect()
        return ch.exitStatus
    }

    override fun upload(file: File, key: String, resume: Resume, progress: (Long) -> Unit): Unit = session { ss ->
        val dir = key.substringBeforeLast('/', "")
        if (s.kind == Kind.SFTP) {
            val ch = ss.openChannel("sftp") as ChannelSftp
            ch.connect(20_000)
            try {
                if (dir.isNotEmpty()) {
                    val parts = dir.split("/")
                    for (i in parts.indices) parts.take(i + 1).joinToString("/").takeIf { it.isNotEmpty() }
                        ?.let { p -> runCatching { ch.mkdir(p) } }
                }
                var err: Exception? = null
                val mon = object : SftpProgressMonitor {
                    var total = 0L
                    override fun init(op: Int, src: String?, dest: String?, max: Long) {}
                    override fun count(n: Long) = try { total += n; progress(total); true } catch (e: Exception) { err = e; false }
                    override fun end() {}
                }
                val mode = if (resume.started) ChannelSftp.RESUME else ChannelSftp.OVERWRITE
                resume.started = true
                try { ch.put(file.path, key, mon, mode) } catch (e: SftpException) {
                    err?.let { throw it }
                    if (e.id == ChannelSftp.SSH_FX_PERMISSION_DENIED) throw CloudException(Reason.DENIED, detail = e.message)
                    throw CloudException(Reason.HTTP, e.id, e.message)
                }
                err?.let { throw it }
            } finally { ch.disconnect() }
        } else {
            // best-effort : certains serveurs n'acceptent que scp (pas de shell) ; scp dira si le dossier manque
            if (dir.isNotEmpty()) runCatching { exec(ss, "mkdir -p ${q(dir)}") }
            val ch = ss.openChannel("exec") as ChannelExec
            ch.setCommand("scp -t ${q(key)}")
            val out = ch.outputStream
            val inp = ch.inputStream
            ch.connect(20_000)
            try {
                fun ack() {
                    when (val b = inp.read()) {
                        0 -> {}
                        -1 -> throw EOFException()
                        else -> {
                            val msg = generateSequence { inp.read().takeIf { it != -1 && it != '\n'.code } }
                                .map { it.toChar() }.joinToString("")
                            throw CloudException(if (msg.contains("denied", true)) Reason.DENIED else Reason.HTTP, b, msg.trim())
                        }
                    }
                }
                ack()
                out.write("C0644 ${file.length()} ${file.name.replace("\n", " ")}\n".toByteArray()); out.flush()
                ack()
                FileInputStream(file).use { copy(it, out, 0, progress) }
                out.write(0); out.flush()
                ack()
                out.close()
            } finally { ch.disconnect() }
        }
    }

    override fun delete(key: String): Unit = session { ss ->
        if (s.kind == Kind.SFTP) {
            val ch = ss.openChannel("sftp") as ChannelSftp
            ch.connect(20_000)
            try { ch.rm(key) } catch (e: SftpException) {
                if (e.id != ChannelSftp.SSH_FX_NO_SUCH_FILE) throw CloudException(Reason.HTTP, e.id, e.message)
            } finally { ch.disconnect() }
        } else {
            val code = exec(ss, "rm -f ${q(key)}")
            if (code != 0) throw CloudException(Reason.HTTP, code, "rm")
        }
    }

    /** SFTP : `stat` ; SCP (pas forcément de sous-système SFTP) : `test -e` (0 = existe, 1 = absent). */
    override fun exists(key: String): Boolean = session { ss ->
        if (s.kind == Kind.SFTP) {
            val ch = ss.openChannel("sftp") as ChannelSftp
            ch.connect(20_000)
            try { ch.stat(key); true } catch (e: SftpException) {
                if (e.id == ChannelSftp.SSH_FX_NO_SUCH_FILE) false else throw CloudException(Reason.HTTP, e.id, e.message)
            } finally { ch.disconnect() }
        } else when (val code = exec(ss, "test -e ${q(key)}")) {
            0 -> true
            1 -> false
            else -> throw CloudException(Reason.HTTP, code, "test")
        }
    }

    override fun link(key: String): String {
        val p = if (s.port > 0 && s.port != 22) ":${s.port}" else ""
        val path = if (key.startsWith("/")) SigV4.encodePath(key) else "/~/" + SigV4.encodePath(key)
        return "${if (s.kind == Kind.SCP) "scp" else "sftp"}://${SigV4.encode(s.user.trim())}@${s.host.trim()}$p$path"
    }
}
