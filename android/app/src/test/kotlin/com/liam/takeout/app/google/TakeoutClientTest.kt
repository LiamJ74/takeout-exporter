package com.liam.takeout.app.google

import com.liam.takeout.google.CreateTokens
import com.liam.takeout.google.ExportAction
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private class FakeHttp : HttpTransport {
    val gets = mutableListOf<String>()
    val posts = mutableListOf<Triple<String, Map<String, String>, String>>()
    var manage = ""
    var archive = ""
    var postResponse = ""
    override fun get(url: String, headers: Map<String, String>): String {
        gets += url
        return if (url.contains("/manage/archive/")) archive else manage
    }
    override fun post(url: String, headers: Map<String, String>, body: String): String {
        posts += Triple(url, headers, body); return postResponse
    }
    override fun download(url: String, headers: Map<String, String>, dest: File, range: Long?, onBytes: (Long) -> Unit) {
        dest.writeBytes(byteArrayOf(1, 2, 3)); onBytes(2); onBytes(3)
    }
}

class TakeoutClientTest {
    private val job = "1a2b3c4d-5e6f-7890-abcd-ef1234567890"
    /** Minimal ds:1 manage blob (the real format) with one Photos archive. */
    private fun manage(completed: Boolean): String {
        val files = if (completed) """[["takeout-1.tgz",1],["takeout-2.tgz",2]]""" else "null"
        val entry = """[null,["ac.t.ta","$job","d","d","d",null,900,[["photos","Google Photos","i"]],$files,100,null,0,null,null,[],null,null,null,5,null,null,0]]"""
        return """<script>AF_initDataCallback({key: 'ds:1', hash: '1', data:[[$entry]], sideChannel: {}});</script>"""
    }
    private val archive = (0..2).joinToString("") {
        """<a href="https://takeout.google.com/takeout/download?j=$job&i=$it&user=123456789">Download</a>"""
    }
    private val fake = FakeHttp()
    private val client = TakeoutClient(fake) { CreateTokens("at1", "fsid1", "bl1") }

    @Test fun readyAction() {
        fake.manage = manage(completed = true)
        assertEquals(ExportAction.Ready(job, 900, 2), client.currentAction())
        assertEquals(listOf("https://takeout.google.com/manage?hl=en"), fake.gets)
    }

    @Test fun noneIsCreateNew() {
        fake.manage = "<html></html>"
        assertEquals(ExportAction.CreateNew, client.currentAction())
    }

    @Test fun preparingAction() {
        fake.manage = manage(completed = false)
        assertEquals(ExportAction.Preparing, client.currentAction())
    }

    @Test fun createAcceptedAndHeaders() {
        fake.postResponse = ")]}'\n[[\"wrb.fr\",\"U5lrKc\",null]]"
        assertTrue(client.create())
        val (url, headers, body) = fake.posts.single()
        assertTrue(url.contains("batchexecute"))
        assertEquals("1", headers["X-Same-Domain"])
        assertEquals("https://takeout.google.com", headers["Origin"])
        assertTrue(headers["Referer"]!!.startsWith("https://takeout.google.com"))
        assertTrue(body.contains("at=at1"))
    }

    @Test fun createRejected() {
        fake.postResponse = "<html>Sign in accounts.google.com</html>"
        assertFalse(client.create())
    }

    @Test fun partUrlsOrdered() {
        fake.manage = manage(completed = true); fake.archive = archive
        assertEquals(
            (0..2).map { "https://takeout.google.com/takeout/download?j=$job&user=123456789&i=$it" },
            client.partUrls(),
        )
        assertEquals(1, fake.gets.count { it.endsWith("/manage?hl=en") })
        assertEquals("https://takeout.google.com/manage/archive/$job?hl=en", fake.gets.last())
    }

    @Test fun downloadPartWritesAndReports() {
        val f = File.createTempFile("part", ".bin"); val seen = mutableListOf<Long>()
        client.downloadPart("https://takeout.google.com/x", f) { seen += it }
        assertEquals(listOf<Byte>(1, 2, 3), f.readBytes().toList())
        assertEquals(listOf(2L, 3L), seen)
        f.delete()
    }
}
