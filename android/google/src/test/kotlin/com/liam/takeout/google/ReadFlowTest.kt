package com.liam.takeout.google

import kotlin.test.Test
import kotlin.test.assertEquals

class ReadFlowTest {
    private val job = "1a2b3c4d-5e6f-7890-abcd-ef1234567890"
    /** Minimal ds:1 manage blob with one Photos archive; completed=true gives it download files. */
    private fun manage(completed: Boolean): String {
        val files = if (completed) """[["takeout-1.tgz",1],["takeout-2.tgz",2]]""" else "null"
        val entry = """[null,["ac.t.ta","$job","d","d","d",null,900,[["photos","Google Photos","i"]],$files,100,null,0,null,null,[],null,null,null,5,null,null,0]]"""
        return """<script>AF_initDataCallback({key: 'ds:1', hash: '1', data:[[$entry]], sideChannel: {}});</script>"""
    }
    private val archive = (0..2).joinToString("") {
        """<a href="https://takeout.google.com/takeout/download?j=$job&i=$it&user=123456789">Download</a>"""
    }

    @Test fun readyReturnsOrderedUrls() {
        val calls = mutableListOf<String>()
        val urls = planDownload(manage(completed = true)) { calls += it; archive }
        assertEquals(listOf(job), calls)
        assertEquals((0..2).map { "https://takeout.google.com/takeout/download?j=$job&user=123456789&i=$it" }, urls)
    }

    @Test fun preparingDoesNotFetch() {
        var called = false
        assertEquals(emptyList(), planDownload(manage(completed = false)) { called = true; archive })
        assertEquals(false, called)
    }

    @Test fun readyButArchiveMissing() {
        assertEquals(emptyList(), planDownload(manage(completed = true)) { null })
    }
}
