package com.liam.takeout.app.ui

import com.liam.takeout.app.transfer.TransferState
import com.liam.takeout.google.ExportAction
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class AppViewModelTest {
    private var action: () -> ExportAction = { ExportAction.Preparing }
    private var created = 0
    private var started = 0
    private var signedIn = true
    private var dests = 2

    private fun vm() = AppViewModel(
        isSignedIn = { signedIn }, destCount = { dests },
        action = { action() }, create = { created++; true }, startTransfer = { started++ },
        async = { it() },
    )

    @Test fun createNewIsPreparingNotYetCreated() {
        action = { ExportAction.CreateNew }
        val v = vm().apply { refresh() }
        assertEquals(UiState.Preparing(created = false), v.ui)
        v.createExport()
        assertEquals(1, created)
        assertEquals(UiState.Preparing(created = true), v.ui)
    }

    @Test fun createExportSkipsCreationWhenAnExportIsAlreadyAvailable() {
        // The user may have made an export themselves: re-check before creating, never duplicate it.
        action = { ExportAction.Ready("existing") }
        val v = vm()
        v.createExport()
        assertEquals(0, created)
        assertEquals(UiState.Ready(), v.ui)
    }

    @Test fun createExportSkipsCreationWhenOneIsAlreadyInProgress() {
        action = { ExportAction.Preparing }
        val v = vm()
        v.createExport()
        assertEquals(0, created)
        assertEquals(UiState.Preparing(created = true), v.ui)
    }

    @Test fun preparingIsPreparing() {
        assertEquals(UiState.Preparing(created = true), vm().apply { refresh() }.ui)
    }

    @Test fun readyIsReady() {
        action = { ExportAction.Ready("job") }
        assertEquals(UiState.Ready(), vm().apply { refresh() }.ui)
    }

    @Test fun exportBytesRememberedForHistory() {
        action = { ExportAction.Ready("job", bytes = 907_000_000_000L, parts = 9) }
        assertEquals(907_000_000_000L, vm().apply { refresh() }.exportBytes)
    }

    @Test fun expiredSessionIsExpiredWithRecreate() {
        action = { throw IOException("HTTP 401 for x") }
        val v = vm().apply { refresh() }
        assertEquals(UiState.Expired, v.ui)
        action = { ExportAction.CreateNew }
        v.recreate()
        assertEquals(1, created)
        assertEquals(UiState.Preparing(created = true), v.ui)
    }

    @Test fun otherErrorIsFailedWithKeyNotText() {
        action = { throw IOException("boom secret-token") }
        val ui = vm().apply { refresh() }.ui
        assertEquals(UiState.Failed(Txt.ERROR_GENERIC), ui)
    }

    @Test fun signedOutAndNoDestinationsGateTheFlow() {
        signedIn = false
        assertEquals(UiState.SignedOut, vm().apply { refresh() }.ui)
        signedIn = true; dests = 0
        assertEquals(UiState.NeedDestinations, vm().apply { refresh() }.ui)
    }

    @Test fun transferMapping() {
        val v = vm()
        v.onTransfer(TransferState.Running(7)); assertEquals(UiState.Transferring(7), v.ui)
        v.onTransfer(TransferState.PausedWifi); assertEquals(UiState.PausedWifi, v.ui)
        v.onTransfer(TransferState.PausedAuth); assertEquals(UiState.Expired, v.ui)
        v.onTransfer(TransferState.Done(9)); assertEquals(UiState.Finished(9, 2), v.ui)
        v.onTransfer(TransferState.Failed("IOException")); assertEquals(UiState.Failed(Txt.ERROR_TRANSFER), v.ui)
    }

    @Test fun needsAttentionIsResumableAndDistinctFromFailed() {
        val v = vm()
        v.onTransfer(TransferState.NeedsAttention(mapOf("nas" to emptyList())))
        assertEquals(UiState.NeedsAttention(listOf("nas")), v.ui)
        assertNotEquals(UiState.Failed(Txt.ERROR_TRANSFER), v.ui)
        v.resume()
        assertEquals(1, started)
        assertEquals(UiState.Transferring(0), v.ui)
    }

    @Test fun ctaStartsTransfer() {
        action = { ExportAction.Ready("job") }
        val v = vm().apply { refresh() }
        v.transferAll()
        assertEquals(1, started)
        assertEquals(UiState.Transferring(0), v.ui)
    }

    @Test fun uiStateHoldsNoFreeText() {
        // Txt is the only text channel: every enum entry maps to a resource key, never a literal.
        assertTrue(Txt.entries.all { it.key.matches(Regex("[a-z_]+")) })
    }

    @Test fun restoreReplaysOnlyNonTerminalStates() {
        val v = vm(); v.restore(TransferState.Running(3)); assertEquals(UiState.Transferring(3), v.ui)
        v.restore(TransferState.NeedsAttention(mapOf("nas" to emptyList()))); assertEquals(UiState.NeedsAttention(listOf("nas")), v.ui)
        action = { ExportAction.Ready("j") }
        v.restore(TransferState.Done(5)); assertEquals(UiState.Ready(), v.ui)   // terminal: refreshed, not pinned
        v.restore(TransferState.Failed("x")); assertEquals(UiState.Ready(), v.ui)
        v.restore(null); assertEquals(UiState.Ready(), v.ui)
    }
}
