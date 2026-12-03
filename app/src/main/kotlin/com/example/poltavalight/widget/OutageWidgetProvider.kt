package com.example.poltavalight.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.util.Log
import android.widget.RemoteViews
import com.example.poltavalight.MainActivity
import com.example.poltavalight.R
import com.example.poltavalight.data.PoltavaScheduleProvider
import com.example.poltavalight.data.PreferencesManager
import com.example.poltavalight.data.model.DaySchedule
import com.example.poltavalight.data.model.SlotStatus
import com.example.poltavalight.data.network.PoltavaOEDataFetcher
import com.example.poltavalight.notification.NotificationHelper
import com.example.poltavalight.notification.OutageScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class OutageWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId)
        }
        scheduleNextMinuteTick(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_REFRESH_WIDGET -> {
                refreshDataInBackground(context, force = true)
            }
            ACTION_TICK_1_MINUTE -> {
                refreshDataInBackground(context, force = false)
                scheduleNextMinuteTick(context)
            }
            AppWidgetManager.ACTION_APPWIDGET_UPDATE -> {
                scheduleNextMinuteTick(context)
            }
        }
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        scheduleNextMinuteTick(context)
        updateAllWidgets(context)
    }

    companion object {
        private const val TAG = "OutageWidgetProvider"
        const val ACTION_REFRESH_WIDGET = "com.example.poltavalight.widget.ACTION_REFRESH_WIDGET"
        const val ACTION_TICK_1_MINUTE = "com.example.poltavalight.widget.ACTION_TICK_1_MINUTE"
        private const val WIDGET_TICK_REQUEST_CODE = 8888

        @Volatile
        private var lastBackgroundFetchMs: Long = 0L

        fun updateAllWidgets(context: Context) {
            val appWidgetManager = AppWidgetManager.getInstance(context) ?: return
            val componentName = ComponentName(context, OutageWidgetProvider::class.java)
            val appWidgetIds = appWidgetManager.getAppWidgetIds(componentName)
            if (appWidgetIds != null && appWidgetIds.isNotEmpty()) {
                for (id in appWidgetIds) {
                    updateWidget(context, appWidgetManager, id)
                }
            }
        }

        private fun updateWidget(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
            val prefs = PreferencesManager(context)
            val queue = prefs.selectedQueue
            val savedQueue = prefs.savedQueues.firstOrNull { it.queue == queue }
            val queueDisplayName = if (savedQueue != null && savedQueue.label != "Основна" && savedQueue.label.isNotBlank()) {
                "${savedQueue.label} ($queue)"
            } else {
                "Черга $queue"
            }

            val today = LocalDate.now()
            val tomorrow = today.plusDays(1)
            if (!PoltavaScheduleProvider.hasDynamicScheduleForDate(today)) {
                prefs.loadScheduleForDate(today)?.let {
                    PoltavaScheduleProvider.setDynamicSchedulesForDate(today, it)
                }
            }
            if (!PoltavaScheduleProvider.hasDynamicScheduleForDate(tomorrow)) {
                prefs.loadScheduleForDate(tomorrow)?.let {
                    PoltavaScheduleProvider.setDynamicSchedulesForDate(tomorrow, it)
                }
            }
            val todayVolume = prefs.lastVolumeText
            val tomorrowVolume = prefs.getVolumeForDate(tomorrow)
            val todaySchedule = PoltavaScheduleProvider.getScheduleForQueue(queue, today, todayVolume)
            val tomorrowSchedule = PoltavaScheduleProvider.getScheduleForQueue(queue, tomorrow, tomorrowVolume)
            val now = LocalTime.now()
            val currentStatus = PoltavaScheduleProvider.calculateCurrentStatus(
                todaySchedule = todaySchedule,
                tomorrowSchedule = tomorrowSchedule,
                currentHour = now.hour,
                currentMinute = now.minute,
                currentSecond = now.second
            )

            val views = RemoteViews(context.packageName, R.layout.widget_outage)

            // Header Queue Label
            views.setTextViewText(R.id.widget_queue_text, queueDisplayName)

            // Status Text and Color
            val (statusText, statusColor) = when (currentStatus.status) {
                SlotStatus.ON -> "🟢 СВІТЛО Є" to Color.parseColor("#4ADE80")
                SlotStatus.OFF -> "🔴 СВІТЛА НЕМАЄ" to Color.parseColor("#EF4444")
                SlotStatus.MAYBE -> "🟡 МОЖЛИВЕ ВІДКЛЮЧЕННЯ" to Color.parseColor("#FACC15")
            }

            views.setTextViewText(R.id.widget_status_text, statusText)
            views.setTextColor(R.id.widget_status_text, statusColor)

            // Countdown timer
            views.setTextViewText(R.id.widget_timer_text, currentStatus.formattedClockCountdown)
            views.setTextColor(R.id.widget_timer_text, statusColor)

            // Subtitle
            val subtitle = when {
                currentStatus.status == SlotStatus.OFF && currentStatus.hasIntermediateMaybe ->
                    "💡 Увімкнення о ${currentStatus.nextChangeTimeFormatted} (далі можливе)"
                currentStatus.status == SlotStatus.OFF ->
                    "💡 Увімкнення о ${currentStatus.nextChangeTimeFormatted}"
                currentStatus.status == SlotStatus.ON && currentStatus.nextStatus == SlotStatus.MAYBE ->
                    "⚠️ Можливе відключення о ${currentStatus.nextChangeTimeFormatted}"
                currentStatus.status == SlotStatus.ON ->
                    "🔌 Відключення о ${currentStatus.nextChangeTimeFormatted}"
                else ->
                    "💡 Гарантоване світло о ${currentStatus.nextChangeTimeFormatted}"
            }
            views.setTextViewText(R.id.widget_subtitle_text, subtitle)

            // Day Info & Update time
            val ukLocale = Locale.forLanguageTag("uk-UA")
            val dayFormatter = DateTimeFormatter.ofPattern("d MMM", ukLocale)
            views.setTextViewText(R.id.widget_day_label, "Графік на сьогодні (${today.format(dayFormatter)}):")

            val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")
            views.setTextViewText(R.id.widget_update_time, "Оновлено: ${now.format(timeFormatter)}")

            // Generate and set the 24-hour visual schedule graphic bitmap
            try {
                val scheduleBitmap = renderScheduleBitmap(
                    context = context,
                    schedule = todaySchedule,
                    currentHour = now.hour,
                    colorblindMode = prefs.colorblindMode
                )
                views.setImageViewBitmap(R.id.widget_schedule_image, scheduleBitmap)
            } catch (e: Exception) {
                Log.e(TAG, "Error rendering widget schedule bitmap: ${e.message}")
            }

            // PendingIntent to launch App when clicking the widget root
            val appIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val appPendingIntent = PendingIntent.getActivity(
                context,
                0,
                appIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, appPendingIntent)

            // PendingIntent for refresh button
            val refreshIntent = Intent(context, OutageWidgetProvider::class.java).apply {
                action = ACTION_REFRESH_WIDGET
            }
            val refreshPendingIntent = PendingIntent.getBroadcast(
                context,
                appWidgetId,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_btn_refresh, refreshPendingIntent)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        private fun renderScheduleBitmap(
            context: Context,
            schedule: DaySchedule,
            currentHour: Int,
            colorblindMode: Boolean
        ): Bitmap {
            val width = 720
            val height = 312
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)

            val periods = listOf(
                "🌙 Ніч (00–06)" to (0..5),
                "🌅 Ранок (06–12)" to (6..11),
                "☀️ День (12–18)" to (12..17),
                "🌆 Вечір (18–24)" to (18..23)
            )

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#94A3B8")
                textSize = 15f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }

            val boxBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
            }

            val boxStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
            }

            val hourTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }

            val labelNowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                textSize = 10f
                color = Color.parseColor("#F5B700")
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }

            val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                textSize = 13f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }

            val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
            }

            val startX = 6f
            val availWidth = width - 12f
            val gapX = 6f
            val colCount = 6
            val boxWidth = (availWidth - (colCount - 1) * gapX) / colCount // ~113f
            val boxHeight = 48f
            val rowGap = 6f
            val titleHeight = 16f

            var currentY = 4f

            periods.forEach { (periodTitle, hourRange) ->
                // Draw Period Title
                canvas.drawText(periodTitle, startX + 2f, currentY + titleHeight - 2f, titlePaint)
                val boxesTop = currentY + titleHeight + 3f

                hourRange.forEachIndexed { colIndex, h ->
                    val boxLeft = startX + colIndex * (boxWidth + gapX)
                    val boxRight = boxLeft + boxWidth
                    val boxBottom = boxesTop + boxHeight
                    val rect = RectF(boxLeft, boxesTop, boxRight, boxBottom)

                    val s1 = schedule.halfHourSlots.getOrElse(h * 2) { SlotStatus.ON }
                    val s2 = schedule.halfHourSlots.getOrElse(h * 2 + 1) { SlotStatus.ON }
                    val isFullyOff = s1 == SlotStatus.OFF && s2 == SlotStatus.OFF
                    val isFullyOn = s1 == SlotStatus.ON && s2 == SlotStatus.ON
                    val isCurrent = (h == currentHour)

                    // Cell Background
                    val cellBg = when {
                        isFullyOff -> Color.parseColor("#2E1717")
                        isFullyOn -> Color.parseColor("#102619")
                        else -> Color.parseColor("#2C2210")
                    }
                    boxBgPaint.color = cellBg
                    canvas.drawRoundRect(rect, 8f, 8f, boxBgPaint)

                    // Cell Border
                    if (isCurrent) {
                        boxStrokePaint.color = Color.parseColor("#F5B700")
                        boxStrokePaint.strokeWidth = 3f
                    } else if (colorblindMode) {
                        boxStrokePaint.color = when {
                            isFullyOff -> Color.parseColor("#EF4444")
                            isFullyOn -> Color.parseColor("#10B981")
                            else -> Color.parseColor("#F59E0B")
                        }
                        boxStrokePaint.strokeWidth = 2f
                    } else {
                        boxStrokePaint.color = when {
                            isFullyOff -> Color.parseColor("#4D2020")
                            isFullyOn -> Color.parseColor("#193D26")
                            else -> Color.parseColor("#423214")
                        }
                        boxStrokePaint.strokeWidth = 1.2f
                    }
                    canvas.drawRoundRect(rect, 8f, 8f, boxStrokePaint)

                    // Content inside box
                    val centerX = (boxLeft + boxRight) / 2f
                    val hourStr = String.format(Locale.US, "%02d", h)

                    if (isCurrent && !colorblindMode) {
                        hourTextPaint.textSize = 19f
                        hourTextPaint.color = Color.parseColor("#F5B700")
                        canvas.drawText(hourStr, centerX, boxesTop + 22f, hourTextPaint)

                        canvas.drawText("ЗАРАЗ", centerX, boxesTop + 33f, labelNowPaint)
                    } else if (colorblindMode) {
                        hourTextPaint.textSize = 18f
                        hourTextPaint.color = if (isCurrent) Color.parseColor("#F5B700") else Color.parseColor("#F8FAFC")
                        canvas.drawText(hourStr, centerX, boxesTop + 20f, hourTextPaint)

                        val glyph = when {
                            isFullyOff -> "✕"
                            isFullyOn -> "✓"
                            else -> "?"
                        }
                        glyphPaint.color = when {
                            isFullyOff -> Color.parseColor("#EF4444")
                            isFullyOn -> Color.parseColor("#10B981")
                            else -> Color.parseColor("#F59E0B")
                        }
                        canvas.drawText(glyph, centerX, boxesTop + 34f, glyphPaint)
                    } else {
                        hourTextPaint.textSize = 21f
                        hourTextPaint.color = Color.parseColor("#F8FAFC")
                        canvas.drawText(hourStr, centerX, boxesTop + 28f, hourTextPaint)
                    }

                    // Dual segment pill at bottom of box
                    val pillMargin = 8f
                    val pillH = 4f
                    val pillTop = boxBottom - 8f
                    val pillBottom = pillTop + pillH
                    val pLeft = boxLeft + pillMargin
                    val pRight = boxRight - pillMargin
                    val pMid = (pLeft + pRight) / 2f

                    // Left half slot
                    pillPaint.color = when (s1) {
                        SlotStatus.ON -> Color.parseColor("#10B981")
                        SlotStatus.OFF -> Color.parseColor("#EF4444")
                        SlotStatus.MAYBE -> Color.parseColor("#F59E0B")
                    }
                    canvas.drawRoundRect(RectF(pLeft, pillTop, pMid - 1f, pillBottom), 2f, 2f, pillPaint)

                    // Right half slot
                    pillPaint.color = when (s2) {
                        SlotStatus.ON -> Color.parseColor("#10B981")
                        SlotStatus.OFF -> Color.parseColor("#EF4444")
                        SlotStatus.MAYBE -> Color.parseColor("#F59E0B")
                    }
                    canvas.drawRoundRect(RectF(pMid + 1f, pillTop, pRight, pillBottom), 2f, 2f, pillPaint)
                }

                currentY += titleHeight + 3f + boxHeight + rowGap
            }

            return bitmap
        }

        fun refreshDataInBackground(context: Context, force: Boolean = false) {
            val prefs = PreferencesManager(context)
            val nowMs = System.currentTimeMillis()

            // 1. Immediately update UI of widgets so countdown and current hour advance
            updateAllWidgets(context)

            // 2. Fetch fresh official POE schedule from network in background every 1 minute
            if (force || nowMs - lastBackgroundFetchMs >= 60_000L) {
                lastBackgroundFetchMs = nowMs
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val queue = prefs.selectedQueue
                        val today = LocalDate.now()
                        val tomorrow = today.plusDays(1)

                        val todayDeferred = async { PoltavaOEDataFetcher.fetchOfficialGpv(today) }
                        val tomorrowDeferred = async { PoltavaOEDataFetcher.fetchOfficialGpv(tomorrow) }

                        val todayResult = todayDeferred.await()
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
                                        context = context,
                                        queue = queue,
                                        updateTime = todayResult.oblenergoUpdate ?: "Сьогодні",
                                        changeDetails = todaySave.activeQueueDiff?.summaryText
                                    )
                                }
                            }
                        }

                        val tomorrowResult = tomorrowDeferred.await()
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
                                        context = context,
                                        queue = queue,
                                        updateTime = tomorrowResult.oblenergoUpdate ?: "На завтра",
                                        changeDetails = tomorrowSave.activeQueueDiff?.summaryText
                                    )
                                }
                            }
                        }

                        // Re-arm alarms and update widgets on main thread
                        withContext(Dispatchers.Main) {
                            OutageScheduler.scheduleUpcomingAlarms(context)
                            updateAllWidgets(context)
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Background refresh error: ${e.message}")
                    }
                }
            }
        }

        fun scheduleNextMinuteTick(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(context, OutageWidgetProvider::class.java).apply {
                action = ACTION_TICK_1_MINUTE
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                WIDGET_TICK_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val triggerAtMillis = System.currentTimeMillis() + 60_000L

            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        triggerAtMillis,
                        pendingIntent
                    )
                } else {
                    alarmManager.setExact(
                        AlarmManager.RTC_WAKEUP,
                        triggerAtMillis,
                        pendingIntent
                    )
                }
            } catch (e: Exception) {
                alarmManager.set(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            }
        }
    }
}
