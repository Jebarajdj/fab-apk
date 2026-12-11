package com.fabclaimer.android.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.fabclaimer.android.FabClaimerApp
import java.util.concurrent.TimeUnit

class AutoSweepWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as FabClaimerApp
        app.prefs.setLastAutoSweepAt(System.currentTimeMillis())

        val promoClaimed = app.claimEngine.runAutoPromosSweep()
        val sniperClaimed = app.claimEngine.runSniperSweep()
        val total = promoClaimed + sniperClaimed

        if (total > 0) {
            postNotification("Claimed $total new free Fab asset(s) in background.")
        }
        return Result.success()
    }

    private fun postNotification(text: String) {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "fab_auto_sweep"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(channelId, "Fab Auto Sweep", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val notif = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Fab Auto Claimer")
            .setContentText(text)
            .setAutoCancel(true)
            .build()
        nm.notify(1001, notif)
    }
}

object AutoSweepScheduler {
    private const val WORK_NAME = "FAB_AUTO_SWEEP_4H"

    fun schedule(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<AutoSweepWorker>(4, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }
}
