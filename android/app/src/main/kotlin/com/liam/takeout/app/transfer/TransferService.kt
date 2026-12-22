package com.liam.takeout.app.transfer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import com.liam.takeout.app.R

/** Thin foreground shell (dataSync) over TransferEngine. */
class TransferService : Service() {
    private var worker: Thread? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.notif_channel_transfer), NotificationManager.IMPORTANCE_LOW))
        startForeground(ID, notif(getString(R.string.transfer_title)), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (worker?.isAlive != true) {
            worker = Thread {
                val end = TransferHost.run(applicationContext) { nm.notify(ID, notif(text(it))) }
                nm.notify(ID, notif(text(end)))
                stopForeground(STOP_FOREGROUND_DETACH)
                stopSelf()
            }.also { it.start() }
        }
        return START_STICKY
    }

    private fun text(s: TransferState) = when (s) {
        is TransferState.Running -> getString(R.string.transfer_progress, s.sent)
        TransferState.PausedWifi -> getString(R.string.transfer_paused_wifi)
        TransferState.PausedAuth -> getString(R.string.transfer_paused_auth)
        is TransferState.Done -> getString(R.string.transfer_progress, s.sent)
        is TransferState.NeedsAttention, is TransferState.Failed -> getString(R.string.transfer_title) // no detail: avoid leaking anything sensitive
    }

    private fun notif(text: String): Notification =
        Notification.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(getString(R.string.transfer_title)).setContentText(text).setOngoing(true).build()

    companion object {
        const val CHANNEL = "transfer"; const val ID = 1
        fun start(c: Context) = c.startForegroundService(Intent(c, TransferService::class.java))
    }
}
