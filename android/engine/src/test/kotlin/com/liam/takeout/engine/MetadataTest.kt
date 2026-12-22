package com.liam.takeout.engine

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull

class MetadataTest {
    @Test fun parses_timestamp_and_gps() {
        val s = parseSidecar("""{"photoTakenTime":{"timestamp":"1609459200"},"geoData":{"latitude":48.8,"longitude":2.3}}""".toByteArray())!!
        assertEquals(1609459200L, s.takenTimestamp); assertEquals(48.8, s.lat); assertEquals(2.3, s.lon)
    }
    @Test fun ignores_zero_gps() {
        val s = parseSidecar("""{"geoData":{"latitude":0,"longitude":0}}""".toByteArray())!!
        assertNull(s.lat); assertNull(s.lon)
    }
    @Test fun truncated_json_returns_null() { assertNull(parseSidecar("""{"photoTakenTi""".toByteArray())) }
    @Test fun date_from_filename() {
        assertEquals(1463747400L, dateFromFilename("IMG_20160520_123000.jpg"))
        assertEquals(1463702400L, dateFromFilename("a/b/2016-05-20 x.jpg"))
        assertNull(dateFromFilename("photo.jpg"))
    }
    @Test fun name_mapping() {
        assertEquals(listOf("a.jpg.json", "a.jpg.supplemental-metadata.json"), sidecarNamesFor("a.jpg"))
        assertEquals(
            listOf("d/a(1).jpg.json", "d/a(1).jpg.supplemental-metadata.json", "d/a.jpg(1).json"),
            sidecarNamesFor("d/a(1).jpg")
        )
        assertEquals("a.jpg", photoNameFor("a.jpg.json"))
        assertEquals("a.jpg", photoNameFor("a.jpg.supplemental-metadata.json"))
        assertEquals("a(1).jpg", photoNameFor("a.jpg(1).json"))
    }
    @Test fun pairs_json_then_photo() {
        val p = Pairer(); assertNull(p.pushJson("a.jpg.json", Sidecar(takenTimestamp = 1)))
        assertEquals(1L, p.pushPhoto("a.jpg")?.takenTimestamp)
    }
    @Test fun pairs_photo_then_json() {
        val p = Pairer(); assertNull(p.pushPhoto("a.jpg"))
        assertEquals("a.jpg", p.pushJson("a.jpg.json", Sidecar(takenTimestamp = 2)))
        assertNull(p.take("a.jpg")) // unblock path stashed nothing
        assertEquals(emptyList<String>(), p.flush())
    }
    @Test fun flush_returns_unpaired() { val p = Pairer(); p.pushPhoto("x.jpg"); assertEquals(listOf("x.jpg"), p.flush()) }
    @Test fun json_first_sidecar_removed_on_photo() {
        val p = Pairer(); p.pushJson("a.jpg.json", Sidecar(takenTimestamp = 1))
        assertEquals(1L, p.pushPhoto("a.jpg")?.takenTimestamp)
        assertNull(p.pushPhoto("a.jpg"))
    }
    @Test fun photo_first_unblock_does_not_stash() {
        val p = Pairer(); assertNull(p.pushPhoto("a.jpg"))
        assertEquals("a.jpg", p.pushJson("a.jpg.json", Sidecar(takenTimestamp = 2)))
        assertNull(p.pushPhoto("a.jpg"))
    }
}
