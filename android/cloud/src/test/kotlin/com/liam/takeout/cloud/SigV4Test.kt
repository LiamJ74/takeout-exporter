package com.liam.takeout.cloud

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SigV4Test {
    /** Vecteurs officiels de la doc AWS « Signature Calculations » (GET Object et URL pré-signée). */
    @Test fun sigV4OfficialVectors() {
        val d = 1_369_353_600_000L   // 2013-05-24T00:00:00Z
        val v = SigV4("AKIAIOSFODNN7EXAMPLE", "wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY", "us-east-1")
        val empty = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
        val auth = v.sign("GET", "https://examplebucket.s3.amazonaws.com/test.txt", mapOf("Range" to "bytes=0-9"), empty, d)["Authorization"]
        assertEquals("AWS4-HMAC-SHA256 Credential=AKIAIOSFODNN7EXAMPLE/20130524/us-east-1/s3/aws4_request, " +
            "SignedHeaders=host;range;x-amz-content-sha256;x-amz-date, " +
            "Signature=f0e8bdb87c964420e857bd35b5d6ed310bd44f0170aba48dd91039c6036bdb41", auth)
        val pre = v.presign("https://examplebucket.s3.amazonaws.com/test.txt", expires = 86_400, date = d)
        assertTrue(pre.endsWith("X-Amz-Signature=aeeed9bbccd4d02ee5c0109b86d86835f995330da4c265957d157751f604d404"), pre)
    }

    @Test fun encodePath() {
        assertEquals("a%20b/%C3%A9t%C3%A9%2B.zip", SigV4.encodePath("a b/été+.zip"))
    }
}
