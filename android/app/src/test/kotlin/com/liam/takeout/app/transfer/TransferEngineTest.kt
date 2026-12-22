package com.liam.takeout.app.transfer

import com.liam.takeout.app.data.CampaignState
import com.liam.takeout.engine.Destination
import com.liam.takeout.engine.InMemorySentStore
import com.liam.takeout.engine.Layout
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.InputStream

class RecDest(override val name: String, var fail: Boolean = false) : Destination {
    val sends = mutableListOf<String>()
    override fun exists(relPath: String) = false
    override fun send(relPath: String, source: InputStream, size: Long) {
        if (fail) throw java.io.IOException("boom")
        sends += relPath; source.readBytes()
    }
}

class TransferEngineTest {
    private val json = """{"photoTakenTime":{"timestamp":"1612137600"}}"""

    /** One continuous tar split into gzip parts after every 2 entries (1024 B per small entry), like real Takeout. */
    private fun split(vararg e: Pair<String, String>, per: Int = 2): List<ByteArray> {
        val bos = java.io.ByteArrayOutputStream()
        TarArchiveOutputStream(bos).use { t ->
            for ((n, c) in e) { t.putArchiveEntry(TarArchiveEntry(n).apply { size = c.length.toLong() }); t.write(c.toByteArray()); t.closeArchiveEntry() }
        }
        val tar = bos.toByteArray(); val step = per * 1024
        return (0 until tar.size step step).map { from ->
            val o = java.io.ByteArrayOutputStream()
            GzipCompressorOutputStream(o).use { it.write(tar, from, minOf(step, tar.size - from)) }; o.toByteArray()
        }
    }

    private class Env(val dir: File, val blobs: List<ByteArray>, val dests: List<Destination>, val store: InMemorySentStore = InMemorySentStore()) {
        val downloads = mutableListOf<Int>()
        val saved = mutableListOf<CampaignState>()
        var onDownload: (Int) -> Unit = {}
        fun engine(backoff: (Int) -> Unit = {}, onState: (TransferState) -> Unit = {}) = TransferEngine(
            partCount = blobs.size, partFile = { File(dir, "part$it.tgz") },
            download = { i, f -> onDownload(i); downloads += i; f.writeBytes(blobs[i]) },
            destinations = dests, store = store, layout = Layout.YEAR, tmpDir = File(dir, "tmp"),
            saveState = { saved += it }, jobId = "j", userId = "u",
            backoff = backoff, onState = onState,
        )
    }

    @Test fun happy_path(@TempDir d: File) {
        val dest = RecDest("A")
        val env = Env(d, split("x/a.jpg" to "A", "x/a.jpg.json" to json, "x/b.jpg" to "B", "x/b.jpg.json" to json), listOf(dest))
        assertEquals(TransferState.Done(2), env.engine().run())
        assertEquals(2, dest.sends.size)
        assertEquals(0, d.listFiles { f -> f.name.endsWith(".tgz") }!!.size)
    }

    @Test fun destination_fails_then_resume(@TempDir d: File) {
        val ok = RecDest("ok"); val bad = RecDest("bad", fail = true)
        val env = Env(d, listOf(ByteArray(0)).let { split("a.jpg" to "A", "a.jpg.json" to json, "b.jpg" to "B", "b.jpg.json" to json) }, listOf(ok, bad))
        val s = env.engine().run()
        assertTrue(s is TransferState.NeedsAttention)
        assertTrue((s as TransferState.NeedsAttention).pending.containsKey("bad"))
        assertEquals(listOf(0), env.downloads) // part1 never downloaded: bounded disk
        assertEquals(1, ok.sends.size)
        assertTrue(File(d, "part0.tgz").exists()) // rule 5
        assertTrue(env.saved.last().pending.containsKey("bad"))
        bad.fail = false; val before = ok.sends.size
        assertEquals(TransferState.Done(2), env.engine().run())
        assertEquals(before + 1, ok.sends.size) // only b.jpg; a.jpg not re-sent (anti-dup)
        assertEquals(2, ok.sends.toSet().size)
        assertEquals(2, bad.sends.size)
    }

    @Test fun classify_download_errors() {
        fun r(e: Exception) = (classifyDownloadError(e) as? PausedException)?.reason
        for (e in listOf(java.net.UnknownHostException(), java.net.ConnectException(), java.net.SocketTimeoutException(),
            java.net.NoRouteToHostException(), java.net.SocketException("reset"), javax.net.ssl.SSLException("x"), java.io.EOFException()))
            assertEquals(PauseReason.WIFI, r(e), e.javaClass.name)
        assertEquals(PauseReason.AUTH, r(java.io.IOException("HTTP 401 for https://x")))
        assertEquals(PauseReason.AUTH, r(java.io.IOException("HTTP 403 for https://x")))
        assertNull(r(java.io.IOException("HTTP 500 for https://x")))
        assertNull(r(IllegalStateException("x")))
        assertEquals(PauseReason.AUTH, r(PausedException(PauseReason.AUTH)))
    }

    @Test fun auth_expiry_then_resume(@TempDir d: File) {
        val dest = RecDest("A")
        val env = Env(d, split("a.jpg" to "A", "a.jpg.json" to json, "b.jpg" to "B", "b.jpg.json" to json), listOf(dest))
        env.onDownload = { if (it == 1) throw PausedException(PauseReason.AUTH) }
        assertEquals(TransferState.PausedAuth, env.engine().run())
        assertEquals(1, dest.sends.size)
        assertEquals(1, env.saved.last().currentPart)
        assertFalse(File(d, "part1.tgz").exists())
        env.onDownload = {}
        assertEquals(TransferState.Done(1), env.engine().run()) // a.jpg skipped by anti-dup
        assertEquals(2, dest.sends.size)
        assertEquals(2, dest.sends.toSet().size)
    }

    @Test fun wifi_loss_then_resume(@TempDir d: File) {
        val dest = RecDest("A")
        val env = Env(d, split("a.jpg" to "A", "a.jpg.json" to json, "b.jpg" to "B", "b.jpg.json" to json), listOf(dest))
        env.onDownload = { throw PausedException(PauseReason.WIFI) }
        assertEquals(TransferState.PausedWifi, env.engine().run())
        assertTrue(env.downloads.isEmpty())
        env.onDownload = {}
        assertEquals(TransferState.Done(2), env.engine().run())
    }

    @Test fun transient_failure_auto_retries_without_surfacing(@TempDir d: File) {
        val dest = RecDest("A")
        val env = Env(d, split("a.jpg" to "A", "a.jpg.json" to json, "b.jpg" to "B", "b.jpg.json" to json), listOf(dest))
        var blips = 2 // first two attempts throw a non-network error (the catch-all Failed path)
        env.onDownload = { if (blips > 0) { blips--; throw IllegalStateException("blip") } }
        val seen = mutableListOf<TransferState>()
        assertEquals(TransferState.Done(2), env.engine(backoff = {}, onState = { seen += it }).run())
        assertFalse(seen.any { it is TransferState.Failed }) // retried silently, never flashed the error
    }

    @Test fun hard_failure_surfaces_after_retries(@TempDir d: File) {
        val dest = RecDest("A")
        val env = Env(d, split("a.jpg" to "A", "a.jpg.json" to json), listOf(dest))
        var attempts = 0
        env.onDownload = { attempts++; throw IllegalStateException("permanent") }
        val seen = mutableListOf<TransferState>()
        val s = env.engine(backoff = {}, onState = { seen += it }).run()
        assertTrue(s is TransferState.Failed)
        assertEquals(1, seen.count { it is TransferState.Failed }) // emitted once, only after giving up
        assertEquals(3, attempts) // tried maxRetries times before surfacing
    }

    @Test fun missing_sidecar(@TempDir d: File) {
        val dest = RecDest("A")
        val env = Env(d, split("Takeout/Google Photos/IMG_20190305_101010.jpg" to "A"), listOf(dest))
        assertEquals(TransferState.Done(1), env.engine().run())
        assertEquals(listOf("2019/IMG_20190305_101010.jpg"), dest.sends)
    }
}
