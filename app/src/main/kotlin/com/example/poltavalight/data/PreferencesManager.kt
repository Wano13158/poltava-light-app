package com.example.poltavalight.data

import android.content.Context
import android.content.SharedPreferences
import com.example.poltavalight.data.model.DaySchedule
import com.example.poltavalight.data.model.NotificationSettings
import com.example.poltavalight.data.model.SavedQueue
import com.example.poltavalight.data.model.ScheduleChangeSegment
import com.example.poltavalight.data.model.ScheduleDiffInfo
import com.example.poltavalight.data.model.SlotStatus
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class ScheduleSaveResult(
    val accepted: Boolean,
    val didActiveQueueChange: Boolean,
    val shouldNotify: Boolean,
    val activeQueueDiff: ScheduleDiffInfo?
)

class PreferencesManager(context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences("poltava_light_prefs", Context.MODE_PRIVATE)

    var selectedQueue: String
        get() = prefs.getString(KEY_QUEUE, "1.1") ?: "1.1"
        set(value) = prefs.edit().putString(KEY_QUEUE, value).apply()

    var notificationSettings: NotificationSettings
        get() {
            return NotificationSettings(
                enabled = prefs.getBoolean(KEY_NOTIF_ENABLED, true),
                leadMinutes = prefs.getInt(KEY_NOTIF_LEAD_MINS, 15),
                notifyAtOutageTime = prefs.getBoolean(KEY_NOTIF_AT_OUTAGE, true),
                notifyBeforeRestore = prefs.getBoolean(KEY_NOTIF_BEFORE_RESTORE, true),
                restoreLeadMinutes = prefs.getInt(KEY_NOTIF_RESTORE_LEAD_MINS, 30),
                notifyOnRestored = prefs.getBoolean(KEY_NOTIF_ON_RESTORE, true),
                soundAndVibrate = prefs.getBoolean(KEY_NOTIF_SOUND, true),
                ignoreYellowAlerts = prefs.getBoolean(KEY_NOTIF_IGNORE_YELLOW, false),
                notifyOnScheduleChange = prefs.getBoolean(KEY_NOTIF_ON_CHANGE, true),
                colorblindMode = prefs.getBoolean(KEY_COLORBLIND_MODE, false)
            )
        }
        set(value) {
            prefs.edit()
                .putBoolean(KEY_NOTIF_ENABLED, value.enabled)
                .putInt(KEY_NOTIF_LEAD_MINS, value.leadMinutes)
                .putBoolean(KEY_NOTIF_AT_OUTAGE, value.notifyAtOutageTime)
                .putBoolean(KEY_NOTIF_BEFORE_RESTORE, value.notifyBeforeRestore)
                .putInt(KEY_NOTIF_RESTORE_LEAD_MINS, value.restoreLeadMinutes)
                .putBoolean(KEY_NOTIF_ON_RESTORE, value.notifyOnRestored)
                .putBoolean(KEY_NOTIF_SOUND, value.soundAndVibrate)
                .putBoolean(KEY_NOTIF_IGNORE_YELLOW, value.ignoreYellowAlerts)
                .putBoolean(KEY_NOTIF_ON_CHANGE, value.notifyOnScheduleChange)
                .putBoolean(KEY_COLORBLIND_MODE, value.colorblindMode)
                .apply()
        }

    var colorblindMode: Boolean
        get() = prefs.getBoolean(KEY_COLORBLIND_MODE, false)
        set(value) = prefs.edit().putBoolean(KEY_COLORBLIND_MODE, value).apply()

    var showTextSchedule: Boolean
        get() = prefs.getBoolean(KEY_SHOW_TEXT_SCHEDULE, false)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_TEXT_SCHEDULE, value).apply()

    var savedQueues: List<SavedQueue>
        get() {
            val raw = prefs.getString(KEY_SAVED_QUEUES, null)
            if (raw.isNullOrBlank()) {
                val current = selectedQueue
                return listOf(SavedQueue(current, "Основна"))
            }
            return raw.split(";").mapNotNull {
                val parts = it.split("|")
                if (parts.size >= 2) SavedQueue(parts[0], parts[1]) else null
            }.ifEmpty {
                listOf(SavedQueue(selectedQueue, "Основна"))
            }
        }
        set(value) {
            val serialized = value.joinToString(";") { "${it.queue}|${it.label}" }
            prefs.edit().putString(KEY_SAVED_QUEUES, serialized).apply()
        }

    fun addSavedQueue(queue: String, label: String) {
        val current = savedQueues.toMutableList()
        val existingIndex = current.indexOfFirst { it.queue == queue }
        if (existingIndex >= 0) {
            current[existingIndex] = SavedQueue(queue, label)
        } else {
            current.add(SavedQueue(queue, label))
        }
        savedQueues = current
    }

    fun removeSavedQueue(queue: String) {
        val current = savedQueues.filterNot { it.queue == queue }
        savedQueues = current.ifEmpty { listOf(SavedQueue(queue, "Основна")) }
    }

    var lastAnnouncementText: String
        get() = prefs.getString(KEY_LAST_ANNOUNCEMENT, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LAST_ANNOUNCEMENT, value).apply()

    var lastVolumeText: String?
        get() = prefs.getString(KEY_LAST_VOLUME, null)
        set(value) = prefs.edit().putString(KEY_LAST_VOLUME, value).apply()

    var lastUpdatedFormatted: String
        get() = prefs.getString(KEY_LAST_UPDATED, "Щойно") ?: "Щойно"
        set(value) = prefs.edit().putString(KEY_LAST_UPDATED, value).apply()

    var lastPoeUpdateTime: String?
        get() = prefs.getString(KEY_LAST_POE_UPDATE, null)
        set(value) = prefs.edit().putString(KEY_LAST_POE_UPDATE, value).apply()

    fun saveScheduleForDate(
        date: LocalDate,
        announcement: String?,
        volume: String?,
        schedules: Map<String, DaySchedule>,
        poeUpdate: String? = null,
        activeQueue: String? = selectedQueue,
        updateGlobalPoeTime: Boolean = false
    ): ScheduleSaveResult {
        synchronized(saveLock) {
            val existingPoeUpdate = prefs.getString("poe_upd_${date}", null)
            val existingEpoch = parsePoeEpoch(existingPoeUpdate)
            val incomingEpoch = parsePoeEpoch(poeUpdate)

            // Guard against stale CDN mirror temporarily downgrading a newer POE schedule
            if (existingEpoch > 0L && incomingEpoch in 1L until existingEpoch && schedules.isNotEmpty()) {
                val existingDiff = activeQueue?.let { getScheduleDiff(date, it) }
                return ScheduleSaveResult(
                    accepted = false,
                    didActiveQueueChange = false,
                    shouldNotify = false,
                    activeQueueDiff = existingDiff
                )
            }

            val editor = prefs.edit()
            if (announcement != null) {
                editor.putString("ann_${date}", announcement)
            }
            if (volume != null) {
                editor.putString("vol_${date}", volume)
            }
            if (poeUpdate != null) {
                editor.putString("poe_upd_${date}", poeUpdate)
                if (updateGlobalPoeTime) {
                    editor.putString(KEY_LAST_POE_UPDATE, poeUpdate)
                }
            }

            var didActiveQueueChange = false
            var shouldNotify = false
            val changeTimeLabel = poeUpdate ?: LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))

            for ((q, sched) in schedules) {
                val newSlotsStr = slotsToString(sched.halfHourSlots)
                val oldSlotsStr = prefs.getString("sched_${date}_${q}_slots", null)

                if (oldSlotsStr != null && oldSlotsStr.length == 48 && oldSlotsStr != newSlotsStr) {
                    editor.putString("prev_sched_${date}_${q}_slots", oldSlotsStr)
                    editor.putString("diff_time_${date}_${q}", changeTimeLabel)
                    editor.remove("diff_dismissed_${date}_${q}")

                    if (q == activeQueue) {
                        didActiveQueueChange = true
                        val notifSigKey = "last_notif_sig_${date}_${q}"
                        val newSig = "${date}_${q}_${newSlotsStr}"
                        val prevSig = prefs.getString(notifSigKey, null)
                        if (prevSig != newSig) {
                            editor.putString(notifSigKey, newSig)
                            shouldNotify = true
                        }
                    }
                }

                editor.putString("sched_${date}_${q}_slots", newSlotsStr)
                editor.putString("sched_${date}_${q}_cards", sched.officialCardIntervals.joinToString(","))
            }

            // Synchronous commit inside saveLock eliminates race conditions between Widget & ViewModel
            editor.commit()

            val activeDiff = activeQueue?.let { getScheduleDiff(date, it) }
            return ScheduleSaveResult(
                accepted = true,
                didActiveQueueChange = didActiveQueueChange,
                shouldNotify = shouldNotify,
                activeQueueDiff = activeDiff
            )
        }
    }

    fun getScheduleDiff(date: LocalDate, queue: String): ScheduleDiffInfo? {
        if (prefs.getBoolean("diff_dismissed_${date}_${queue}", false)) {
            return null
        }
        val currentStr = prefs.getString("sched_${date}_${queue}_slots", null) ?: return null
        val prevStr = prefs.getString("prev_sched_${date}_${queue}_slots", null) ?: return null
        if (currentStr.length != 48 || prevStr.length != 48 || currentStr == prevStr) {
            return null
        }
        val prevSlots = stringToSlots(prevStr)
        val currSlots = stringToSlots(currentStr)
        val changedAt = prefs.getString("diff_time_${date}_${queue}", null)
        return buildScheduleDiff(date.toString(), queue, prevSlots, currSlots, changedAt)
    }

    fun dismissScheduleDiff(date: LocalDate, queue: String) {
        prefs.edit().putBoolean("diff_dismissed_${date}_${queue}", true).apply()
    }

    private fun slotsToString(slots: List<SlotStatus>): String {
        return slots.joinToString("") {
            when (it) {
                SlotStatus.OFF -> "0"
                SlotStatus.MAYBE -> "M"
                SlotStatus.ON -> "1"
            }
        }
    }

    private fun stringToSlots(str: String): List<SlotStatus> {
        return str.map {
            when (it) {
                '0' -> SlotStatus.OFF
                'M' -> SlotStatus.MAYBE
                else -> SlotStatus.ON
            }
        }
    }

    private fun buildScheduleDiff(
        dateIso: String,
        queue: String,
        prevSlots: List<SlotStatus>,
        currSlots: List<SlotStatus>,
        changedAt: String?
    ): ScheduleDiffInfo {
        val segments = mutableListOf<ScheduleChangeSegment>()
        var i = 0
        while (i < 48) {
            val oldS = prevSlots[i]
            val newS = currSlots[i]
            if (oldS != newS) {
                var end = i + 1
                while (end < 48 && prevSlots[end] == oldS && currSlots[end] == newS) {
                    end++
                }
                segments.add(
                    ScheduleChangeSegment(
                        startSlot = i,
                        endSlot = end,
                        oldStatus = oldS,
                        newStatus = newS
                    )
                )
                i = end
            } else {
                i++
            }
        }
        return ScheduleDiffInfo(
            dateIso = dateIso,
            queue = queue,
            previousSlots = prevSlots,
            currentSlots = currSlots,
            changedAtLabel = changedAt,
            segments = segments
        )
    }

    private fun parsePoeEpoch(timestamp: String?): Long {
        if (timestamp.isNullOrBlank()) return 0L
        return try {
            val parts = timestamp.trim().split(" ")
            if (parts.size == 2) {
                val dParts = parts[0].split(".")
                val tParts = parts[1].split(":")
                LocalDateTime.of(
                    dParts[2].toInt(),
                    dParts[1].toInt(),
                    dParts[0].toInt(),
                    tParts[0].toInt(),
                    tParts[1].toInt()
                ).atZone(ZoneId.of("Europe/Kyiv")).toInstant().toEpochMilli()
            } else 0L
        } catch (e: Exception) {
            0L
        }
    }

    fun getVolumeForDate(date: LocalDate): String? {
        return prefs.getString("vol_${date}", null)
    }

    fun getAnnouncementForDate(date: LocalDate): String? {
        return prefs.getString("ann_${date}", null)
    }

    fun loadScheduleForDate(date: LocalDate): Map<String, DaySchedule>? {
        val ukLocale = Locale.forLanguageTag("uk-UA")
        val isToday = date == LocalDate.now()
        val isTomorrow = date == LocalDate.now().plusDays(1)
        val displayTitle = when {
            isToday -> "Сьогодні, ${date.format(DateTimeFormatter.ofPattern("d MMMM", ukLocale))}"
            isTomorrow -> "Завтра, ${date.format(DateTimeFormatter.ofPattern("d MMMM", ukLocale))}"
            else -> date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", ukLocale))
        }

        val volume = prefs.getString("vol_${date}", "ГПВ АТ «ПОЛТАВАОБЛЕНЕРГО»") ?: "ГПВ АТ «ПОЛТАВАОБЛЕНЕРГО»"
        val notes = "Офіційний графік погодинних відключень, завантажений з сервера АТ «Полтаваобленерго»."
        val map = mutableMapOf<String, DaySchedule>()

        for (q in PoltavaScheduleProvider.AVAILABLE_QUEUES) {
            val slotsStr = prefs.getString("sched_${date}_${q}_slots", null) ?: continue
            val cardsStr = prefs.getString("sched_${date}_${q}_cards", "") ?: ""
            if (slotsStr.length == 48) {
                val slots = slotsStr.map {
                    when (it) {
                        '0' -> SlotStatus.OFF
                        'M' -> SlotStatus.MAYBE
                        else -> SlotStatus.ON
                    }
                }
                val cards = if (cardsStr.isNotEmpty()) cardsStr.split(",") else emptyList()
                map[q] = DaySchedule(
                    dateIso = date.toString(),
                    displayTitle = displayTitle,
                    halfHourSlots = slots,
                    officialCardIntervals = cards,
                    notes = notes,
                    volumeText = volume
                )
            }
        }

        return if (map.isNotEmpty()) map else null
    }

    companion object {
        private val saveLock = Any()
        private const val KEY_QUEUE = "selected_queue"
        private const val KEY_NOTIF_ENABLED = "notif_enabled"
        private const val KEY_NOTIF_LEAD_MINS = "notif_lead_mins"
        private const val KEY_NOTIF_AT_OUTAGE = "notif_at_outage"
        private const val KEY_NOTIF_BEFORE_RESTORE = "notif_before_restore"
        private const val KEY_NOTIF_RESTORE_LEAD_MINS = "notif_restore_lead_mins"
        private const val KEY_NOTIF_ON_RESTORE = "notif_on_restore"
        private const val KEY_NOTIF_SOUND = "notif_sound"
        private const val KEY_LAST_ANNOUNCEMENT = "last_announcement"
        private const val KEY_LAST_VOLUME = "last_volume"
        private const val KEY_LAST_UPDATED = "last_updated"
        private const val KEY_LAST_POE_UPDATE = "last_poe_update"
        private const val KEY_NOTIF_IGNORE_YELLOW = "notif_ignore_yellow"
        private const val KEY_NOTIF_ON_CHANGE = "notif_on_change"
        private const val KEY_COLORBLIND_MODE = "colorblind_mode"
        private const val KEY_SHOW_TEXT_SCHEDULE = "show_text_schedule"
        private const val KEY_SAVED_QUEUES = "saved_queues"
    }
}
