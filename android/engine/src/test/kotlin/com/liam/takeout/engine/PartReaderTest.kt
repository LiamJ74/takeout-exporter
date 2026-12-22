package com.liam.takeout.engine

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.File

class PartReaderTest {
    private val a = "A".repeat(1000)
    private val MID_B = 512 + 1024 + 512 + 1000 // inside b.txt's data
    private val END_A = 512 + 1024 // aligned on a.txt's end
    private val b = "B".repeat(3000)

    /** Tar a.txt + b.txt, cut the raw tar mid-b.txt, gzip each slice independently. */
    private fun parts(dir: File, vararg cuts: Int): List<File> {
        val bos = ByteArrayOutputStream()
        TarArchiveOutputStream(bos).use { t ->
            for ((n, c) in listOf("a.txt" to a, "b.txt" to b)) {
                t.putArchiveEntry(TarArchiveEntry(n).apply { size = c.length.toLong() })
                t.write(c.toByteArray()); t.closeArchiveEntry()
            }
        }
        val tar = bos.toByteArray()
        val bounds = listOf(0) + cuts.toList() + tar.size
        return bounds.zipWithNext().mapIndexed { i, (from, to) ->
            File(dir, "part$i.tgz").also { f ->
                GzipCompressorOutputStream(f.outputStream()).use { it.write(tar, from, to - from) }
            }
        }
    }

    @Test fun reads_entries_in_order_across_parts(@TempDir dir: File) {
        val got = mutableListOf<Pair<String, String>>()
        readParts(parts(dir, MID_B)) { path, _, s -> got += path to s.readBytes().decodeToString() }
        assertEquals(listOf("a.txt" to a, "b.txt" to b), got)
    }

    @Test fun signals_part_consumed_in_order(@TempDir dir: File) {
        val consumed = mutableListOf<String>()
        readParts(parts(dir, MID_B), onPartConsumed = { consumed += it.name }) { _, _, s -> s.readBytes() }
        assertEquals(listOf("part0.tgz", "part1.tgz"), consumed)
    }

    private fun events(parts: List<File>) = mutableListOf<String>().also { ev ->
        readParts(parts, { ev += "released:${it.name}" }) { p, _, s -> s.readBytes(); ev += "handled:$p" }
    }

    @Test fun part_straddling_entry_is_released_only_after_it_is_drained(@TempDir dir: File) {
        val ev = events(parts(dir, MID_B))
        assert(ev.indexOf("released:part0.tgz") > ev.indexOf("handled:b.txt")) { "$ev" }
    }

    @Test fun cleanly_ended_part_is_released_before_next_entry(@TempDir dir: File) {
        val ev = events(parts(dir, END_A, MID_B))
        assert(ev.indexOf("released:part0.tgz") in 0 until ev.indexOf("handled:b.txt")) { "$ev" }
        assertEquals(listOf("part0.tgz", "part1.tgz", "part2.tgz"), ev.filter { it.startsWith("released") }.map { it.substring(9) })
    }

    @Test fun openPart_is_called_lazily_once_per_part_in_order(@TempDir dir: File) {
        val ps = parts(dir, END_A)
        val ev = mutableListOf<String>()
        readParts(ps, { ev += "released:${it.name}" }, { ev += "open:${it.name}"; it.inputStream() }) { p, _, s -> s.readBytes(); ev += "handled:$p" }
        assertEquals(listOf("open:part0.tgz", "handled:a.txt", "open:part1.tgz", "released:part0.tgz", "handled:b.txt", "released:part1.tgz"), ev)
    }
}
