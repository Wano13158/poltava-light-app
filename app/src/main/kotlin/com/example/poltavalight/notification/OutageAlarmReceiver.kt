package com.example.poltavalight.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.poltavalight.data.PreferencesManager
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class OutageAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val type = intent.getStringExtra(EXTRA_TYPE) ?: return
        val prefs = PreferencesManager(context)
        val settings = prefs.notificationSettings

        if (!settings.enabled) {
            Log.d("OutageAlarmReceiver", "Notifications are disabled in settings")
            return
        }

        val queue = intent.getStringExtra(EXTRA_QUEUE) ?: prefs.selectedQueue
        val time = intent.getStringExtra(EXTRA_TIME) ?: ""
        val leadMins = intent.getIntExtra(EXTRA_LEAD_MINS, settings.leadMinutes)
        val targetDateIso = intent.getStringExtra(EXTRA_TARGET_DATE_ISO)
        val targetHour = intent.getIntExtra(EXTRA_TARGET_HOUR, -1)
        val targetMinute = intent.getIntExtra(EXTRA_TARGET_MINUTE, -1)

        val targetDateTime: LocalDateTime? = if (targetDateIso != null && targetHour >= 0 && targetMinute >= 0) {
            try {
                LocalDateTime.of(LocalDate.parse(targetDateIso), LocalTime.of(targetHour, targetMinute))
            } catch (e: Exception) {
                null
            }
        } else null

        val now = LocalDateTime.now()

        // Strict validation: Verify timing before showing ANY notification
        if (targetDateTime != null) {
            val minutesUntilTarget = java.time.Duration.between(now, targetDateTime).toMinutes()

            when (type) {
                TYPE_OUTAGE_IMMINENT -> {
                    // Must be within (leadMins + 10) in advance, and not in the past (> 5 min ago)
                    if (minutesUntilTarget > (leadMins + 10) || minutesUntilTarget < -5) {
                        Log.w("OutageAlarmReceiver", "Dropping invalid OUTAGE_IMMINENT: target is $time, $minutesUntilTarget mins remain (expected ~$leadMins)")
                        return
                    }
                    val effectiveMins = minutesUntilTarget.toInt().coerceIn(1, leadMins + 5)
                    NotificationHelper.showOutageWarningNotification(
                        context = context,
                        queue = queue,
                        minutesRemaining = effectiveMins,
                        outageTime = time
                    )
                }
                TYPE_OUTAGE_STARTED -> {
                    // Must be within 10 min of the outage start time
                    if (minutesUntilTarget > 10 || minutesUntilTarget < -20) {
                        Log.w("OutageAlarmReceiver", "Dropping invalid OUTAGE_STARTED: target is $time, diff is $minutesUntilTarget mins")
                        return
                    }
                    if (settings.notifyAtOutageTime) {
                        NotificationHelper.showOutageStartedNotification(
                            context = context,
                            queue = queue,
                            outageTime = time
                        )
                    }
                }
                TYPE_RESTORE_IMMINENT -> {
                    // Must be within (leadMins + 10) in advance, and not in the past (> 5 min ago)
                    if (minutesUntilTarget > (leadMins + 10) || minutesUntilTarget < -5) {
                        Log.w("OutageAlarmReceiver", "Dropping invalid RESTORE_IMMINENT: target is $time, $minutesUntilTarget mins remain (expected ~$leadMins)")
                        return
                    }
                    val effectiveMins = minutesUntilTarget.toInt().coerceIn(1, leadMins + 5)
                    if (settings.notifyBeforeRestore) {
                        NotificationHelper.showRestoreWarningNotification(
                            context = context,
                            queue = queue,
                            minutesRemaining = effectiveMins,
                            restoreTime = time
                        )
                    }
                }
                TYPE_POWER_RESTORED -> {
                    // Must be within 10 min of restoration time
                    if (minutesUntilTarget > 10 || minutesUntilTarget < -20) {
                        Log.w("OutageAlarmReceiver", "Dropping invalid POWER_RESTORED: target is $time, diff is $minutesUntilTarget mins")
                        return
                    }
                    if (settings.notifyOnRestored) {
                        NotificationHelper.showPowerRestoredNotification(
                            context = context,
                            queue = queue,
                            restoredTime = time
                        )
                    }
                }
                TYPE_TEST -> {
                    NotificationHelper.showTestNotification(
                        context = context,
                        queue = queue,
                        leadMinutes = leadMins,
                        restoreLeadMinutes = settings.restoreLeadMinutes
                    )
                }
            }
        } else {
            // Fallback for test or legacy intents without targetDateTime
            if (type == TYPE_TEST) {
                NotificationHelper.showTestNotification(
                    context = context,
                    queue = queue,
                    leadMinutes = leadMins,
                    restoreLeadMinutes = settings.restoreLeadMinutes
                )
            }
        }

        // Schedule next transitions
        OutageScheduler.scheduleUpcomingAlarms(context)
    }

    companion object {
        const val EXTRA_TYPE = "extra_type"
        const val EXTRA_QUEUE = "extra_queue"
        const val EXTRA_TIME = "extra_time"
        const val EXTRA_LEAD_MINS = "extra_lead_mins"
        const val EXTRA_TARGET_DATE_ISO = "extra_target_date_iso"
        const val EXTRA_TARGET_HOUR = "extra_target_hour"
        const val EXTRA_TARGET_MINUTE = "extra_target_minute"

        const val TYPE_OUTAGE_IMMINENT = "type_outage_imminent"
        const val TYPE_OUTAGE_STARTED = "type_outage_started"
        const val TYPE_RESTORE_IMMINENT = "type_restore_imminent"
        const val TYPE_POWER_RESTORED = "type_power_restored"
        const val TYPE_TEST = "type_test"
    }
}
