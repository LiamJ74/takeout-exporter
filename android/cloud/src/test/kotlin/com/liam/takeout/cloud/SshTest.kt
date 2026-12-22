package com.liam.takeout.cloud

import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SshTest {
    private fun env(k: String) = System.getenv(k) ?: ""
    private fun sha(f: File) = MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) }
    private fun file(mb: Int) = File.createTempFile("te-it", ".bin").apply {
        deleteOnExit()
        val r = java.util.Random(42)
        outputStream().use { o -> val b = ByteArray(1 shl 20); repeat(mb) { r.nextBytes(b); o.write(b) } }
    }

    private fun roundTrip(b: Backend, key: String, f: File, fetch: (String) -> ByteArray, exists: (String) -> Boolean) {
        var last = 0L
        b.upload(f, key, Resume()) { last = it }
        assertEquals(f.length(), last)
        assertEquals(sha(f), MessageDigest.getInstance("SHA-256").digest(fetch(key)).joinToString("") { "%02x".format(it) })
        assertTrue(b.exists(key))
        b.delete(key)
        assertTrue(!exists(key))
        assertTrue(!b.exists(key))
    }

    // --- unitaire pur : SHA-256 de 3 octets nuls ("AAAA" en base64) ---
    @Test fun fingerprintShape() {
        assertEquals("SHA256:cJ6AyISHokEeHuTfufIqhhSS0gxHZRUMDHlKvXD4FHw", SshBackend.fingerprint("AAAA"))
    }

    // --- intégration (gated) ---
    private fun ssh(kind: Kind) {
        assumeTrue(env("TE_IT") == "1")
        val root = File(env("SSH_ROOT"))
        var hostKey: String? = null
        val s = Storage(kind = kind, host = "127.0.0.1", port = env("SSH_PORT").toInt(), user = env("USER"),
            folder = root.path + "/sous dossier")
        val pk = File(env("SSH_KEY")).readText()
        val b = SshBackend(s, pk) { hostKey = it }
        val key = s.key("fichier '${kind.name}'.bin")
        roundTrip(b, key, file(2), { File(it).readBytes() }, { File(it).exists() })
        assertTrue(hostKey != null)
        // empreinte mémorisée : passe ; empreinte différente : refusée
        SshBackend(s.copy(hostKey = hostKey), pk) { error("ne doit pas re-mémoriser") }.delete(key)
        val e = runCatching { SshBackend(s.copy(hostKey = "AAAA" + hostKey!!.drop(4).reversed()), pk) {}.delete(key) }.exceptionOrNull()
        assertEquals(Reason.HOST_KEY_CHANGED, (e as CloudException).reason)
        if (kind == Kind.SFTP) {
            val f = file(3)
            File(key).apply { parentFile.mkdirs() }.writeBytes(f.readBytes().copyOf(1 shl 20))
            var first = -1L
            b.upload(f, key, Resume(started = true)) { if (first < 0) first = it }
            assertTrue(first >= (1 shl 20), "reprise depuis $first")
            assertEquals(sha(f), sha(File(key)))
            b.delete(key)
        }
    }

    @Test fun sftpPassword() {
        assumeTrue(env("TE_IT") == "1" && env("SSH_PW_PORT").isNotEmpty())
        val root = File(env("SSH_PW_ROOT"))
        val s = Storage(kind = Kind.SFTP, host = "127.0.0.1", port = env("SSH_PW_PORT").toInt(), user = "rafale", folder = "pw/sous dossier")
        roundTrip(SshBackend(s, "sshpass") {}, s.key("mot de passe.bin"), file(2), { File(root, it).readBytes() }, { File(root, it).exists() })
        val e = runCatching { SshBackend(s, "faux") {}.delete("x") }.exceptionOrNull()
        assertEquals(Reason.AUTH, (e as CloudException).reason)
    }

    @Test fun sftp() = ssh(Kind.SFTP)
    @Test fun scp() = ssh(Kind.SCP)
}
