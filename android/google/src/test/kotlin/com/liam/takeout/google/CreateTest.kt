package com.liam.takeout.google

import java.net.URLDecoder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CreateTest {
    private val t = CreateTokens(at = "a/b+c=d", fsid = "-123456", bl = "boq_takeout_20261201.00_p0")
    private fun dec(s: String) = URLDecoder.decode(s, "UTF-8")

    @Test fun url() {
        val u = buildCreateRequest(t, reqId = 7).url
        assertTrue(u.startsWith("https://takeout.google.com/_/TakeoutUi/data/batchexecute?"))
        for (p in listOf("rpcids=U5lrKc", "f.sid=-123456", "bl=boq_takeout_20261201.00_p0", "hl=fr", "rt=c", "_reqid=7"))
            assertTrue(u.contains(p), p)
    }

    @Test fun headers() {
        assertEquals(
            mapOf(
                "X-Same-Domain" to "1",
                "Origin" to "https://takeout.google.com",
                "Referer" to "https://takeout.google.com/",
                "Content-Type" to "application/x-www-form-urlencoded;charset=UTF-8",
            ),
            buildCreateRequest(t).headers,
        )
    }

    @Test fun body() {
        val b = buildCreateRequest(t).body
        assertTrue(b.startsWith("f.req="))
        val (f, at) = b.removePrefix("f.req=").split("&at=")
        val freq = dec(f)
        for (s in listOf("U5lrKc", "photos", "TGZ", "2147483648")) assertTrue(freq.contains(s), s)
        assertEquals("a/b+c=d", dec(at))
        assertTrue(!at.contains("/") && !at.contains("="))
    }

    @Test fun customSplit() {
        assertTrue(dec(buildCreateRequest(t, splitBytes = 1_000L).body).contains("1000"))
    }
}
