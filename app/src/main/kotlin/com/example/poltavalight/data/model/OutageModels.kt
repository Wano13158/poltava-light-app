package com.example.poltavalight.data.model

import androidx.compose.ui.graphics.Color
import com.example.poltavalight.ui.theme.StatusLightMaybe
import com.example.poltavalight.ui.theme.StatusLightOff
import com.example.poltavalight.ui.theme.StatusLightOn

enum class SlotStatus(
    val title: String,
    val shortTitle: String,
    val description: String,
    val color: Color
) {
    ON(
        title = "Світло є",
        shortTitle = "Є світло",
        description = "Електропостачання забезпечено",
        color = StatusLightOn
    ),
    OFF(
        title = "Світла немає",
        shortTitle = "Відключення",
        description = "Планове відключення світла",
        color = StatusLightOff
    ),
    MAYBE(
        title = "Можливе відключення",
        shortTitle = "Можливо",
        description = "При дефіциті потужності",
        color = StatusLightMaybe
    )
}

data class TimeInterval(
    val startHour: Int,
    val startMinute: Int,
    val endHour: Int,
    val endMinute: Int,
    val status: SlotStatus,
    val detailNote: String? = null
) {
    constructor(startHour: Int, endHour: Int, status: SlotStatus) :
        this(startHour, 0, endHour, 0, status, null)

    val timeRangeText: String
        get() {
            val endStr = if (endHour == 24 && endMinute == 0) "00:00" else String.format("%02d:%02d", endHour, endMinute)
            return String.format("%02d:%02d – %s", startHour, startMinute, endStr)
        }

    val durationMinutes: Int
        get() = ((endHour * 60 + endMinute) - (startHour * 60 + startMinute)).coerceAtLeast(0)

    val durationText: String
        get() {
            val h = durationMinutes / 60
            val m = durationMinutes % 60
            return when {
                h > 0 && m > 0 -> "$h год $m хв"
                h > 0 -> "$h год"
                else -> "$m хв"
            }
        }
}

data class DaySchedule(
    val dateIso: String,
    val displayTitle: String,
    val halfHourSlots: List<SlotStatus>, // Exact 48 slots (0..47, 30 mins each)
    val officialCardIntervals: List<String> = emptyList(), // Exact card hours from Mozambique Media / POE
    val notes: String = "",
    val volumeText: String = "ГПВ у звичайному режимі"
) {
    // 24-hour compatibility property
    val hourlySlots: List<SlotStatus>
        get() = (0..23).map { halfHourSlots.getOrElse(it * 2) { SlotStatus.ON } }

    val totalOnHours: Double
        get() = halfHourSlots.count { it == SlotStatus.ON } * 0.5

    val totalOffHours: Double
        get() = halfHourSlots.count { it == SlotStatus.OFF } * 0.5

    val totalMaybeHours: Double
        get() = halfHourSlots.count { it == SlotStatus.MAYBE } * 0.5

    fun getOutageWindows(): List<OutageWindow> {
        if (halfHourSlots.isEmpty()) return emptyList()
        val windows = mutableListOf<OutageWindow>()
        var i = 0
        val n = halfHourSlots.size
        while (i < n) {
            val status = halfHourSlots[i]
            if (status == SlotStatus.ON) {
                i++
                continue
            }

            val startSlot = i
            if (status == SlotStatus.OFF) {
                // Collect consecutive OFF slots (guaranteed outage)
                while (i < n && halfHourSlots[i] == SlotStatus.OFF) {
                    i++
                }
                val offEndSlot = i

                // Check if immediately followed by MAYBE slots (yellow buffer zone)
                val maybeStartSlot = i
                while (i < n && halfHourSlots[i] == SlotStatus.MAYBE) {
                    i++
                }
                val maybeEndSlot = if (i > maybeStartSlot) i else null

                val sHour = startSlot / 2
                val sMin = (startSlot % 2) * 30
                val eHour = offEndSlot / 2
                val eMin = (offEndSlot % 2) * 30
                val durMins = (offEndSlot - startSlot) * 30

                val mHour = maybeEndSlot?.let { it / 2 }
                val mMin = maybeEndSlot?.let { (it % 2) * 30 }

                windows.add(
                    OutageWindow(
                        startHour = sHour,
                        startMinute = sMin,
                        endHour = eHour,
                        endMinute = eMin,
                        totalMinutes = durMins,
                        isPurelyMaybe = false,
                        maybeEndHour = mHour,
                        maybeEndMinute = mMin,
                        guaranteedEndHour = eHour,
                        guaranteedEndMinute = eMin
                    )
                )
            } else if (status == SlotStatus.MAYBE) {
                // Standalone MAYBE period (not preceded by OFF)
                while (i < n && halfHourSlots[i] == SlotStatus.MAYBE) {
                    i++
                }
                val sHour = startSlot / 2
                val sMin = (startSlot % 2) * 30
                val eHour = i / 2
                val eMin = (i % 2) * 30
                val durMins = (i - startSlot) * 30

                windows.add(
                    OutageWindow(
                        startHour = sHour,
                        startMinute = sMin,
                        endHour = eHour,
                        endMinute = eMin,
                        totalMinutes = durMins,
                        isPurelyMaybe = true,
                        maybeEndHour = null,
                        maybeEndMinute = null,
                        guaranteedEndHour = null,
                        guaranteedEndMinute = null
                    )
                )
            }
        }
        return windows
    }

    fun getIntervals(): List<TimeInterval> {
        if (halfHourSlots.isEmpty()) return emptyList()
        val list = mutableListOf<TimeInterval>()
        var currentStatus = halfHourSlots[0]
        var startSlot = 0

        for (slot in 1 until halfHourSlots.size) {
            if (halfHourSlots[slot] != currentStatus) {
                val startHour = startSlot / 2
                val startMinute = (startSlot % 2) * 30
                val endHour = slot / 2
                val endMinute = (slot % 2) * 30
                list.add(TimeInterval(startHour, startMinute, endHour, endMinute, currentStatus))
                currentStatus = halfHourSlots[slot]
                startSlot = slot
            }
        }
        val startHour = startSlot / 2
        val startMinute = (startSlot % 2) * 30
        val endHour = halfHourSlots.size / 2
        val endMinute = (halfHourSlots.size % 2) * 30
        list.add(TimeInterval(startHour, startMinute, endHour, endMinute, currentStatus))
        return list
    }
}

data class OutageWindow(
    val startHour: Int,
    val startMinute: Int,
    val endHour: Int,
    val endMinute: Int,
    val totalMinutes: Int,
    val isPurelyMaybe: Boolean = false,
    val maybeEndHour: Int? = null,
    val maybeEndMinute: Int? = null,
    val guaranteedEndHour: Int? = null,
    val guaranteedEndMinute: Int? = null
) {
    val timeRangeText: String
        get() {
            val endStr = if (endHour == 24) "24:00" else String.format(java.util.Locale.US, "%02d:%02d", endHour, endMinute)
            return String.format(java.util.Locale.US, "%02d:%02d – %s", startHour, startMinute, endStr)
        }

    val durationText: String
        get() {
            val h = totalMinutes / 60
            val m = totalMinutes % 60
            return when {
                m == 0 -> "$h год"
                h == 0 -> "$m хв"
                m == 30 -> "$h.5 год"
                else -> "$h год $m хв"
            }
        }

    val restoreTimeText: String
        get() = if (endHour == 24) "00:00" else String.format(java.util.Locale.US, "%02d:%02d", endHour, endMinute)

    val detailsText: String
        get() {
            return when {
                isPurelyMaybe -> "🟡 Жовта зона: можливе відключення при дефіциті"
                maybeEndHour != null && maybeEndMinute != null && (maybeEndHour != endHour || maybeEndMinute != endMinute) -> {
                    val mEndStr = if (maybeEndHour == 24) "00:00" else String.format(java.util.Locale.US, "%02d:%02d", maybeEndHour, maybeEndMinute)
                    "💡 Увімкнення о $restoreTimeText • 🟡 Можливе до $mEndStr"
                }
                else -> "💡 Увімкнення о $restoreTimeText • Гарантоване світло"
            }
        }
}

data class CombinedScheduleItem(
    val isOutage: Boolean,
    val isMaybe: Boolean = false,
    val dayLabel: String, // "Сьогодні", "Завтра", "Ніч (перехід)"
    val dateDisplay: String,
    val startHour: Int,
    val startMinute: Int,
    val endHour: Int,
    val endMinute: Int,
    val durationMinutes: Int,
    val isCrossMidnight: Boolean = false,
    val isCurrentlyActive: Boolean = false,
    val isPast: Boolean = false
) {
    val durationText: String
        get() {
            val h = durationMinutes / 60
            val m = durationMinutes % 60
            return when {
                h > 0 && m > 0 -> "$h год $m хв"
                h > 0 -> "$h год"
                else -> "$m хв"
            }
        }

    val timeRangeText: String
        get() {
            val startFormatted = String.format(java.util.Locale.US, "%02d:%02d", startHour, startMinute)
            val endFormatted = if (endHour == 24 && endMinute == 0) "00:00" else String.format(java.util.Locale.US, "%02d:%02d", endHour, endMinute)
            return "$startFormatted – $endFormatted"
        }
}

data class CurrentStatusInfo(
    val status: SlotStatus,
    val currentHour: Int,
    val currentMinute: Int,
    val nextChangeTimeFormatted: String,
    val minutesUntilNextChange: Long,
    val nextStatus: SlotStatus,
    val headline: String,
    val subline: String,
    val secondsRemaining: Long = minutesUntilNextChange * 60,
    val formattedClockCountdown: String = String.format("%02d:%02d:%02d", minutesUntilNextChange / 60, minutesUntilNextChange % 60, (minutesUntilNextChange * 60) % 60),
    val hasIntermediateMaybe: Boolean = false,
    val guaranteedLightTimeFormatted: String? = null
)

data class AddressRecord(
    val queue: String,
    val address: String
)

data class SavedQueue(
    val queue: String,
    val label: String
)

data class NotificationSettings(
    val enabled: Boolean = true,
    val leadMinutes: Int = 15,
    val notifyAtOutageTime: Boolean = true,
    val notifyBeforeRestore: Boolean = true,
    val restoreLeadMinutes: Int = 30,
    val notifyOnRestored: Boolean = true,
    val soundAndVibrate: Boolean = true,
    val ignoreYellowAlerts: Boolean = false,
    val notifyOnScheduleChange: Boolean = true,
    val colorblindMode: Boolean = false
)

data class ScheduleChangeSegment(
    val startSlot: Int,
    val endSlot: Int,
    val oldStatus: SlotStatus,
    val newStatus: SlotStatus
) {
    val timeRangeText: String
        get() {
            fun fmt(slot: Int): String {
                val h = slot / 2
                val m = (slot % 2) * 30
                return if (h == 24) "24:00" else String.format(java.util.Locale.US, "%02d:%02d", h, m)
            }
            return "${fmt(startSlot)} – ${fmt(endSlot)}"
        }

    val isWorse: Boolean
        get() = (oldStatus == SlotStatus.ON && newStatus != SlotStatus.ON) ||
                (oldStatus == SlotStatus.MAYBE && newStatus == SlotStatus.OFF)

    val isBetter: Boolean
        get() = (oldStatus != SlotStatus.ON && newStatus == SlotStatus.ON) ||
                (oldStatus == SlotStatus.OFF && newStatus == SlotStatus.MAYBE)
}

data class ScheduleDiffInfo(
    val dateIso: String,
    val queue: String,
    val previousSlots: List<SlotStatus>,
    val currentSlots: List<SlotStatus>,
    val changedAtLabel: String?,
    val segments: List<ScheduleChangeSegment>
) {
    val changedHourIndices: Set<Int>
        get() {
            val set = mutableSetOf<Int>()
            for (h in 0 until 24) {
                val i1 = h * 2
                val i2 = h * 2 + 1
                if (previousSlots.getOrNull(i1) != currentSlots.getOrNull(i1) ||
                    previousSlots.getOrNull(i2) != currentSlots.getOrNull(i2)
                ) {
                    set.add(h)
                }
            }
            return set
        }

    val summaryText: String
        get() {
            if (segments.isEmpty()) return ""
            val added = segments.filter { it.isWorse }.joinToString(", ") { it.timeRangeText }
            val removed = segments.filter { it.isBetter }.joinToString(", ") { it.timeRangeText }
            return buildString {
                if (added.isNotEmpty()) append("➕ Додано вимкнення: $added")
                if (added.isNotEmpty() && removed.isNotEmpty()) append("\n")
                if (removed.isNotEmpty()) append("✅ Повернули світло: $removed")
            }
        }
}
