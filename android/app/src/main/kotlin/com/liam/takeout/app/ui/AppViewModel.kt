package com.liam.takeout.app.ui

import com.liam.takeout.app.transfer.TransferState
import com.liam.takeout.google.ExportAction

/** Every user-visible message is one of these keys (resolved to a string resource by the UI). Never a literal. */
enum class Txt(val key: String) {
    ERROR_GENERIC("error_generic"),
    ERROR_TRANSFER("error_transfer"),
}

sealed interface UiState {
    data object SignedOut : UiState
    data object NeedDestinations : UiState
    /** created=false: no live export yet, the user must trigger creation. */
    data class Preparing(val created: Boolean) : UiState
    /** Export ready to transfer. [bytes]/[parts] come from the manage listing (0 when unknown). */
    data class Ready(val bytes: Long = 0, val parts: Int = 0) : UiState
    data class Transferring(val sent: Int) : UiState
    data object PausedWifi : UiState
    /** Session over (also used for paused-auth): offers re-login and recreate. */
    data object Expired : UiState
    /** A destination failed: resumable, distinct from Failed. */
    data class NeedsAttention(val destinations: List<String>) : UiState
    data class Finished(val sent: Int, val destinations: Int) : UiState
    data class Failed(val msg: Txt) : UiState
}

/**
 * Plain holder (no Android deps -> JVM-testable), kept alive by [com.liam.takeout.app.Graph].
 * [async] runs blocking work off the main thread; tests pass it inline.
 */
class AppViewModel(
    private val isSignedIn: () -> Boolean,
    private val destCount: () -> Int,
    private val action: () -> ExportAction,
    private val create: () -> Boolean,
    private val startTransfer: () -> Unit,
    private val async: (() -> Unit) -> Unit,
) {
    @Volatile var listener: ((UiState) -> Unit)? = null
    @Volatile var ui: UiState = UiState.SignedOut
        private set(v) { field = v; listener?.invoke(v) }

    /** Size of the ready export, remembered so the history can record it once the transfer completes. */
    @Volatile var exportBytes: Long = 0
        private set

    fun refresh() {
        if (!isSignedIn()) { ui = UiState.SignedOut; return }
        if (destCount() == 0) { ui = UiState.NeedDestinations; return }
        async { ui = guarded { map(action()) } }
    }

    fun createExport() = async {
        ui = guarded {
            // Re-check first: the user may already have an export (made here or on Google Takeout directly).
            // Only POST a new one when none is live — never duplicate an existing export.
            when (val a = action()) {
                is ExportAction.Ready, ExportAction.Preparing -> map(a)
                ExportAction.CreateNew ->
                    if (create()) UiState.Preparing(created = true) else UiState.Failed(Txt.ERROR_GENERIC)
            }
        }
    }

    fun recreate() = createExport()

    fun transferAll() { ui = UiState.Transferring(0); startTransfer() }
    fun resume() = transferAll()

    fun onTransfer(s: TransferState) {
        ui = when (s) {
            is TransferState.Running -> UiState.Transferring(s.sent)
            TransferState.PausedWifi -> UiState.PausedWifi
            TransferState.PausedAuth -> UiState.Expired
            is TransferState.NeedsAttention -> UiState.NeedsAttention(s.pending.keys.toList())
            is TransferState.Done -> UiState.Finished(s.sent, destCount())
            is TransferState.Failed -> UiState.Failed(Txt.ERROR_TRANSFER) // reason is a class name: never shown
        }
    }

    /** Replays the service's last state only if still in flight; a terminal one (Done/Failed) must not pin later launches. */
    fun restore(last: TransferState?) = when (last) {
        is TransferState.Running, TransferState.PausedWifi, TransferState.PausedAuth, is TransferState.NeedsAttention -> onTransfer(last)
        else -> refresh()
    }

    private fun map(a: ExportAction): UiState = when (a) {
        ExportAction.CreateNew -> UiState.Preparing(created = false)
        ExportAction.Preparing -> UiState.Preparing(created = true)
        is ExportAction.Ready -> { exportBytes = a.bytes; UiState.Ready(a.bytes, a.parts) }
    }

    private fun guarded(f: () -> UiState): UiState = try { f() } catch (e: Exception) {
        if (e is java.io.IOException && Regex("HTTP (401|403)\\b").containsMatchIn(e.message.orEmpty())) UiState.Expired
        else UiState.Failed(Txt.ERROR_GENERIC)
    }
}
