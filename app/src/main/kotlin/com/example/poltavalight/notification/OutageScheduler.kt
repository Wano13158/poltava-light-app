package com.example.poltavalight.notification

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.poltavalight.data.PoltavaScheduleProvider
import com.example.poltavalight.data.PreferencesManager
import com.example.poltavalight.data.model.SlotStatus
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

object OutageScheduler {

    private const val TAG = "OutageScheduler"

    // Deterministic Request Code partitions based on slot index i (0..95)
    // Prevents PendingIntent collisions or sequential counter resets
    private const val CODE_OUTAGE_IMMINENT = 5000
    private const val CODE_OUTAGE_STARTED = 5100
    private const val CODE_RESTORE_IMMINENT = 5200
    private const val CODE_POWER_RESTORED = 5300
    private const val CODE_RANGE_MAX = 5500

    fun scheduleUpcomingAlarms(context: Context) {
        val prefs = PreferencesManager(context)
        val settings = prefs.notificationSettings
        val queue = prefs.selectedQueue

        if (!settings.enabled) {
            cancelAllAlarms(context)
            return
        }

        // Cancel previously registered alarms to eliminate obsolete / stale triggers
        cancelAllAlarms(context)

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        // Today and tomorrow schedules
        val today = LocalDate.now()
        val tomorrow = today.plusDays(1)
        val scheduleToday = PoltavaScheduleProvider.getScheduleForQueue(queue, today)
        val scheduleTomorrow = PoltavaScheduleProvider.getScheduleForQueue(queue, tomorrow)

        val combinedSlots = scheduleToday.halfHourSlots + scheduleTomorrow.halfHourSlots
        val now = LocalDateTime.now()

        // Scan combined 96 half-hour slots for transitions
        for (i in 1 until combinedSlots.size) {
            val prevStatus = combinedSlots[i - 1]
            val currentStatus = combinedSlots[i]

            val targetDay = if (i < 48) today else tomorrow
            val slotInDay = i % 48
            val targetHour = slotInDay / 2
            val targetMinute = (slotInDay % 2) * 30
            val transitionTime = LocalDateTime.of(targetDay, LocalTime.of(targetHour, targetMinute))
            val timeString = String.format("%02d:%02d", targetHour, targetMinute)

            // 1. Outage Begins: ON -> OFF (or ON -> MAYBE if yellow alerts not ignored)
            val isOutageStart = if (settings.ignoreYellowAlerts) {
                prevStatus == SlotStatus.ON && currentStatus == SlotStatus.OFF
            } else {
                prevStatus == SlotStatus.ON && currentStatus != SlotStatus.ON
            }
            if (isOutageStart) {
                // A) Advance warning before outage (e.g. 15, 30, 60 min before)
                val triggerTime = transitionTime.minusMinutes(settings.leadMinutes.toLong())
                if (triggerTime.isAfter(now)) {
                    val triggerMillis = triggerTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

                    setExactAlarm(
                        context = context,
                        alarmManager = alarmManager,
                        requestCode = CODE_OUTAGE_IMMINENT + i,
                        triggerMillis = triggerMillis,
                        type = OutageAlarmReceiver.TYPE_OUTAGE_IMMINENT,
                        queue = queue,
                        time = timeString,
                        leadMins = settings.leadMinutes,
                        targetDate = targetDay,
                        targetHour = targetHour,
                        targetMinute = targetMinute
                    )
                }

                // B) Exact moment when outage begins (e.g. at 16:00)
                if (settings.notifyAtOutageTime && transitionTime.isAfter(now)) {
                    val triggerMillis = transitionTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

                    setExactAlarm(
                        context = context,
                        alarmManager = alarmManager,
                        requestCode = CODE_OUTAGE_STARTED + i,
                        triggerMillis = triggerMillis,
                        type = OutageAlarmReceiver.TYPE_OUTAGE_STARTED,
                        queue = queue,
                        time = timeString,
                        leadMins = 0,
                        targetDate = targetDay,
                        targetHour = targetHour,
                        targetMinute = targetMinute
                    )
                }
            }

            // 2. Power Restored: previous was OFF, and now power returns (either guaranteed ON or buffer MAYBE)
            val isRestoredFromOff = prevStatus == SlotStatus.OFF && currentStatus != SlotStatus.OFF
            val isRestoredFromMaybe = prevStatus == SlotStatus.MAYBE && currentStatus == SlotStatus.ON && (i < 2 || combinedSlots[i - 2] != SlotStatus.OFF)

            if (isRestoredFromOff || isRestoredFromMaybe) {
                // A) Advance warning before power turns on (e.g. 30 min before restoration)
                if (settings.notifyBeforeRestore) {
                    val triggerTime = transitionTime.minusMinutes(settings.restoreLeadMinutes.toLong())
                    if (triggerTime.isAfter(now)) {
                        val triggerMillis = triggerTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

                        setExactAlarm(
                            context = context,
                            alarmManager = alarmManager,
                            requestCode = CODE_RESTORE_IMMINENT + i,
                            triggerMillis = triggerMillis,
                            type = OutageAlarmReceiver.TYPE_RESTORE_IMMINENT,
                            queue = queue,
                            time = timeString,
                            leadMins = settings.restoreLeadMinutes,
                            targetDate = targetDay,
                            targetHour = targetHour,
                            targetMinute = targetMinute
                        )
                    }
                }

                // B) Exact moment when power is restored (e.g. at 19:00)
                if (settings.notifyOnRestored && transitionTime.isAfter(now)) {
                    val triggerMillis = transitionTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

                    setExactAlarm(
                        context = context,
                        alarmManager = alarmManager,
                        requestCode = CODE_POWER_RESTORED + i,
                        triggerMillis = triggerMillis,
                        type = OutageAlarmReceiver.TYPE_POWER_RESTORED,
                        queue = queue,
                        time = timeString,
                        leadMins = 0,
                        targetDate = targetDay,
                        targetHour = targetHour,
                        targetMinute = targetMinute
                    )
                }
            }
        }
        Log.d(TAG, "Scheduled upcoming outage alarms for queue $queue")
    }

    private fun setExactAlarm(
        context: Context,
        alarmManager: AlarmManager,
        requestCode: Int,
        triggerMillis: Long,
        type: String,
        queue: String,
        time: String,
        leadMins: Int,
        targetDate: LocalDate,
        targetHour: Int,
        targetMinute: Int
    ) {
        val intent = Intent(context, OutageAlarmReceiver::class.java).apply {
            putExtra(OutageAlarmReceiver.EXTRA_TYPE, type)
            putExtra(OutageAlarmReceiver.EXTRA_QUEUE, queue)
            putExtra(OutageAlarmReceiver.EXTRA_TIME, time)
            putExtra(OutageAlarmReceiver.EXTRA_LEAD_MINS, leadMins)
            putExtra(OutageAlarmReceiver.EXTRA_TARGET_DATE_ISO, targetDate.toString())
            putExtra(OutageAlarmReceiver.EXTRA_TARGET_HOUR, targetHour)
            putExtra(OutageAlarmReceiver.EXTRA_TARGET_MINUTE, targetMinute)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerMillis,
                    pendingIntent
                )
            } else {
                alarmManager.setExact(
                    AlarmManager.RTC_WAKEUP,
                    triggerMillis,
                    pendingIntent
                )
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Cannot set exact alarm (permission missing?): ${e.message}")
            alarmManager.set(
                AlarmManager.RTC_WAKEUP,
                triggerMillis,
                pendingIntent
            )
        }
    }

    fun cancelAllAlarms(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        for (code in CODE_OUTAGE_IMMINENT until CODE_RANGE_MAX) {
            val intent = Intent(context, OutageAlarmReceiver::class.java)
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                code,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pendingIntent != null) {
                alarmManager.cancel(pendingIntent)
                pendingIntent.cancel()
            }
        }
        Log.d(TAG, "Cancelled all outage alarms")
    }

    fun triggerTestNotification(context: Context) {
        val prefs = PreferencesManager(context)
        NotificationHelper.showTestNotification(
            context = context,
            queue = prefs.selectedQueue,
            leadMinutes = prefs.notificationSettings.leadMinutes,
            restoreLeadMinutes = prefs.notificationSettings.restoreLeadMinutes
        )
    }
}
