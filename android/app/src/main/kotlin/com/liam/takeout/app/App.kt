package com.liam.takeout.app

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.webkit.CookieManager
import android.webkit.WebSettings
import androidx.room.Room
import com.liam.takeout.app.data.AppDatabase
import com.liam.takeout.app.data.RoomSentStore
import com.liam.takeout.app.data.SecretStore
import com.liam.takeout.app.data.toEntity
import com.liam.takeout.app.dest.DestConfig
import com.liam.takeout.app.dest.DestRepo
import com.liam.takeout.app.dest.TestResult
import com.liam.takeout.app.dest.buildDestination
import com.liam.takeout.app.dest.freshConfig
import com.liam.takeout.app.dest.testBuilt
import com.liam.takeout.app.google.TakeoutClient
import com.liam.takeout.app.google.UrlConnectionTransport
import com.liam.takeout.app.google.fetchTokensBlocking
import com.liam.takeout.app.google.hasSessionCookie
import com.liam.takeout.app.settings.Prefs
import com.liam.takeout.app.settings.allowTransfer
import com.liam.takeout.app.transfer.PauseReason
import com.liam.takeout.app.transfer.TransferEngine
import com.liam.takeout.app.transfer.TransferHost
import com.liam.takeout.app.transfer.TransferService
import com.liam.takeout.app.transfer.TransferState
import com.liam.takeout.app.transfer.TransferWorker
import com.liam.takeout.app.ui.AppViewModel
import com.liam.takeout.engine.Layout
import com.liam.takeout.google.takeoutHomeUrl
import java.io.File

class App : Application() {
    override fun onCreate() { super.onCreate(); Graph.init(this) }
}

/** Manual wiring root (process-scoped: the service and the UI share it). */
object Graph {
    private lateinit var app: Context
    private val db by lazy { Room.databaseBuilder(app, AppDatabase::class.java, "takeout.db").build() }
    private val secrets by lazy { SecretStore(app) }
    val dests by lazy { DestRepo(app, secrets) }
    val settings by lazy { com.liam.takeout.app.ui.AppSettings(Prefs(app)) }
    val history by lazy { com.liam.takeout.app.settings.History(app) }
    private val client by lazy {
        TakeoutClient(
            UrlConnectionTransport({ WebSettings.getDefaultUserAgent(app) }, { CookieManager.getInstance().getCookie(it) }),
        ) { fetchTokensBlocking(app) }
    }
    private val tmp by lazy { File(app.noBackupFilesDir, "takeout").apply { mkdirs() } }

    val vm by lazy {
        AppViewModel(
            isSignedIn = { hasSessionCookie(CookieManager.getInstance().getCookie(takeoutHomeUrl()).orEmpty()) },
            destCount = { dests.load().size },
            action = client::currentAction,
            create = client::create,
            startTransfer = { if (canTransferNow()) TransferService.start(app) else TransferWorker.schedule(app) },
            async = { Thread(it).start() },
        )
    }

    fun init(context: Context) {
        app = context.applicationContext
        TransferHost.observer = {
            last = it
            if (it is TransferState.Done) history.recordTransfer(it.sent, vm.exportBytes) // moved off the phone
            vm.onTransfer(it)
        }
        TransferHost.engineFactory = { ctx, onState ->
            val urls = client.partUrls()
            TransferEngine(
                partCount = urls.size,
                partFile = { File(tmp, "part-$it.tgz") },
                download = { i, f -> client.downloadPart(urls[i], f) },
                destinations = dests.load().map { buildDestination(ctx, it, secrets, tmp, dests::learnHostKey) },
                store = RoomSentStore(db.sentDao()),
                layout = Layout.YEAR_MONTH, // ponytail: fixed v1 layout, no picker yet
                tmpDir = tmp,
                saveState = { db.campaignDao().save(it.toEntity()) },
                signal = { if (canTransferNow()) null else PauseReason.WIFI }, // network policy + roaming guard
                onState = onState,
            )
        }
    }

    /** Last state seen by the service, replayed when the UI comes back. */
    @Volatile var last: TransferState? = null

    // testBuilt catches construction failures too (e.g. a bad kDrive drive id throws at build) — never crashes the Test thread.
    fun testDest(cfg: DestConfig): TestResult = testBuilt { buildDestination(app, freshConfig(dests.load(), cfg), secrets, tmp, dests::learnHostKey) }

    /** Current connection satisfies the user's network policy (Wi-Fi only vs mobile) and roaming guard. */
    fun canTransferNow(): Boolean {
        val cm = app.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        val unmetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        val roaming = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING)
        return allowTransfer(settings.network, settings.blockRoaming, unmetered, roaming)
    }
}
