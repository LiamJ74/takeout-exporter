package com.liam.takeout.engine

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.File

class MainIntegrationTest {
    @Test fun two_parts_end_to_end_via_listTgzParts(@TempDir parts: File, @TempDir out: File, @TempDir tmp: File) {
        val bos = ByteArrayOutputStream()
        TarArchiveOutputStream(bos).use { t ->
            for ((n, c) in listOf("a.jpg" to "AAA", "a.jpg.json" to """{"photoTakenTime":{"timestamp":"1612137600"}}""")) {
                t.putArchiveEntry(TarArchiveEntry(n).apply { size = c.length.toLong() })
                t.write(c.toByteArray()); t.closeArchiveEntry()
            }
        }
        val tar = bos.toByteArray(); val cut = 1024 // photo in part 0, sidecar + EOF in part 1
        // written in reverse order to prove sorting by name
        File(parts, "p1.tgz").let { f -> GzipCompressorOutputStream(f.outputStream()).use { it.write(tar, cut, tar.size - cut) } }
        File(parts, "p0.tgz").let { f -> GzipCompressorOutputStream(f.outputStream()).use { it.write(tar, 0, cut) } }
        File(parts, "ignore.txt").writeText("x")

        val list = listTgzParts(parts)
        assertEquals(listOf("p0.tgz", "p1.tgz"), list.map { it.name })
        val r = runPipeline(list, listOf(LocalDestination(out)), Layout.YEAR, InMemorySentStore(), tmp)
        assertEquals("AAA", File(out, "2021/a.jpg").readText())
        assertEquals(1, r.sent); assertTrue(r.canDeleteParts)
    }
}
