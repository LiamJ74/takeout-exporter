package com.liam.takeout.cloud

import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class WebDavFtpTest {
    private fun env(k: String) = System.getenv(k) ?: ""
    private fun sha(f: File) = sha(f.readBytes())
    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    private fun file(mb: Int) = File.createTempFile("te-it", ".bin").apply {
        deleteOnExit()
        val r = java.util.Random(42)
        outputStream().use { o -> val b = ByteArray(1 shl 20); repeat(mb) { r.nextBytes(b); o.write(b) } }
    }

    private fun roundTrip(b: Backend, key: String, f: File, fetch: (String) -> ByteArray, exists: (String) -> Boolean) {
        var last = 0L
        b.upload(f, key, Resume()) { last = it }
        assertEquals(f.length(), last)
        assertEquals(sha(f), sha(fetch(key)))
        assertTrue(b.exists(key))
        b.delete(key)
        assertTrue(!exists(key))
        assertTrue(!b.exists(key))
    }

    private fun httpGet(url: String, headers: Map<String, String> = emptyMap()): Pair<Int, ByteArray> {
        val c = URL(url).openConnection() as HttpURLConnection
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        val code = c.responseCode
        return code to (if (code < 400) c.inputStream.readBytes() else ByteArray(0))
    }

    // --- unitaires purs ---
    @Test fun webdavUrlShape() {
        val b = WebDavBackend(Storage(kind = Kind.WEBDAV, url = " https://dav.example.com/remote.php/ ", user = "u"), "p")
        assertEquals("https://dav.example.com/remote.php/a%20b/vid%C3%A9o.bin", b.url("a b/vidéo.bin"))
        assertEquals(b.url("x/y"), b.link("x/y"))
        assertFailsWith<CloudException> { WebDavBackend(Storage(kind = Kind.WEBDAV, url = "pas une url"), "p").url("x") }
    }

    @Test fun ftpLinkShape() {
        val b = FtpBackend(Storage(kind = Kind.FTP, host = " h.example.com ", port = 2121, user = "me"), "p")
        assertEquals("ftp://me@h.example.com:2121/a%20b/c.bin", b.link("/a b/c.bin"))
    }

    // --- intégration (gated) ---
    @Test fun webdav() {
        assumeTrue(env("TE_IT") == "1")
        val s = Storage(kind = Kind.WEBDAV, url = "http://127.0.0.1:${env("DAV_PORT")}/", user = "rafale", folder = "Rafale/sous dossier")
        val b = WebDavBackend(s, "davpass")
        val auth = mapOf("Authorization" to "Basic " + Base64.getEncoder().encodeToString("rafale:davpass".toByteArray()))
        roundTrip(b, s.key("vidéo test.bin"), file(2), { httpGet(b.link(it), auth).second }, { httpGet(b.link(it), auth).first == 200 })
        val e = runCatching { WebDavBackend(s, "faux").upload(file(1), s.key("x.bin"), Resume()) {} }.exceptionOrNull()
        assertEquals(Reason.AUTH, (e as CloudException).reason)
    }

    private fun ftp(tls: Boolean) {
        assumeTrue(env("TE_IT") == "1")
        val port = env(if (tls) "FTPS_PORT" else "FTP_PORT")
        val root = File(env("FTP_ROOT"))
        val s = Storage(kind = Kind.FTP, host = "127.0.0.1", port = port.toInt(), user = "rafale", tls = tls, folder = "/up/sous dossier")
        val b = FtpBackend(s, "ftppass")
        val f = file(2)
        val key = s.key("fichier ${if (tls) "tls" else "clair"}.bin")
        roundTrip(b, key, f, { File(root, it).readBytes() }, { File(root, it).exists() })
        File(root, key).writeBytes(f.readBytes().copyOf(1 shl 20))
        var first = -1L
        b.upload(f, key, Resume(started = true)) { if (first < 0) first = it }
        assertTrue(first > (1 shl 20), "reprise depuis $first")
        assertEquals(sha(f), sha(File(root, key)))
        b.delete(key)
        b.delete(key) // 550 toléré
    }

    @Test fun ftpPlain() = ftp(false)
    @Test fun ftpTls() { assumeTrue(env("FTPS_PORT").isNotEmpty()); ftp(true) }
}
