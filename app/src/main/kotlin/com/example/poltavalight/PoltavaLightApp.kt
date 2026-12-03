package com.example.poltavalight

import android.app.Application
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.poltavalight.notification.NotificationHelper
import com.example.poltavalight.notification.OutageCheckWorker
import com.example.poltavalight.notification.OutageScheduler
import com.example.poltavalight.widget.OutageWidgetProvider
import java.util.concurrent.TimeUnit

class PoltavaLightApp : Application() {

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.createNotificationChannel(this)
        OutageScheduler.scheduleUpcomingAlarms(this)
        OutageWidgetProvider.scheduleNextMinuteTick(this)
        setupBackgroundSync()
    }

    private fun setupBackgroundSync() {
        val syncRequest = PeriodicWorkRequestBuilder<OutageCheckWorker>(3, TimeUnit.HOURS)
            .build()

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "PoltavaLightSyncWork",
            ExistingPeriodicWorkPolicy.KEEP,
            syncRequest
        )
    }
}
