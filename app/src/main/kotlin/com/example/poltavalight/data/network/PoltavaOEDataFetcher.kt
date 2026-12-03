package com.example.poltavalight.data.network

import android.util.Log
import com.example.poltavalight.data.model.DaySchedule
import com.example.poltavalight.data.model.SlotStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

data class FetchResult(
    val success: Boolean,
    val announcement: String?,
    val volumeSummary: String?,
    val isFresh: Boolean
)

data class OfficialGpvResponse(
    val date: LocalDate,
    val announcement: String?,
    val volume: String?,
    val schedules: Map<String, DaySchedule>,
    val oblenergoUpdate: String? = null
)

data class LiveAlertInfo(
    val queue: String,
    val messageText: String,
    val isOutageAlert: Boolean,
    val nextChangeTimeFormatted: String?,
    val scheduleImageUrl: String?
)

object PoltavaOEDataFetcher {

    private const val TAG = "PoltavaOEFetcher"
    private const val POE_API_URL = "https://www.poe.pl.ua/customs/newgpv-info.php"
    private const val OE_OUTAGE_DATA_JSON_URL = "https://raw.githubusercontent.com/yaroslav2901/OE_OUTAGE_DATA/main/data/Poltavaoblenergo.json"
    private const val OE_OUTAGE_IMAGE_BASE_URL = "https://raw.githubusercontent.com/yaroslav2901/OE_OUTAGE_DATA/main/images/Poltavaoblenergo/"
    private const val TELEGRAM_CHANNEL_URL = "https://t.me/s/poltavaOE"

    val AVAILABLE_QUEUES = listOf(
        "1.1", "1.2",
        "2.1", "2.2",
        "3.1", "3.2",
        "4.1", "4.2",
        "5.1", "5.2",
        "6.1", "6.2"
    )

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    /**
     * Map subqueue (e.g. "3.1" or "3.2") to its dedicated Telegram channel name
     */
    fun getChannelForQueue(queue: String): String {
        val main = queue.substringBefore(".").trim()
        val sub = queue.substringAfter(".", "1").trim()
        return if (sub == "2") {
            "mo3ambik_gpv_${main}_2"
        } else {
            "mo3ambik_gpv_$main"
        }
    }

    fun getQueueImageUrl(queue: String): String {
        val clean = queue.replace(".", "-")
        return "${OE_OUTAGE_IMAGE_BASE_URL}gpv-$clean-emergency.png"
    }

    fun getQueueScheduleImageUrl(queue: String): String = getQueueImageUrl(queue)

    fun getAllTodayImageUrl(): String = "${OE_OUTAGE_IMAGE_BASE_URL}gpv-all-today.png"
    fun getAllTomorrowImageUrl(): String = "${OE_OUTAGE_IMAGE_BASE_URL}gpv-all-tomorrow.png"

    fun getAllQueuesTodayImageUrl(): String = getAllTodayImageUrl()
    fun getAllQueuesTomorrowImageUrl(): String = getAllTomorrowImageUrl()

    fun getOfficialImageUrlForQueue(queue: String): String = getQueueImageUrl(queue)

    fun getAllQueuesImageUrl(isTomorrow: Boolean): String {
        return if (isTomorrow) getAllTomorrowImageUrl() else getAllTodayImageUrl()
    }

    /**
     * Fetch 100% official GPV schedule table with dual-source fallback:
     * 1. Direct Poltavaoblenergo server endpoint (instant real-time updates)
     * 2. High-availability OE_OUTAGE_DATA CDN mirror
     * Runs both concurrently and automatically selects the freshest version by timestamp!
     */
    suspend fun fetchOfficialGpv(date: LocalDate): OfficialGpvResponse? = withContext(Dispatchers.IO) {
        val poeDeferred = async { fetchFromPoeServer(date) }
        val mirrorDeferred = async { fetchFromOeOutageData(date) }

        val poeResp = poeDeferred.await()
        val mirrorResp = mirrorDeferred.await()

        val poeEpoch = parseTimestampToEpoch(poeResp?.oblenergoUpdate)
        val mirrorEpoch = parseTimestampToEpoch(mirrorResp?.oblenergoUpdate)

        val chosen = when {
            poeResp != null && mirrorResp != null -> {
                if (poeEpoch >= mirrorEpoch && poeResp.schedules.isNotEmpty()) {
                    Log.i(TAG, "Selected direct POE server schedule (update: ${poeResp.oblenergoUpdate} >= mirror: ${mirrorResp.oblenergoUpdate})")
                    poeResp
                } else if (mirrorResp.schedules.isNotEmpty()) {
                    Log.i(TAG, "Selected mirror schedule (update: ${mirrorResp.oblenergoUpdate} > poe: ${poeResp.oblenergoUpdate})")
                    mirrorResp
                } else {
                    poeResp
                }
            }
            poeResp != null && poeResp.schedules.isNotEmpty() -> {
                Log.i(TAG, "Selected direct POE server schedule (mirror unavailable)")
                poeResp
            }
            mirrorResp != null && mirrorResp.schedules.isNotEmpty() -> {
                Log.i(TAG, "Selected mirror schedule (POE server unavailable)")
                mirrorResp
            }
            else -> null
        }

        chosen
    }

    private fun parseTimestampToEpoch(timestamp: String?): Long {
        if (timestamp.isNullOrBlank()) return 0L
        return try {
            val parts = timestamp.trim().split(" ")
            if (parts.size == 2) {
                val dParts = parts[0].split(".")
                val tParts = parts[1].split(":")
                val day = dParts[0].toInt()
                val month = dParts[1].toInt()
                val year = dParts[2].toInt()
                val hour = tParts[0].toInt()
                val min = tParts[1].toInt()
                java.time.LocalDateTime.of(year, month, day, hour, min)
                    .atZone(ZoneId.of("Europe/Kyiv"))
                    .toInstant()
                    .toEpochMilli()
            } else 0L
        } catch (e: Exception) {
            0L
        }
    }

    private fun normalizePoeDate(raw: String): String {
        val trimmed = raw.trim()
        val monthMap = mapOf(
            "січня" to "01", "лютого" to "02", "березня" to "03", "квітня" to "04",
            "травня" to "05", "червня" to "06", "липня" to "07", "серпня" to "08",
            "вересня" to "09", "жовтня" to "10", "листопада" to "11", "грудня" to "12"
        )
        val match = Regex("""(\d{1,2})\s+([а-яА-Яіїєґ]+)\s+(\d{4})\s+(\d{1,2}:\d{2})""").find(trimmed)
        if (match != null) {
            val (d, mName, y, time) = match.destructured
            val m = monthMap[mName.lowercase()] ?: "01"
            val day = d.padStart(2, '0')
            return "$day.$m.$y $time"
        }
        return trimmed
    }

    private suspend fun fetchFromPoeServer(date: LocalDate): OfficialGpvResponse? = withContext(Dispatchers.IO) {
        try {
            val dateFormatted = date.format(DateTimeFormatter.ofPattern("dd-MM-yyyy"))
            val jsonPayload = """{"date_in":"$dateFormatted"}"""

            val formBody = FormBody.Builder()
                .add("seldate", jsonPayload)
                .build()

            val request = Request.Builder()
                .url(POE_API_URL)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Cache-Control", "no-cache, no-store")
                .header("Pragma", "no-cache")
                .post(formBody)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "POE API HTTP error: ${response.code}")
                    return@withContext null
                }

                val html = response.body?.string().orEmpty()
                if (html.isEmpty() || !html.contains("gpv-table") && !html.contains("gpv-c")) {
                    Log.w(TAG, "Empty or non-GPV response for date $dateFormatted")
                    return@withContext null
                }

                return@withContext parsePoeHtmlResponse(html, date)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching official POE GPV for $date: ${e.message}")
            null
        }
    }

    suspend fun fetchFromOeOutageData(date: LocalDate): OfficialGpvResponse? = withContext(Dispatchers.IO) {
        try {
            val urlWithBuster = "$OE_OUTAGE_DATA_JSON_URL?t=${System.currentTimeMillis()}"
            val request = Request.Builder()
                .url(urlWithBuster)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14)")
                .header("Accept", "application/json")
                .header("Cache-Control", "no-cache, no-store")
                .header("Pragma", "no-cache")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val bodyStr = response.body?.string().orEmpty()
                if (bodyStr.isEmpty()) return@withContext null

                val json = JSONObject(bodyStr)
                val fact = json.optJSONObject("fact") ?: return@withContext null
                val factData = fact.optJSONObject("data") ?: return@withContext null
                val updateTimestamp = fact.optString("update", "")

                val ukZone = ZoneId.of("Europe/Kyiv")
                val ukLocale = Locale.forLanguageTag("uk-UA")
                val isToday = date == LocalDate.now()
                val isTomorrow = date == LocalDate.now().plusDays(1)
                val displayTitle = when {
                    isToday -> "Сьогодні, ${date.format(DateTimeFormatter.ofPattern("d MMMM", ukLocale))}"
                    isTomorrow -> "Завтра, ${date.format(DateTimeFormatter.ofPattern("d MMMM", ukLocale))}"
                    else -> date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", ukLocale))
                }

                val keys = factData.keys()
                var matchingDayJson: JSONObject? = null
                while (keys.hasNext()) {
                    val tsStr = keys.next()
                    val ts = tsStr.toLongOrNull() ?: continue
                    val dt = Instant.ofEpochSecond(ts).atZone(ukZone).toLocalDate()
                    if (dt == date) {
                        matchingDayJson = factData.optJSONObject(tsStr)
                        break
                    }
                }

                if (matchingDayJson == null) return@withContext null

                val queueMap = mutableMapOf<String, DaySchedule>()
                for (q in AVAILABLE_QUEUES) {
                    val qKey = "GPV$q"
                    val qObj = matchingDayJson.optJSONObject(qKey) ?: continue
                    val slots = mutableListOf<SlotStatus>()

                    for (h in 1..24) {
                        val v = qObj.optString(h.toString(), "yes")
                        val (s1, s2) = when (v) {
                            "no" -> SlotStatus.OFF to SlotStatus.OFF
                            "yes" -> SlotStatus.ON to SlotStatus.ON
                            "first" -> SlotStatus.OFF to SlotStatus.ON
                            "second" -> SlotStatus.ON to SlotStatus.OFF
                            "mfirst" -> SlotStatus.MAYBE to SlotStatus.ON
                            "msecond" -> SlotStatus.OFF to SlotStatus.MAYBE
                            else -> SlotStatus.ON to SlotStatus.ON
                        }
                        slots.add(s1)
                        slots.add(s2)
                    }

                    if (slots.size == 48) {
                        val cardIntervals = mutableListOf<String>()
                        var startSlot: Int? = null

                        fun slotToTime(idx: Int): String {
                            val h = idx / 2
                            val m = (idx % 2) * 30
                            return String.format(Locale.US, "%02d:%02d", h, m)
                        }

                        for (i in 0 until 48) {
                            val isOff = slots[i] == SlotStatus.OFF
                            if (isOff && startSlot == null) {
                                startSlot = i
                            } else if (!isOff && startSlot != null) {
                                cardIntervals.add("${slotToTime(startSlot)} - ${slotToTime(i)}")
                                startSlot = null
                            }
                        }
                        if (startSlot != null) {
                            cardIntervals.add("${slotToTime(startSlot)} - 24:00")
                        }

                        val notes = if (updateTimestamp.isNotEmpty()) {
                            "Офіційний графік АТ «Полтаваобленерго» (оновлено ПОЕ: $updateTimestamp)."
                        } else {
                            "Офіційний графік АТ «Полтаваобленерго»."
                        }

                        val vol = if (isTomorrow) "Планова ротація ГПВ" else "ГПВ АТ «ПОЛТАВАОБЛЕНЕРГО»"

                        queueMap[q] = DaySchedule(
                            dateIso = date.toString(),
                            displayTitle = displayTitle,
                            halfHourSlots = slots,
                            officialCardIntervals = cardIntervals,
                            notes = notes,
                            volumeText = vol
                        )
                    }
                }

                if (queueMap.isNotEmpty()) {
                    return@withContext OfficialGpvResponse(
                        date = date,
                        announcement = if (updateTimestamp.isNotEmpty()) "Графік оновлено ПОЕ: $updateTimestamp" else null,
                        volume = if (updateTimestamp.isNotEmpty()) "Оновлено ПОЕ: $updateTimestamp" else null,
                        schedules = queueMap,
                        oblenergoUpdate = updateTimestamp.ifEmpty { null }
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching from OE_OUTAGE_DATA for $date: ${e.message}")
        }
        null
    }

    private fun parsePoeHtmlResponse(html: String, date: LocalDate): OfficialGpvResponse {
        val ukLocale = Locale.forLanguageTag("uk-UA")
        val isToday = date == LocalDate.now()
        val isTomorrow = date == LocalDate.now().plusDays(1)
        val displayTitle = when {
            isToday -> "Сьогодні, ${date.format(DateTimeFormatter.ofPattern("d MMMM", ukLocale))}"
            isTomorrow -> "Завтра, ${date.format(DateTimeFormatter.ofPattern("d MMMM", ukLocale))}"
            else -> date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", ukLocale))
        }

        // Split HTML into blocks by <div class="gpvinfodetail"> so multi-day responses don't overwrite each other
        val blockPattern = Pattern.compile("(<div[^>]*class=[\"']gpvinfodetail[\"'].*?)(?=<div[^>]*class=[\"']gpvinfodetail[\"']|\\Z)", Pattern.DOTALL)
        val blockMatcher = blockPattern.matcher(html)
        val blocks = mutableListOf<String>()
        while (blockMatcher.find()) {
            blocks.add(blockMatcher.group(1).orEmpty())
        }

        val monthName = when (date.monthValue) {
            1 -> "січня"
            2 -> "лютого"
            3 -> "березня"
            4 -> "квітня"
            5 -> "травня"
            6 -> "червня"
            7 -> "липня"
            8 -> "серпня"
            9 -> "вересня"
            10 -> "жовтня"
            11 -> "листопада"
            12 -> "грудня"
            else -> ""
        }
        val targetDatePattern = Pattern.compile("\\b${date.dayOfMonth}\\s+$monthName\\s+${date.year}", Pattern.CASE_INSENSITIVE)
        val anyDatePattern = Pattern.compile("\\b\\d{1,2}\\s+(січня|лютого|березня|квітня|травня|червня|липня|серпня|вересня|жовтня|листопада|грудня)\\s+\\d{4}", Pattern.CASE_INSENSITIVE)

        val matchedBlock = blocks.firstOrNull { targetDatePattern.matcher(it).find() }
        val targetBlock = when {
            matchedBlock != null -> matchedBlock
            blocks.isNotEmpty() -> {
                val first = blocks.first()
                if (anyDatePattern.matcher(first).find()) {
                    return OfficialGpvResponse(date = date, announcement = null, volume = null, schedules = emptyMap(), oblenergoUpdate = null)
                }
                first
            }
            else -> {
                if (anyDatePattern.matcher(html).find() && !targetDatePattern.matcher(html).find()) {
                    return OfficialGpvResponse(date = date, announcement = null, volume = null, schedules = emptyMap(), oblenergoUpdate = null)
                }
                html
            }
        }

        // 1. Extract announcement text from target block
        val announcementPattern = Pattern.compile(
            "<div class=\"gpvinfodetail\">(.*?)<p class=\"gpv-title\"",
            Pattern.DOTALL
        )
        val annMatcher = announcementPattern.matcher(targetBlock)
        var announcement: String? = null
        var volumeSummary: String? = null

        if (annMatcher.find()) {
            val rawAnn = annMatcher.group(1).orEmpty()
            announcement = rawAnn
                .replace("<br/>", "\n")
                .replace("<br>", "\n")
                .replace(Regex("<[^>]*>"), "")
                .replace("&quot;", "\"")
                .replace("&amp;", "&")
                .replace("&#39;", "'")
                .trim()

            val lines = announcement.lines().filter {
                it.contains("застосовується ГПВ", ignoreCase = true) || it.contains("черг", ignoreCase = true)
            }
            if (lines.isNotEmpty()) {
                volumeSummary = lines.take(3).joinToString("; ")
            }
        }

        // 2. Extract schedule rows for all queues from target block ONLY
        val rowPattern = Pattern.compile("<tr[^>]*>(.*?)</tr>", Pattern.DOTALL)
        val rowMatcher = rowPattern.matcher(targetBlock)
        val queueMap = mutableMapOf<String, DaySchedule>()

        val qPattern = Pattern.compile("<td[^>]*class=[\"'][^\"']*gpv-q[^\"']*[\"'][^>]*>(.*?)</td>", Pattern.DOTALL)
        val cellPattern = Pattern.compile("<td[^>]*class=[\"']([^\"']*gpv-c[^\"']*)[\"']")

        // 3. Extract update timestamp from target block
        val updatePattern = Pattern.compile("Оновлено:[\\s]*([^<]+)", Pattern.CASE_INSENSITIVE)
        val updateMatcher = updatePattern.matcher(targetBlock)
        var oblenergoUpdate: String? = null
        if (updateMatcher.find()) {
            val rawTime = updateMatcher.group(1)?.trim().orEmpty()
            if (rawTime.isNotEmpty()) {
                oblenergoUpdate = normalizePoeDate(rawTime)
            }
        }

        while (rowMatcher.find()) {
            val rowContent = rowMatcher.group(1).orEmpty()
            val qMatcher = qPattern.matcher(rowContent)
            if (!qMatcher.find()) continue

            val queueName = qMatcher.group(1).orEmpty().replace(Regex("<[^>]*>"), "").trim()
            if (!queueName.matches(Regex("^[1-6]\\.[1-2]$"))) continue

            val cellMatcher = cellPattern.matcher(rowContent)
            val slots = mutableListOf<SlotStatus>()

            while (cellMatcher.find()) {
                val classAttr = cellMatcher.group(1).orEmpty()
                when {
                    classAttr.contains("gpv-s2") -> slots.add(SlotStatus.OFF)
                    classAttr.contains("gpv-s3") -> slots.add(SlotStatus.MAYBE)
                    else -> slots.add(SlotStatus.ON)
                }
            }

            if (slots.size == 48) {
                // Calculate official card intervals (consecutive non-ON slots)
                val cardIntervals = mutableListOf<String>()
                var startSlot: Int? = null

                fun slotToTime(idx: Int): String {
                    val h = idx / 2
                    val m = (idx % 2) * 30
                    return String.format("%02d:%02d", h, m)
                }

                for (i in 0 until 48) {
                    val isOff = slots[i] == SlotStatus.OFF
                    if (isOff && startSlot == null) {
                        startSlot = i
                    } else if (!isOff && startSlot != null) {
                        cardIntervals.add("${slotToTime(startSlot)} - ${slotToTime(i)}")
                        startSlot = null
                    }
                }
                if (startSlot != null) {
                    cardIntervals.add("${slotToTime(startSlot)} - 24:00")
                }

                val notes = if (oblenergoUpdate != null) {
                    "Офіційний графік АТ «Полтаваобленерго» (оновлено ПОЕ: $oblenergoUpdate)."
                } else {
                    "Офіційний розклад АТ «Полтаваобленерго»."
                }
                val vol = if (isTomorrow) "Планова ротація ГПВ" else (volumeSummary ?: "ГПВ АТ «ПОЛТАВАОБЛЕНЕРГО»")

                queueMap[queueName] = DaySchedule(
                    dateIso = date.toString(),
                    displayTitle = displayTitle,
                    halfHourSlots = slots,
                    officialCardIntervals = cardIntervals,
                    notes = notes,
                    volumeText = vol
                )
            }
        }

        return OfficialGpvResponse(
            date = date,
            announcement = announcement ?: (if (oblenergoUpdate != null) "Графік оновлено ПОЕ: $oblenergoUpdate" else null),
            volume = volumeSummary ?: (if (oblenergoUpdate != null) "Оновлено ПОЕ: $oblenergoUpdate" else null),
            schedules = queueMap,
            oblenergoUpdate = oblenergoUpdate
        )
    }

    /**
     * Fetch live status and alerts from Mozambique Media Telegram channel dedicated to this queue.
     */
    suspend fun fetchLiveQueueAlert(queue: String): LiveAlertInfo? = withContext(Dispatchers.IO) {
        val channel = getChannelForQueue(queue)
        try {
            val request = Request.Builder()
                .url("https://t.me/s/$channel")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val html = response.body?.string().orEmpty()
                if (html.isEmpty()) return@withContext null

                val wrapPattern = Pattern.compile(
                    "<div class=\"tgme_widget_message_wrap[^\"]*\".*?(?=<div class=\"tgme_widget_message_wrap|$)",
                    Pattern.DOTALL
                )
                val wrapMatcher = wrapPattern.matcher(html)
                val wraps = mutableListOf<String>()
                while (wrapMatcher.find()) {
                    wrapMatcher.group(0)?.let { wraps.add(it) }
                }

                var latestAlertText: String? = null
                var isOutage = false
                var nextChangeTime: String? = null
                var scheduleImageUrl: String? = null

                val photoPattern = Pattern.compile("background-image:url\\('([^']+telesco\\.pe[^']+)'\\)")
                val textPattern = Pattern.compile("<div class=\"tgme_widget_message_text[^\"]*\"[^>]*>(.*?)</div>", Pattern.DOTALL)

                for (w in wraps.reversed()) {
                    if (scheduleImageUrl == null) {
                        val pMatcher = photoPattern.matcher(w)
                        if (pMatcher.find()) {
                            scheduleImageUrl = pMatcher.group(1)
                        }
                    }

                    if (latestAlertText == null) {
                        val tMatcher = textPattern.matcher(w)
                        if (tMatcher.find()) {
                            val raw = tMatcher.group(1).orEmpty()
                            val clean = raw
                                .replace("<br/>", " ")
                                .replace("<br>", " ")
                                .replace(Regex("<[^>]*>"), "")
                                .replace("&quot;", "\"")
                                .replace("&amp;", "&")
                                .replace("&#39;", "'")
                                .replace("&#33;", "!")
                                .trim()

                            val isLiveAlert = clean.contains("відключена електрика", ignoreCase = true) ||
                                    clean.contains("відключення електрики", ignoreCase = true) ||
                                    clean.contains("закінчується", ignoreCase = true)

                            if (isLiveAlert) {
                                latestAlertText = clean.substringBefore("⚠").substringBefore("🔰").trim()
                                isOutage = clean.contains("🔴") || clean.contains("відключена") || clean.contains("Відключення")

                                // Extract target time (e.g. "до 15:00" or "о 12:00")
                                val timeMatcher = Pattern.compile("(?:до|о)\\s*(\\d{1,2}:\\d{2})").matcher(clean)
                                if (timeMatcher.find()) {
                                    nextChangeTime = timeMatcher.group(1)
                                }
                            }
                        }
                    }

                    if (latestAlertText != null && scheduleImageUrl != null) break
                }

                if (latestAlertText != null) {
                    return@withContext LiveAlertInfo(
                        queue = queue,
                        messageText = latestAlertText,
                        isOutageAlert = isOutage,
                        nextChangeTimeFormatted = nextChangeTime,
                        scheduleImageUrl = scheduleImageUrl
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching live channel alert for $channel: ${e.message}")
        }
        null
    }

    suspend fun fetchLatestAnnouncement(targetDate: LocalDate = LocalDate.now()): FetchResult = withContext(Dispatchers.IO) {
        // Try official POE server first
        val official = fetchOfficialGpv(targetDate)
        if (official != null && official.announcement != null) {
            return@withContext FetchResult(
                success = true,
                announcement = official.announcement,
                volumeSummary = official.volume,
                isFresh = true
            )
        }

        // Fallback to Telegram channel poltavaOE
        try {
            val request = Request.Builder()
                .url(TELEGRAM_CHANNEL_URL)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext FetchResult(false, null, null, false)
                }

                val html = response.body?.string().orEmpty()
                val latestPost = extractLatestGpvPost(html, targetDate)

                if (latestPost != null) {
                    val volume = extractVolume(latestPost)
                    return@withContext FetchResult(
                        success = true,
                        announcement = latestPost,
                        volumeSummary = volume,
                        isFresh = true
                    )
                }

                FetchResult(true, null, null, false)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to fetch channel info: ${e.message}")
            FetchResult(false, null, null, false)
        }
    }

    private fun extractLatestGpvPost(html: String, targetDate: LocalDate): String? {
        val pattern = Pattern.compile(
            "<div class=\"tgme_widget_message_text js-message_text\"[^>]*>(.*?)</div>",
            Pattern.DOTALL
        )
        val matcher = pattern.matcher(html)
        val matchingTargetDate = mutableListOf<String>()
        val allSchedulePosts = mutableListOf<String>()

        val ukLocale = Locale.forLanguageTag("uk-UA")
        val dayNum = targetDate.dayOfMonth.toString()
        val monthName = targetDate.format(DateTimeFormatter.ofPattern("MMMM", ukLocale))

        while (matcher.find()) {
            val raw = matcher.group(1) ?: continue
            val clean = raw
                .replace("<br/>", "\n")
                .replace("<br>", "\n")
                .replace(Regex("<[^>]*>"), "")
                .replace("&quot;", "\"")
                .replace("&amp;", "&")
                .replace("&#39;", "'")
                .trim()

            val isSchedule = clean.contains("застосовується ГПВ", ignoreCase = true) ||
                    (clean.contains("ГПВ", ignoreCase = true) && clean.contains("черг", ignoreCase = true))

            if (isSchedule) {
                allSchedulePosts.add(clean)
                if (clean.contains("$dayNum $monthName", ignoreCase = true) ||
                    (clean.contains(dayNum) && clean.contains(monthName, ignoreCase = true))) {
                    matchingTargetDate.add(clean)
                }
            }
        }

        if (matchingTargetDate.isNotEmpty()) {
            return matchingTargetDate.last()
        }

        // Only fallback to the latest post if we are explicitly looking for TODAY's schedule!
        return if (targetDate == LocalDate.now()) allSchedulePosts.lastOrNull() else null
    }

    private fun extractVolume(text: String): String? {
        val lines = text.lines().filter { it.contains("черг", ignoreCase = true) }
        return if (lines.isNotEmpty()) {
            lines.take(3).joinToString("; ")
        } else {
            null
        }
    }
}
