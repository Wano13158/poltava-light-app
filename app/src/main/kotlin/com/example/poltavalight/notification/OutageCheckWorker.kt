package com.example.poltavalight.notification

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.poltavalight.data.PoltavaScheduleProvider
import com.example.poltavalight.data.PreferencesManager
import com.example.poltavalight.data.network.PoltavaOEDataFetcher
import com.example.poltavalight.widget.OutageWidgetProvider
import java.time.LocalDate

class OutageCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = PreferencesManager(applicationContext)
        val queue = prefs.selectedQueue
        val today = LocalDate.now()
        val tomorrow = today.plusDays(1)

        val todayResult = PoltavaOEDataFetcher.fetchOfficialGpv(today)
        if (todayResult != null && todayResult.schedules.isNotEmpty()) {
            val todaySave = prefs.saveScheduleForDate(
                date = today,
                announcement = todayResult.announcement,
                volume = todayResult.volume,
                schedules = todayResult.schedules,
                poeUpdate = todayResult.oblenergoUpdate,
                activeQueue = queue,
                updateGlobalPoeTime = true
            )
            if (todaySave.accepted) {
                PoltavaScheduleProvider.setDynamicSchedulesForDate(today, todayResult.schedules)
                if (todaySave.shouldNotify && prefs.notificationSettings.notifyOnScheduleChange) {
                    NotificationHelper.showScheduleChangedNotification(
                        context = applicationContext,
                        queue = queue,
                        updateTime = todayResult.oblenergoUpdate ?: "Сьогодні",
                        changeDetails = todaySave.activeQueueDiff?.summaryText
                    )
                }
            }
        } else {
            val result = PoltavaOEDataFetcher.fetchLatestAnnouncement()
            if (result.success && result.announcement != null) {
                prefs.lastAnnouncementText = result.announcement
            }
        }

        val tomorrowResult = PoltavaOEDataFetcher.fetchOfficialGpv(tomorrow)
        if (tomorrowResult != null && tomorrowResult.schedules.isNotEmpty()) {
            val tomorrowSave = prefs.saveScheduleForDate(
                date = tomorrow,
                announcement = tomorrowResult.announcement,
                volume = tomorrowResult.volume,
                schedules = tomorrowResult.schedules,
                poeUpdate = tomorrowResult.oblenergoUpdate,
                activeQueue = queue,
                updateGlobalPoeTime = false
            )
            if (tomorrowSave.accepted) {
                PoltavaScheduleProvider.setDynamicSchedulesForDate(tomorrow, tomorrowResult.schedules)
                if (tomorrowSave.shouldNotify && prefs.notificationSettings.notifyOnScheduleChange) {
                    NotificationHelper.showScheduleChangedNotification(
                        context = applicationContext,
                        queue = queue,
                        updateTime = tomorrowResult.oblenergoUpdate ?: "На завтра",
                        changeDetails = tomorrowSave.activeQueueDiff?.summaryText
                    )
                }
            }
        }

        // Reschedule alarms and refresh widgets
        OutageScheduler.scheduleUpcomingAlarms(applicationContext)
        OutageWidgetProvider.updateAllWidgets(applicationContext)
        return Result.success()
    }
}
