package com.liam.takeout.cloud

import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class S3Test {
    private fun env(k: String) = System.getenv(k) ?: ""
    private fun sha(f: File) = sha(f.readBytes())
    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    private fun file(mb: Int) = File.createTempFile("te-it", ".bin").apply {
        deleteOnExit()
        val r = java.util.Random(42)
        outputStream().use { o -> val b = ByteArray(1 shl 20); repeat(mb) { r.nextBytes(b); o.write(b) } }
    }

    private fun httpGet(url: String): Pair<Int, ByteArray> {
        val c = URL(url).openConnection() as HttpURLConnection
        val code = c.responseCode
        return code to (if (code < 400) c.inputStream.readBytes() else ByteArray(0))
    }

    private val minio get() = Storage(kind = Kind.S3, endpoint = "http://127.0.0.1:${env("MINIO_PORT")}", region = "us-east-1",
        bucket = "rafale", accessKey = "rafaleadmin", folder = "tests/é t", pathStyle = true)

    @Test fun s3MinIO() {
        assumeTrue(env("TE_IT") == "1")
        val b = S3Backend(minio, "rafalesecret")
        val f = file(3)
        val key = minio.key("simple fichier+.bin")
        var last = 0L
        b.upload(f, key, Resume()) { last = it }
        assertEquals(f.length(), last)
        assertTrue(b.exists(key))
        assertEquals(sha(f), sha(httpGet(b.link(key)).second))
        b.delete(key)
        assertTrue(!b.exists(key))
    }

    @Test fun s3MultipartWithResume() {
        assumeTrue(env("TE_IT") == "1")
        val b = S3Backend(minio, "rafalesecret", threshold = 8L shl 20, partMin = 5L shl 20)
        val f = file(23)
        val key = minio.key("multipart.bin")
        val resume = Resume()
        val r = runCatching { b.upload(f, key, resume) { if (it > 12L shl 20) throw java.io.IOException("coupure") } }
        assertTrue(r.isFailure)
        assertEquals(2, resume.etags.size)
        assertTrue(resume.uploadId != null)
        var first = -1L
        b.upload(f, key, resume) { if (first < 0) first = it }
        assertEquals(10L shl 20, first)
        assertEquals(sha(f), sha(httpGet(b.link(key)).second))
        b.delete(key)
        val r2 = Resume()
        runCatching { b.upload(f, key, r2) { if (it > 6L shl 20) throw java.io.IOException("stop") } }
        b.abort(key, r2)
        assertTrue(r2.uploadId == null)
    }

    @Test fun s3VirtualHostLinkShape() {
        val s = minio.copy(endpoint = "https://s3.eu-west-3.amazonaws.com", pathStyle = false, region = "eu-west-3")
        assertEquals("https://rafale.s3.eu-west-3.amazonaws.com/a%20b.txt", S3Backend(s, "x").url("a b.txt"))
    }
}
