package com.example.poltavalight.notification

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.poltavalight.MainActivity
import com.example.poltavalight.R

object NotificationHelper {

    const val CHANNEL_ID = "poltava_light_outage_channel"
    private const val CHANNEL_NAME = "Відключення світла Полтава"
    private const val CHANNEL_DESC = "Попередження про наближення відключення та відновлення електроенергії"

    const val NOTIFICATION_ID_WARNING = 1001
    const val NOTIFICATION_ID_OUTAGE_STARTED = 1002
    const val NOTIFICATION_ID_RESTORE_WARNING = 1003
    const val NOTIFICATION_ID_RESTORED = 1004
    const val NOTIFICATION_ID_TEST = 1005
    const val NOTIFICATION_ID_SCHEDULE_CHANGED = 1006

    fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val importance = NotificationManager.IMPORTANCE_HIGH
            val channel = NotificationChannel(CHANNEL_ID, CHANNEL_NAME, importance).apply {
                description = CHANNEL_DESC
                enableVibration(true)
                enableLights(true)
            }
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }

    fun showOutageWarningNotification(
        context: Context,
        queue: String,
        minutesRemaining: Int,
        outageTime: String
    ) {
        val title = "⚡ Скоро відключення світла!"
        val message = "Черга $queue: за $minutesRemaining хв (о $outageTime) світло буде вимкнено за графіком. Підготуйте павербанки та збережіть роботу!"

        showNotification(context, NOTIFICATION_ID_WARNING, title, message)
    }

    fun showOutageStartedNotification(
        context: Context,
        queue: String,
        outageTime: String
    ) {
        val title = "🔌 Світло вимкнено за графіком"
        val message = "Черга $queue: за графіком погодинних відключень електроенергію вимкнено (о $outageTime)."

        showNotification(context, NOTIFICATION_ID_OUTAGE_STARTED, title, message)
    }

    fun showRestoreWarningNotification(
        context: Context,
        queue: String,
        minutesRemaining: Int,
        restoreTime: String
    ) {
        val title = "💡 Скоро увімкнуть світло!"
        val message = "Черга $queue: за $minutesRemaining хв (о $restoreTime) заплановано відновлення електропостачання за графіком."

        showNotification(context, NOTIFICATION_ID_RESTORE_WARNING, title, message)
    }

    fun showPowerRestoredNotification(
        context: Context,
        queue: String,
        restoredTime: String
    ) {
        val title = "💡 Світло відновлено!"
        val message = "Черга $queue: за графіком електроенергію увімкнено о $restoredTime. Будь ласка, вмикайте потужні електроприлади поступово."

        showNotification(context, NOTIFICATION_ID_RESTORED, title, message)
    }

    fun showScheduleChangedNotification(
        context: Context,
        queue: String,
        updateTime: String,
        changeDetails: String? = null
    ) {
        val title = "⚡️ Змінився графік ПОЕ (Черга $queue)"
        val message = if (!changeDetails.isNullOrBlank()) {
            "Оновлено $updateTime:\n$changeDetails"
        } else {
            "Черга $queue: АТ «Полтаваобленерго» оновило графік відключень ($updateTime). Перегляньте актуальні години."
        }

        showNotification(context, NOTIFICATION_ID_SCHEDULE_CHANGED, title, message)
    }

    fun showTestNotification(
        context: Context,
        queue: String,
        leadMinutes: Int,
        restoreLeadMinutes: Int = 30
    ) {
        val title = "⚡ Тестове сповіщення: Світло Полтава"
        val message = "Сповіщення налаштовані! Попередження за $leadMinutes хв до вимкнення та за $restoreLeadMinutes хв до увімкнення світла (Черга $queue)."

        showNotification(context, NOTIFICATION_ID_TEST, title, message)
    }

    private fun showNotification(
        context: Context,
        notificationId: Int,
        title: String,
        message: String
    ) {
        createNotificationChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val defaultSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setSound(defaultSound)
            .setContentIntent(pendingIntent)
            .build()

        try {
            val manager = NotificationManagerCompat.from(context)
            manager.notify(notificationId, notification)
        } catch (e: SecurityException) {
            // Permission missing on Android 13+
            e.printStackTrace()
        }
    }
}
