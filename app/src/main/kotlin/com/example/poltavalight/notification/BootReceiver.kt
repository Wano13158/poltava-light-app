package com.example.poltavalight.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.poltavalight.widget.OutageWidgetProvider

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            OutageScheduler.scheduleUpcomingAlarms(context)
            OutageWidgetProvider.scheduleNextMinuteTick(context)
            OutageWidgetProvider.updateAllWidgets(context)
        }
    }
}
