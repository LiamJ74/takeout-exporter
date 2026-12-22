package com.liam.takeout.app.transfer

import com.liam.takeout.app.data.CampaignState
import com.liam.takeout.engine.Destination
import com.liam.takeout.engine.Layout
import com.liam.takeout.engine.SentStore
import com.liam.takeout.engine.runPipeline
import java.io.File

enum class PauseReason { WIFI, AUTH }

/** Thrown by `download` when Wi-Fi is gone or the Google session expired. */
class PausedException(val reason: PauseReason) : Exception(reason.name)

sealed interface TransferState {
    data class Running(val sent: Int) : TransferState
    data object PausedWifi : TransferState
    data object PausedAuth : TransferState
    data class Done(val sent: Int) : TransferState
    /** A destination failed: resumable (re-run from 0, anti-dup). Not a hard failure. */
    data class NeedsAttention(val pending: Map<String, List<String>>) : TransferState
    /** Hard, non-resumable failure. */
    data class Failed(val reason: String) : TransferState
}

private class DestFailedStop : Exception()

/** Maps transport failures to a pause; anything else is a real failure. */
fun classifyDownloadError(e: Exception): Exception = when {
    e is PausedException -> e
    e is java.net.SocketException || e is java.net.UnknownHostException || // SocketException covers ConnectException/NoRouteToHost
        e is java.net.SocketTimeoutException || e is javax.net.ssl.SSLException || e is java.io.EOFException -> PausedException(PauseReason.WIFI)
    e is java.io.IOException && Regex("HTTP (401|403)\\b").containsMatchIn(e.message.orEmpty()) -> PausedException(PauseReason.AUTH)
    else -> e
}

/**
 * Pure driver. Resume v1 = re-run runPipeline over ALL parts; anti-dup (SentStore) makes that safe.
 * currentPart is progress info only. ponytail: re-downloads earlier parts on resume; accepted v1 ceiling.
 */
class TransferEngine(
    private val partCount: Int,
    private val partFile: (Int) -> File,
    private val download: (Int, File) -> Unit,
    private val destinations: List<Destination>,
    private val store: SentStore,
    private val layout: Layout,
    private val tmpDir: File,
    private val saveState: (CampaignState) -> Unit,
    private val jobId: String? = null,
    private val userId: String? = null,
    private val signal: () -> PauseReason? = { null },
    private val onState: (TransferState) -> Unit = {},
    private val maxRetries: Int = 3,
    private val backoff: (Int) -> Unit = { Thread.sleep(1500L * it) },
) {
    /**
     * A hard [TransferState.Failed] is almost always transient (a blip mid-download). Anti-dup makes a
     * re-run safe, so we retry silently before surfacing the error — the user asked for auto-refresh over
     * a manual "Reprendre". Pauses, dest failures and Done surface immediately; only the catch-all retries.
     * ponytail: fixed 3 tries + linear backoff; enough for a flaky link, bounded so a real fault still shows.
     */
    fun run(): TransferState {
        repeat(maxRetries) { i ->
            val r = attempt()
            if (r !is TransferState.Failed) return r
            if (i < maxRetries - 1) backoff(i + 1) else return r.also(onState)
        }
        error("unreachable")
    }

    private fun attempt(): TransferState {
        val parts = (0 until partCount).map(partFile)
        var current = 0
        val failedDests = LinkedHashSet<String>()
        fun state(pending: Map<String, List<String>>) = CampaignState(jobId, userId, partCount, current, pending)
        val result = try {
            runPipeline(
                parts, destinations, layout, store, tmpDir,
                onProgress = { onState(TransferState.Running(it)) },
                onPartConsumed = { it.delete() },
                onDestFailed = { failedDests += it },
                openPart = { f ->
                    // index via identity-ish lookup; partFile is injective so indexOf is exact
                    // Rule 5 + bounded disk: once a destination failed we can neither delete parts nor stage more.
                    // ponytail: one flaky destination pauses the whole campaign until resume; healthy dests don't continue.
                    if (failedDests.isNotEmpty()) throw DestFailedStop()
                    current = parts.indexOf(f)
                    signal()?.let { throw PausedException(it) }
                    try { download(current, f) } catch (e: Exception) { f.delete(); throw classifyDownloadError(e) }
                    f.inputStream()
                },
            )
        } catch (e: PausedException) {
            saveState(state(emptyMap()))
            return (if (e.reason == PauseReason.WIFI) TransferState.PausedWifi else TransferState.PausedAuth).also(onState)
        } catch (e: DestFailedStop) {
            val pending = failedDests.associateWith { emptyList<String>() } // names only; photo list unavailable on abort
            saveState(state(pending))
            return TransferState.NeedsAttention(pending).also(onState)
        } catch (e: Exception) {
            return TransferState.Failed(e.javaClass.simpleName) // retried by run(); emitted only once it gives up
        }
        saveState(state(result.pending))
        val s = if (result.pending.isEmpty()) TransferState.Done(result.sent)
        else TransferState.NeedsAttention(result.pending)
        return s.also(onState)
    }
}
