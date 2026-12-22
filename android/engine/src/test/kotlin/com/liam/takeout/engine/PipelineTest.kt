package com.liam.takeout.engine

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

class FailingDestination : Destination {
    override val name = "failing"
    override fun exists(relPath: String) = false
    override fun send(relPath: String, source: InputStream, size: Long) = throw java.io.IOException("boom")
}

class ExistsThrowsDestination : Destination {
    override val name = "A"
    override fun exists(relPath: String): Boolean = throw java.io.IOException("auth")
    override fun send(relPath: String, source: InputStream, size: Long) {}
}

class PipelineTest {
    /** One tar (like a real Takeout), gzipped as a single part, or cut after [cutAfter] entries (<512 B each = 1024 B in tar). */
    private fun parts(dir: File, vararg entries: Pair<String, String>, cutAfter: Int? = null): List<File> {
        val bos = ByteArrayOutputStream()
        TarArchiveOutputStream(bos).use { t ->
            for ((n, c) in entries) {
                t.putArchiveEntry(TarArchiveEntry(n).apply { size = c.length.toLong() })
                t.write(c.toByteArray()); t.closeArchiveEntry()
            }
        }
        val tar = bos.toByteArray()
        val cut = if (cutAfter == null) tar.size else cutAfter * 1024
        return listOf(0 to cut, cut to tar.size).filter { it.second > it.first }.mapIndexed { i, (from, to) ->
            File(dir, "p$i.tgz").also { f -> GzipCompressorOutputStream(f.outputStream()).use { it.write(tar, from, to - from) } }
        }
    }

    private fun json(ts: Long) = """{"photoTakenTime":{"timestamp":"$ts"}}"""
    private val ts2021 = 1612137600L // 2021-02-01

    private fun run(parts: List<File>, dests: List<Destination>, tmp: File, store: SentStore = InMemorySentStore()) =
        runPipeline(parts, dests, Layout.YEAR, store, tmp)

    @Test fun delivers_photo_with_json_date_organized_by_year(@TempDir d: File, @TempDir w: File, @TempDir tmp: File) {
        val p = parts(w, "a.jpg" to "AAA", "a.jpg.json" to json(ts2021))
        val r = run(p, listOf(LocalDestination(d)), tmp)
        assertEquals("AAA", File(d, "2021/a.jpg").readText())
        assertEquals(1, r.sent); assertTrue(r.canDeleteParts)
        assertEquals(0, tmp.listFiles()!!.size)
    }

    @Test fun json_in_next_part_still_pairs(@TempDir d: File, @TempDir w: File, @TempDir tmp: File) {
        val ps = parts(w, "a.jpg" to "AAA", "a.jpg.json" to json(ts2021), cutAfter = 1)
        assertEquals(2, ps.size)
        run(ps, listOf(LocalDestination(d)), tmp)
        assertTrue(File(d, "2021/a.jpg").exists())
    }

    @Test fun missing_json_falls_back_to_filename_date(@TempDir d: File, @TempDir w: File, @TempDir tmp: File) {
        val p = parts(w, "IMG_20200101_000000.jpg" to "X")
        run(p, listOf(LocalDestination(d)), tmp)
        assertTrue(File(d, "2020/IMG_20200101_000000.jpg").exists())
    }

    @Test fun non_photo_ignored(@TempDir d: File, @TempDir w: File, @TempDir tmp: File) {
        val p = parts(w, "archive_browser.html" to "<html>")
        val r = run(p, listOf(LocalDestination(d)), tmp)
        assertEquals(0, r.sent); assertEquals(0, d.listFiles()!!.size)
    }

    @Test fun rerun_does_not_resend_same_content(@TempDir d: File, @TempDir w: File, @TempDir tmp: File) {
        val p = parts(w, "a.jpg" to "AAA", "a.jpg.json" to json(ts2021))
        val store = InMemorySentStore(); val dest = listOf(LocalDestination(d))
        assertEquals(1, run(p, dest, tmp, store).sent)
        assertEquals(0, run(p, dest, tmp, store).sent)
    }

    @Test fun name_collision_different_content_gets_suffix(@TempDir d: File, @TempDir w: File, @TempDir tmp: File) {
        val p0 = parts(File(w, "x").also { it.mkdir() }, "a.jpg" to "AAA", "a.jpg.json" to json(ts2021))
        val p1 = parts(File(w, "y").also { it.mkdir() }, "a.jpg" to "BBB", "a.jpg.json" to json(ts2021))
        val store = InMemorySentStore(); val dest = listOf(LocalDestination(d))
        run(p0, dest, tmp, store); run(p1, dest, tmp, store)
        assertEquals("AAA", File(d, "2021/a.jpg").readText())
        assertEquals("BBB", File(d, "2021/a-1.jpg").readText())
    }

    @Test fun failing_dest_keeps_parts_and_pending(@TempDir ok: File, @TempDir w: File, @TempDir tmp: File) {
        val p = parts(w, "a.jpg" to "AAA", "a.jpg.json" to json(ts2021))
        val consumed = mutableListOf<File>(); val failed = mutableListOf<String>()
        val r = runPipeline(p, listOf(FailingDestination(), LocalDestination(ok)), Layout.YEAR,
            InMemorySentStore(), tmp, onPartConsumed = { consumed += it }, onDestFailed = { failed += it })
        assertFalse(r.canDeleteParts)
        assertEquals(listOf("2021/a.jpg"), r.pending["failing"])
        assertEquals(listOf("failing"), failed)
        assertTrue(File(ok, "2021/a.jpg").exists())
        assertTrue(consumed.isEmpty())
        assertEquals(1, tmp.listFiles()!!.size) // temp kept
    }

    @Test fun rerun_after_partial_failure_skips_ok_dest(@TempDir ok: File, @TempDir w: File, @TempDir tmp: File) {
        val p = parts(w, "a.jpg" to "AAA", "a.jpg.json" to json(ts2021))
        val store = InMemorySentStore(); val dests = listOf(LocalDestination(ok), FailingDestination())
        assertEquals(1, run(p, dests, tmp, store).sent)
        assertEquals(0, run(p, dests, tmp, store).sent)
        assertFalse(File(ok, "2021/a-1.jpg").exists())
    }

    @Test fun failure_stops_staging_new_temp_files(@TempDir w: File, @TempDir tmp: File) {
        val p = parts(w, "a.jpg" to "AAA", "a.jpg.json" to json(ts2021),
            "b.jpg" to "B", "c.jpg" to "C", "d.jpg" to "D", "e.jpg" to "E")
        val r = run(p, listOf(FailingDestination()), tmp)
        assertFalse(r.canDeleteParts)
        assertEquals(listOf("2021/a.jpg"), r.pending["failing"])
        assertEquals(1, tmp.walkTopDown().count { it.isFile }) // only a.jpg's temp; b..e never staged
    }

    @Test fun exists_throwing_marks_dest_failed_and_continues(@TempDir ok: File, @TempDir w: File, @TempDir tmp: File) {
        val p = parts(w, "a.jpg" to "AAA", "a.jpg.json" to json(ts2021))
        val failed = mutableListOf<String>()
        val r = runPipeline(p, listOf(ExistsThrowsDestination(), LocalDestination(ok, "B")), Layout.YEAR,
            InMemorySentStore(), tmp, onDestFailed = { failed += it })
        assertEquals("AAA", File(ok, "2021/a.jpg").readText())
        assertEquals(listOf("2021/a.jpg"), r.pending["A"])
        assertEquals(listOf("A"), failed)
        assertFalse(r.canDeleteParts)
    }
}
