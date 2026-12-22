package com.liam.takeout.cloud

import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class KDriveTest {
    class Req(val method: String, val path: String, val query: String, val body: ByteArray, val auth: String?)

    private val log = mutableListOf<Req>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private var handler: (Req) -> Pair<Int, String> = { 200 to "{}" }

    init {
        server.createContext("/") { ex ->
            val r = Req(ex.requestMethod, ex.requestURI.rawPath, ex.requestURI.rawQuery ?: "",
                ex.requestBody.readBytes(), ex.requestHeaders.getFirst("Authorization"))
            synchronized(log) { log += r }
            val (code, body) = handler(r)
            if (code < 0) { ex.close(); return@createContext }   // coupe la connexion sans réponse
            val b = body.toByteArray()
            ex.sendResponseHeaders(code, b.size.toLong())
            ex.responseBody.use { it.write(b) }
        }
        server.start()
    }

    @AfterTest fun stop() = server.stop(0)

    private fun backend(chunk: Long = 1000, retry: List<Long> = emptyList()) = KDriveBackend("42", " tok ",
        KDriveOptions(api = "http://127.0.0.1:${server.address.port}", chunkSize = chunk, retryDelaysMs = retry))

    private fun file(n: Int) = File.createTempFile("kdrive", ".bin").apply {
        deleteOnExit(); writeBytes(ByteArray(n) { (it % 251).toByte() })
    }

    @Test fun smallUpload() {
        handler = { 200 to """{"result":"success","data":{"id":77}}""" }
        val f = file(500)
        var last = 0L
        val id = backend().uploadId(f, "a b/c.jpg") { last = it }
        assertEquals("77", id)
        assertEquals(500, last)
        assertEquals(1, log.size)
        val r = log[0]
        assertEquals("POST", r.method)
        assertEquals("/3/drive/42/upload", r.path)
        assertEquals("Bearer tok", r.auth)
        assertTrue("directory_id=1" in r.query && "directory_path=a%20b" in r.query && "file_name=c.jpg" in r.query && "total_size=500" in r.query, r.query)
        assertTrue("conflict=version" in r.query)
        assertTrue(f.readBytes().contentEquals(r.body))
    }

    @Test fun sessionUpload() {
        handler = { r ->
            when {
                r.path.endsWith("/start") -> 200 to """{"result":"success","data":{"token":"T1"}}"""
                r.path.endsWith("/finish") -> 200 to """{"result":"success","data":{"file":{"id":9}}}"""
                else -> 200 to """{"result":"success","data":true}"""
            }
        }
        val f = file(250)
        assertEquals("9", backend(100).uploadId(f, "d/x.bin") {})
        assertEquals(listOf("/3/drive/42/upload/session/start", "/3/drive/42/upload/session/T1/chunk",
            "/3/drive/42/upload/session/T1/chunk", "/3/drive/42/upload/session/T1/chunk",
            "/3/drive/42/upload/session/T1/finish"), log.map { it.path })
        assertTrue("\"conflict\":\"version\"" in String(log[0].body) && "\"total_chunks\":3" in String(log[0].body))
        assertEquals(listOf("chunk_number=1&chunk_size=100", "chunk_number=2&chunk_size=100", "chunk_number=3&chunk_size=50"),
            log.subList(1, 4).map { it.query })
        assertTrue(f.readBytes().contentEquals(log.subList(1, 4).map { it.body }.reduce { a, b -> a + b }))
    }

    @Test fun existsTrueAndFalse() {
        handler = { r -> if (r.query.contains("name=present")) 200 to """{"result":"success","data":{"id":5}}"""
            else 404 to """{"result":"error","error":{"code":"not_found_error"}}""" }
        val b = backend()
        assertTrue(b.exists("present"))
        assertEquals(false, b.exists("absent"))
        assertEquals("/3/drive/42/files/1/name", log[0].path)
        assertEquals(false, b.exists("nodir/x"))   // dossier manquant
    }

    @Test fun unauthorizedIsAuthError() {
        handler = { 401 to """{"result":"error","error":{"code":"unauthorized"}}""" }
        val e = assertFailsWith<CloudException> { backend().uploadId(file(10), "x") {} }
        assertEquals(Reason.AUTH, e.reason)
    }

    private fun sessionHandler(failFirstChunk: Boolean): (Req) -> Pair<Int, String> {
        var failed = false
        return { r ->
            when {
                r.path.endsWith("/start") -> 200 to """{"result":"success","data":{"token":"T${log.count { it.path.endsWith("/start") }}"}}"""
                r.path.endsWith("/finish") -> 200 to """{"result":"success","data":{"file":{"id":9}}}"""
                failFirstChunk && !failed -> { failed = true; 404 to """{"error":{"code":"session_not_found"}}""" }
                !failFirstChunk -> 404 to """{"error":{"code":"session_not_found"}}"""
                else -> 200 to """{"result":"success","data":true}"""
            }
        }
    }

    @Test fun expiredSessionRestartsOnce() {
        handler = sessionHandler(failFirstChunk = true)
        assertEquals("9", backend(100).uploadId(file(150), "x.bin") {})
        assertEquals(2, log.count { it.path.endsWith("/start") })
    }

    @Test fun persistentExpiredSessionFailsAfterTwoStarts() {
        handler = sessionHandler(failFirstChunk = false)
        assertFailsWith<CloudException> { backend(100).uploadId(file(150), "x.bin") {} }
        assertEquals(2, log.count { it.path.endsWith("/start") })
    }

    @Test fun networkErrorIsRetried() {
        var n = 0
        handler = { if (n++ == 0) -1 to "" else 200 to """{"result":"success","data":{"id":3}}""" }
        assertEquals("3", backend(retry = listOf(1)).uploadId(file(50), "y") {})
        assertEquals(2, log.size)
    }
}
