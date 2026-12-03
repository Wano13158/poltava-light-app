package com.example.poltavalight.ui.main

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.poltavalight.data.AddressRepository
import com.example.poltavalight.data.PoltavaScheduleProvider
import com.example.poltavalight.data.PreferencesManager
import com.example.poltavalight.data.model.AddressRecord
import com.example.poltavalight.data.model.CurrentStatusInfo
import com.example.poltavalight.data.model.DaySchedule
import com.example.poltavalight.data.model.NotificationSettings
import com.example.poltavalight.data.model.SavedQueue
import com.example.poltavalight.data.model.ScheduleDiffInfo
import com.example.poltavalight.data.network.LiveAlertInfo
import com.example.poltavalight.data.network.PoltavaOEDataFetcher
import com.example.poltavalight.notification.NotificationHelper
import com.example.poltavalight.notification.OutageScheduler
import com.example.poltavalight.widget.OutageWidgetProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class MainScreenViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = PreferencesManager(application)

    private val _selectedQueue = MutableStateFlow(prefs.selectedQueue)
    val selectedQueue: StateFlow<String> = _selectedQueue.asStateFlow()

    private val _scheduleViewMode = MutableStateFlow(0) // 0: Сьогодні, 1: Завтра, 2: 48 годин разом
    val scheduleViewMode: StateFlow<Int> = _scheduleViewMode.asStateFlow()

    private val _isTomorrowSelected = MutableStateFlow(false)
    val isTomorrowSelected: StateFlow<Boolean> = _isTomorrowSelected.asStateFlow()

    private val _todaySchedule = MutableStateFlow(
        PoltavaScheduleProvider.getScheduleForQueue(prefs.selectedQueue, LocalDate.now())
    )
    val todaySchedule: StateFlow<DaySchedule> = _todaySchedule.asStateFlow()

    private val _tomorrowSchedule = MutableStateFlow(
        PoltavaScheduleProvider.getScheduleForQueue(prefs.selectedQueue, LocalDate.now().plusDays(1))
    )
    val tomorrowSchedule: StateFlow<DaySchedule> = _tomorrowSchedule.asStateFlow()

    private val _todayDiff = MutableStateFlow<ScheduleDiffInfo?>(
        prefs.getScheduleDiff(LocalDate.now(), prefs.selectedQueue)
    )
    val todayDiff: StateFlow<ScheduleDiffInfo?> = _todayDiff.asStateFlow()

    private val _tomorrowDiff = MutableStateFlow<ScheduleDiffInfo?>(
        prefs.getScheduleDiff(LocalDate.now().plusDays(1), prefs.selectedQueue)
    )
    val tomorrowDiff: StateFlow<ScheduleDiffInfo?> = _tomorrowDiff.asStateFlow()

    private val _currentStatus = MutableStateFlow(calculateCurrentStatus())
    val currentStatus: StateFlow<CurrentStatusInfo> = _currentStatus.asStateFlow()

    private val _announcementText = MutableStateFlow(prefs.lastAnnouncementText.ifEmpty { null })
    val announcementText: StateFlow<String?> = _announcementText.asStateFlow()

    private val _volumeSummary = MutableStateFlow(prefs.lastVolumeText)
    val volumeSummary: StateFlow<String?> = _volumeSummary.asStateFlow()

    private val _liveAlert = MutableStateFlow<LiveAlertInfo?>(null)
    val liveAlert: StateFlow<LiveAlertInfo?> = _liveAlert.asStateFlow()

    private val _isOnlineSource = MutableStateFlow(false)
    val isOnlineSource: StateFlow<Boolean> = _isOnlineSource.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _lastUpdatedText = MutableStateFlow(prefs.lastUpdatedFormatted)
    val lastUpdatedText: StateFlow<String> = _lastUpdatedText.asStateFlow()

    private val _lastPoeUpdateTime = MutableStateFlow(prefs.lastPoeUpdateTime)
    val lastPoeUpdateTime: StateFlow<String?> = _lastPoeUpdateTime.asStateFlow()

    private val _notificationSettings = MutableStateFlow(prefs.notificationSettings)
    val notificationSettings: StateFlow<NotificationSettings> = _notificationSettings.asStateFlow()

    private val _savedQueues = MutableStateFlow(prefs.savedQueues)
    val savedQueues: StateFlow<List<SavedQueue>> = _savedQueues.asStateFlow()

    private val _colorblindMode = MutableStateFlow(prefs.colorblindMode)
    val colorblindMode: StateFlow<Boolean> = _colorblindMode.asStateFlow()

    private val _showTextSchedule = MutableStateFlow(prefs.showTextSchedule)
    val showTextSchedule: StateFlow<Boolean> = _showTextSchedule.asStateFlow()

    private val _selectedTab = MutableStateFlow(0)
    val selectedTab: StateFlow<Int> = _selectedTab.asStateFlow()

    // Offline street / address search state
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchResults = MutableStateFlow<List<AddressRecord>>(emptyList())
    val searchResults: StateFlow<List<AddressRecord>> = _searchResults.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private var lastRefreshTimestamp: Long = 0L
    private var loadedDate: LocalDate = LocalDate.now()

    init {
        // Load locally cached dynamic schedules from storage
        val today = LocalDate.now()
        val tomorrow = today.plusDays(1)
        prefs.loadScheduleForDate(today)?.let {
            PoltavaScheduleProvider.setDynamicSchedulesForDate(today, it)
            _isOnlineSource.value = true
        }
        prefs.loadScheduleForDate(tomorrow)?.let {
            PoltavaScheduleProvider.setDynamicSchedulesForDate(tomorrow, it)
        }
        reloadSchedules()

        // Ticker for countdown, midnight rollover, and periodic auto-refresh
        viewModelScope.launch {
            while (true) {
                delay(1000)
                val currentDate = LocalDate.now()

                // Midnight rollover: instantly switch to new date
                if (currentDate != loadedDate) {
                    loadedDate = currentDate
                    reloadSchedules()
                    refreshData()
                }

                // Automatic periodic background refresh every 3 minutes (180s)
                val nowMs = System.currentTimeMillis()
                if (nowMs - lastRefreshTimestamp >= AUTO_REFRESH_INTERVAL_MS && !_isRefreshing.value) {
                    refreshData()
                }

                _currentStatus.value = calculateCurrentStatus()
            }
        }

        // Background fetch from official server and channels
        refreshData()
    }

    fun onAppResumed() {
        val nowMs = System.currentTimeMillis()
        if (nowMs - lastRefreshTimestamp >= 60_000L && !_isRefreshing.value) {
            refreshData()
        }
    }

    private fun calculateCurrentStatus(): CurrentStatusInfo {
        val now = LocalTime.now()
        val schedule = _todaySchedule.value
        val tomorrowSchedule = _tomorrowSchedule.value
        return PoltavaScheduleProvider.calculateCurrentStatus(
            todaySchedule = schedule,
            tomorrowSchedule = tomorrowSchedule,
            currentHour = now.hour,
            currentMinute = now.minute,
            currentSecond = now.second
        )
    }

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
        viewModelScope.launch {
            val trimmed = query.trim()
            if (trimmed.length >= 2) {
                _isSearching.value = true
                val results = AddressRepository.searchAddresses(getApplication(), trimmed)
                _searchResults.value = results
                _isSearching.value = false
            } else {
                _searchResults.value = emptyList()
            }
        }
    }

    fun selectQueue(queue: String) {
        _selectedQueue.value = queue
        prefs.selectedQueue = queue
        reloadSchedules()
        OutageScheduler.scheduleUpcomingAlarms(getApplication())
        OutageWidgetProvider.updateAllWidgets(getApplication())
        viewModelScope.launch {
            _liveAlert.value = PoltavaOEDataFetcher.fetchLiveQueueAlert(queue)
        }
    }

    fun addFavoriteQueue(queue: String, label: String) {
        prefs.addSavedQueue(queue, label)
        _savedQueues.value = prefs.savedQueues
        OutageWidgetProvider.updateAllWidgets(getApplication())
    }

    fun removeFavoriteQueue(queue: String) {
        prefs.removeSavedQueue(queue)
        _savedQueues.value = prefs.savedQueues
        OutageWidgetProvider.updateAllWidgets(getApplication())
    }

    fun setColorblindMode(enabled: Boolean) {
        _colorblindMode.value = enabled
        prefs.colorblindMode = enabled
        val current = _notificationSettings.value
        updateNotificationSettings(current.copy(colorblindMode = enabled))
    }

    fun setShowTextSchedule(enabled: Boolean) {
        _showTextSchedule.value = enabled
        prefs.showTextSchedule = enabled
    }

    fun selectTab(tabIndex: Int) {
        _selectedTab.value = tabIndex
    }

    fun setScheduleViewMode(mode: Int) {
        _scheduleViewMode.value = mode
        _isTomorrowSelected.value = (mode == 1)
    }

    fun toggleTomorrow(tomorrow: Boolean) {
        _scheduleViewMode.value = if (tomorrow) 1 else 0
        _isTomorrowSelected.value = tomorrow
    }

    fun updateNotificationSettings(settings: NotificationSettings) {
        _notificationSettings.value = settings
        prefs.notificationSettings = settings
        OutageScheduler.scheduleUpcomingAlarms(getApplication())
    }

    fun sendTestNotification() {
        OutageScheduler.triggerTestNotification(getApplication())
    }

    fun refreshData() {
        viewModelScope.launch {
            _isRefreshing.value = true
            lastRefreshTimestamp = System.currentTimeMillis()
            val today = LocalDate.now()
            val tomorrow = today.plusDays(1)

            // Fetch live queue alert and POE schedule in PARALLEL so one does not block the other!
            val alertDeferred = async { PoltavaOEDataFetcher.fetchLiveQueueAlert(_selectedQueue.value) }
            val todayDeferred = async { PoltavaOEDataFetcher.fetchOfficialGpv(today) }
            val tomorrowDeferred = async { PoltavaOEDataFetcher.fetchOfficialGpv(tomorrow) }

            // Immediately set live alert as soon as it arrives
            val alert = alertDeferred.await()
            if (alert != null) {
                _liveAlert.value = alert
            }

            val activeQueue = _selectedQueue.value
            val todayResult = todayDeferred.await()
            if (todayResult != null && todayResult.schedules.isNotEmpty()) {
                val todaySave = prefs.saveScheduleForDate(
                    date = today,
                    announcement = todayResult.announcement,
                    volume = todayResult.volume,
                    schedules = todayResult.schedules,
                    poeUpdate = todayResult.oblenergoUpdate,
                    activeQueue = activeQueue,
                    updateGlobalPoeTime = true
                )
                if (todaySave.accepted) {
                    PoltavaScheduleProvider.setDynamicSchedulesForDate(today, todayResult.schedules)
                    _isOnlineSource.value = true
                    if (todayResult.announcement != null) {
                        _announcementText.value = todayResult.announcement
                        prefs.lastAnnouncementText = todayResult.announcement
                    }
                    if (todayResult.volume != null) {
                        _volumeSummary.value = todayResult.volume
                        prefs.lastVolumeText = todayResult.volume
                    }
                    if (todayResult.oblenergoUpdate != null) {
                        _lastPoeUpdateTime.value = todayResult.oblenergoUpdate
                    }
                    if (todaySave.shouldNotify &&
                        _notificationSettings.value.enabled &&
                        _notificationSettings.value.notifyOnScheduleChange
                    ) {
                        NotificationHelper.showScheduleChangedNotification(
                            context = getApplication(),
                            queue = activeQueue,
                            updateTime = todayResult.oblenergoUpdate ?: "Сьогодні",
                            changeDetails = todaySave.activeQueueDiff?.summaryText
                        )
                    }
                }
            } else {
                // Fallback announcement check
                val result = PoltavaOEDataFetcher.fetchLatestAnnouncement(today)
                if (result.success && result.announcement != null) {
                    _announcementText.value = result.announcement
                    _volumeSummary.value = result.volumeSummary
                    prefs.lastAnnouncementText = result.announcement
                }
            }

            // Process tomorrow result
            val tomorrowResult = tomorrowDeferred.await()
            if (tomorrowResult != null && tomorrowResult.schedules.isNotEmpty()) {
                val tomorrowSave = prefs.saveScheduleForDate(
                    date = tomorrow,
                    announcement = tomorrowResult.announcement,
                    volume = tomorrowResult.volume,
                    schedules = tomorrowResult.schedules,
                    poeUpdate = tomorrowResult.oblenergoUpdate,
                    activeQueue = activeQueue,
                    updateGlobalPoeTime = false
                )
                if (tomorrowSave.accepted) {
                    PoltavaScheduleProvider.setDynamicSchedulesForDate(tomorrow, tomorrowResult.schedules)
                    if (tomorrowSave.shouldNotify &&
                        _notificationSettings.value.enabled &&
                        _notificationSettings.value.notifyOnScheduleChange
                    ) {
                        NotificationHelper.showScheduleChangedNotification(
                            context = getApplication(),
                            queue = activeQueue,
                            updateTime = tomorrowResult.oblenergoUpdate ?: "На завтра",
                            changeDetails = tomorrowSave.activeQueueDiff?.summaryText
                        )
                    }
                }
            } else {
                // Check if Telegram channel posted tomorrow's official GPV announcement/volume
                val tomorrowAnn = PoltavaOEDataFetcher.fetchLatestAnnouncement(tomorrow)
                if (tomorrowAnn.success && tomorrowAnn.announcement != null) {
                    prefs.saveScheduleForDate(tomorrow, tomorrowAnn.announcement, tomorrowAnn.volumeSummary, emptyMap())
                }
            }

            val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")
            val formattedTime = "Сьогодні о ${LocalTime.now().format(timeFormatter)}"
            _lastUpdatedText.value = formattedTime
            prefs.lastUpdatedFormatted = formattedTime

            reloadSchedules()
            OutageScheduler.scheduleUpcomingAlarms(getApplication())
            OutageWidgetProvider.updateAllWidgets(getApplication())
            _isRefreshing.value = false
        }
    }

    fun dismissScheduleDiff(isTomorrow: Boolean) {
        val targetDate = if (isTomorrow) LocalDate.now().plusDays(1) else LocalDate.now()
        prefs.dismissScheduleDiff(targetDate, _selectedQueue.value)
        reloadSchedules()
    }

    private fun reloadSchedules() {
        val queue = _selectedQueue.value
        val today = LocalDate.now()
        val tomorrow = today.plusDays(1)
        val todayVolume = _volumeSummary.value
        val tomorrowVolume = prefs.getVolumeForDate(tomorrow)

        _todaySchedule.value = PoltavaScheduleProvider.getScheduleForQueue(queue, today, todayVolume)
        _tomorrowSchedule.value = PoltavaScheduleProvider.getScheduleForQueue(queue, tomorrow, tomorrowVolume)
        _todayDiff.value = prefs.getScheduleDiff(today, queue)
        _tomorrowDiff.value = prefs.getScheduleDiff(tomorrow, queue)
        _currentStatus.value = calculateCurrentStatus()
    }

    fun getScheduleForOtherQueue(queue: String, isTomorrow: Boolean): DaySchedule {
        val date = if (isTomorrow) LocalDate.now().plusDays(1) else LocalDate.now()
        val volume = if (isTomorrow) prefs.getVolumeForDate(date) else _volumeSummary.value
        return PoltavaScheduleProvider.getScheduleForQueue(queue, date, volume)
    }

    companion object {
        private const val AUTO_REFRESH_INTERVAL_MS = 60_000L // 1 minute auto-refresh interval
    }
}
