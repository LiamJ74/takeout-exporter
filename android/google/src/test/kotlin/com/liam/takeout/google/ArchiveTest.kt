package com.liam.takeout.google

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ArchiveTest {
    private val job = "1a2b3c4d-5e6f-7890-abcd-ef1234567890"
    private fun link(i: Int) =
        """<a href="https://takeout.google.com/takeout/download?j=$job&i=$i&user=123456789">Download</a>"""

    @Test fun multiPart() {
        val html = "<html><body>" + (0..3).joinToString("") { link(it) } + "</body></html>"
        assertEquals(ArchiveInfo(job, "123456789", 4), parseArchive(html))
    }

    @Test fun singlePart() {
        assertEquals(1, parseArchive("<p>${link(0)}</p>")?.partCount)
    }

    @Test fun noLinks() {
        assertNull(parseArchive("<html><body>nothing here</body></html>"))
    }

    @Test fun partUrl() {
        assertEquals(
            "https://takeout.google.com/takeout/download?j=$job&user=123456789&i=2",
            partDownloadUrl(ArchiveInfo(job, "123456789", 4), 2),
        )
    }
}
