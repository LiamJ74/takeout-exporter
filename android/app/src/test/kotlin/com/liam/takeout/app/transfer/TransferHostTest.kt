package com.liam.takeout.app.transfer

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TransferHostTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    @Before fun clean() { TransferHost.engineFactory = null; TransferHost.observer = null } // Robolectric boots App, which installs the real wiring
    @After fun reset() = clean()

    @Test fun observerSeesErrorPathStateToo() {
        val obs = mutableListOf<TransferState>()
        TransferHost.observer = { obs += it }
        TransferHost.engineFactory = { _, _ -> throw IOException("HTTP 403 for x") }
        run()
        assertEquals(listOf<TransferState>(TransferState.PausedAuth), obs)
    }

    private fun run(): Pair<TransferState, List<TransferState>> {
        val seen = mutableListOf<TransferState>()
        return TransferHost.run(ctx) { seen += it } to seen
    }

    @Test fun notConfiguredEmitsFailed() {
        val (r, seen) = run()
        assertEquals(TransferState.Failed("not configured"), r)
        assertEquals(listOf(r), seen)
    }

    @Test fun factoryAuthErrorEmitsPausedAuth() {
        TransferHost.engineFactory = { _, _ -> throw IOException("HTTP 401 for x") }
        val (r, seen) = run()
        assertEquals(TransferState.PausedAuth, r)
        assertEquals(listOf(r), seen)
    }

    @Test fun factoryOtherErrorEmitsFailed() {
        TransferHost.engineFactory = { _, _ -> throw IllegalStateException("x") }
        val (r, seen) = run()
        assertEquals(TransferState.Failed("IllegalStateException"), r)
        assertEquals(listOf(r), seen)
    }
}
