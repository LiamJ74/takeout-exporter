package com.liam.takeout.app.transfer

import android.content.Context

/**
 * Seam between the Android shells and app wiring (client, destinations, DB), which Task 9 installs.
 * Until set, shells report Failed instead of crashing.
 */
object TransferHost {
    @Volatile var engineFactory: ((Context, (TransferState) -> Unit) -> TransferEngine)? = null

    /** Every error path emits its final state through [onState] too (the engine already does on the nominal path). */
    /** App-level observer (UI state), fed on every path together with the shell's [onState]. */
    @Volatile var observer: ((TransferState) -> Unit)? = null

    fun run(context: Context, shellState: (TransferState) -> Unit): TransferState {
        val onState = { s: TransferState -> observer?.invoke(s); shellState(s) }
        val factory = engineFactory ?: return TransferState.Failed("not configured").also(onState)
        return try {
            factory(context, onState).run()
        } catch (e: Exception) { // e.g. session dead while listing parts
            when ((classifyDownloadError(e) as? PausedException)?.reason) {
                PauseReason.WIFI -> TransferState.PausedWifi
                PauseReason.AUTH -> TransferState.PausedAuth
                null -> TransferState.Failed(e.javaClass.simpleName)
            }.also(onState)
        }
    }
}
