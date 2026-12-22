package com.liam.takeout.app.transfer

import android.content.Context
import androidx.work.*

/** Wi-Fi-only (re)scheduler: survives reboot, hands off to the foreground service. */
class TransferWorker(c: Context, p: WorkerParameters) : Worker(c, p) {
    override fun doWork(): Result {
        TransferService.start(applicationContext)
        return Result.success()
    }

    companion object {
        fun schedule(c: Context) = WorkManager.getInstance(c).enqueueUniqueWork(
            "transfer", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<TransferWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()).build())
    }
}
