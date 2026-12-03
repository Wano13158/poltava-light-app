package com.example.poltavalight.ui.main

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.poltavalight.R
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import com.example.poltavalight.data.model.AddressRecord
import com.example.poltavalight.data.model.CombinedScheduleItem
import com.example.poltavalight.data.PoltavaScheduleProvider
import com.example.poltavalight.data.model.CurrentStatusInfo
import com.example.poltavalight.data.model.DaySchedule
import com.example.poltavalight.data.model.NotificationSettings
import com.example.poltavalight.data.model.OutageWindow
import com.example.poltavalight.data.model.SavedQueue
import com.example.poltavalight.data.model.ScheduleChangeSegment
import com.example.poltavalight.data.model.ScheduleDiffInfo
import com.example.poltavalight.data.model.SlotStatus
import com.example.poltavalight.data.model.TimeInterval
import androidx.compose.ui.text.font.FontFamily
import com.example.poltavalight.data.network.LiveAlertInfo
import com.example.poltavalight.data.network.PoltavaOEDataFetcher
import com.example.poltavalight.ui.theme.*
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class ImageModalData(
    val title: String,
    val subtitle: String,
    val imageUrl: String
)

object ImageBitmapCache {
    private val cache = mutableMapOf<String, ImageBitmap>()
    fun get(url: String): ImageBitmap? = cache[url]
    fun put(url: String, bitmap: ImageBitmap) {
        if (cache.size > 20) cache.clear()
        cache[url] = bitmap
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    onItemClick: (NavKey) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: MainScreenViewModel = viewModel()
) {
    val context = LocalContext.current
    val selectedQueue by viewModel.selectedQueue.collectAsStateWithLifecycle()
    val scheduleViewMode by viewModel.scheduleViewMode.collectAsStateWithLifecycle()
    val isTomorrowSelected by viewModel.isTomorrowSelected.collectAsStateWithLifecycle()
    val todaySchedule by viewModel.todaySchedule.collectAsStateWithLifecycle()
    val tomorrowSchedule by viewModel.tomorrowSchedule.collectAsStateWithLifecycle()
    val todayDiff by viewModel.todayDiff.collectAsStateWithLifecycle()
    val tomorrowDiff by viewModel.tomorrowDiff.collectAsStateWithLifecycle()
    val currentStatus by viewModel.currentStatus.collectAsStateWithLifecycle()
    val announcementText by viewModel.announcementText.collectAsStateWithLifecycle()
    val liveAlert by viewModel.liveAlert.collectAsStateWithLifecycle()
    val isOnlineSource by viewModel.isOnlineSource.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val lastUpdatedText by viewModel.lastUpdatedText.collectAsStateWithLifecycle()
    val lastPoeUpdateTime by viewModel.lastPoeUpdateTime.collectAsStateWithLifecycle()
    val notificationSettings by viewModel.notificationSettings.collectAsStateWithLifecycle()
    val savedQueues by viewModel.savedQueues.collectAsStateWithLifecycle()
    val colorblindMode by viewModel.colorblindMode.collectAsStateWithLifecycle()
    val showTextSchedule by viewModel.showTextSchedule.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()

    var showQueueDialog by remember { mutableStateOf(false) }
    var showAddFavoriteDialog by remember { mutableStateOf(false) }

    var hasNotificationPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            } else true
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted
    }

    // Auto-refresh when user brings the app back to foreground
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onAppResumed()
    }

    val activeSchedule = if (isTomorrowSelected) tomorrowSchedule else todaySchedule
    val activeDiff = if (isTomorrowSelected) tomorrowDiff else todayDiff

    // Parse main queue ("3") and subqueue ("1" or "2")
    val mainQueueNumber = selectedQueue.split(".").firstOrNull() ?: "1"
    val subQueueNumber = selectedQueue.split(".").getOrNull(1) ?: "1"

    var activeImageModal by remember { mutableStateOf<ImageModalData?>(null) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = CircleShape,
                                color = AccentYellow,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Bolt,
                                        contentDescription = "Bolt",
                                        tint = Color.Black,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Світло Полтава",
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                                    ) {
                                        Text(
                                            text = "v2.0.2",
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                                val tomorrowIsOfficial = remember { PoltavaScheduleProvider.hasDynamicScheduleForDate(LocalDate.now().plusDays(1)) }
                                val subtitleText = when {
                                    isTomorrowSelected && tomorrowIsOfficial -> "Офіційний розклад на завтра • ПОЕ"
                                    isTomorrowSelected -> "Плановий прогноз на завтра • Ротація ПОЕ"
                                    isOnlineSource -> "Оновлено: $lastUpdatedText"
                                    else -> "Оновлено: $lastUpdatedText"
                                }
                                val subtitleColor = when {
                                    isTomorrowSelected && tomorrowIsOfficial -> StatusLightOn
                                    isTomorrowSelected -> AccentYellow
                                    isOnlineSource -> StatusLightOn
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                Text(
                                    text = subtitleText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = subtitleColor
                                )
                            }
                        }
                    },
                    actions = {
                        val infiniteTransition = rememberInfiniteTransition(label = "rotation")
                        val rotation by infiniteTransition.animateFloat(
                            initialValue = 0f,
                            targetValue = 360f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(1000, easing = LinearEasing),
                                repeatMode = RepeatMode.Restart
                            ),
                            label = "rot"
                        )

                        IconButton(onClick = { viewModel.refreshData() }) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Оновити",
                                modifier = if (isRefreshing) Modifier.rotate(rotation) else Modifier
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )

                // Sticky Header: Queue Selector + Subqueue Chips + Day Switcher
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        // Queue Selection and Subqueue Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Queue Selection Button
                            Surface(
                                onClick = { showQueueDialog = true },
                                shape = RoundedCornerShape(16.dp),
                                color = AccentYellow,
                                contentColor = Color.Black
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ElectricBolt,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Черга $selectedQueue",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 14.sp
                                    )
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Icon(
                                        imageVector = Icons.Default.ArrowDropDown,
                                        contentDescription = "Змінити чергу"
                                    )
                                }
                            }

                            // Instant Subqueue Switcher Chips (.1 vs .2)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val isSub1 = subQueueNumber == "1"
                                val isSub2 = subQueueNumber == "2"

                                Surface(
                                    onClick = { viewModel.selectQueue("$mainQueueNumber.1") },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSub1) AccentYellow else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (isSub1) Color.Black else MaterialTheme.colorScheme.onSurfaceVariant,
                                    border = if (isSub1) BorderStroke(1.dp, Color.White.copy(alpha = 0.5f)) else null
                                ) {
                                    Text(
                                        text = "$mainQueueNumber.1",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }

                                Surface(
                                    onClick = { viewModel.selectQueue("$mainQueueNumber.2") },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSub2) AccentYellow else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (isSub2) Color.Black else MaterialTheme.colorScheme.onSurfaceVariant,
                                    border = if (isSub2) BorderStroke(1.dp, Color.White.copy(alpha = 0.5f)) else null
                                ) {
                                    Text(
                                        text = "$mainQueueNumber.2",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        // Saved / Favorite Queues Chips Bar
                        if (savedQueues.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                item {
                                    Text(
                                        text = "Обрані:",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                items(savedQueues) { item ->
                                    val isSelected = (item.queue == selectedQueue)
                                    Surface(
                                        onClick = { viewModel.selectQueue(item.queue) },
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isSelected) AccentYellow.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isSelected) AccentYellow else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                                        )
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = "${item.label} (${item.queue})",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                                                color = if (isSelected) AccentYellow else MaterialTheme.colorScheme.onSurface
                                            )
                                            if (savedQueues.size > 1) {
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Icon(
                                                    imageVector = Icons.Default.Close,
                                                    contentDescription = "Видалити",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                                    modifier = Modifier
                                                        .size(13.dp)
                                                        .clickable {
                                                            viewModel.removeFavoriteQueue(item.queue)
                                                        }
                                                )
                                            }
                                        }
                                    }
                                }
                                item {
                                    Surface(
                                        onClick = { showAddFavoriteDialog = true },
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Add,
                                                contentDescription = "Додати",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Spacer(modifier = Modifier.width(2.dp))
                                            Text(
                                                text = "Додати",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Day Switcher [ Сьогодні | Завтра | 48г разом ] (Sticky top bar for schedule views)
                        if (selectedTab == 0 || selectedTab == 1) {
                            Spacer(modifier = Modifier.height(8.dp))
                            val ukLocale = remember { Locale("uk", "UA") }
                            val todayDate = remember { LocalDate.now() }
                            val todayText = remember { "Сьогодні, ${todayDate.format(DateTimeFormatter.ofPattern("d MMM", ukLocale))}" }
                            val tomorrowDate = remember { todayDate.plusDays(1) }
                            val tomorrowText = remember { "Завтра, ${tomorrowDate.format(DateTimeFormatter.ofPattern("d MMM", ukLocale))}" }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surface)
                                    .padding(3.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Surface(
                                    onClick = { viewModel.setScheduleViewMode(0) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (scheduleViewMode == 0) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    contentColor = if (scheduleViewMode == 0) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                ) {
                                    Box(
                                        modifier = Modifier.padding(vertical = 7.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = todayText,
                                            fontWeight = if (scheduleViewMode == 0) FontWeight.Bold else FontWeight.Medium,
                                            fontSize = 12.sp,
                                            maxLines = 1
                                        )
                                    }
                                }

                                Surface(
                                    onClick = { viewModel.setScheduleViewMode(1) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (scheduleViewMode == 1) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    contentColor = if (scheduleViewMode == 1) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                ) {
                                    Box(
                                        modifier = Modifier.padding(vertical = 7.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = tomorrowText,
                                            fontWeight = if (scheduleViewMode == 1) FontWeight.Bold else FontWeight.Medium,
                                            fontSize = 12.sp,
                                            maxLines = 1
                                        )
                                    }
                                }

                                Surface(
                                    onClick = { viewModel.setScheduleViewMode(2) },
                                    modifier = Modifier.weight(1.2f),
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (scheduleViewMode == 2) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    contentColor = if (scheduleViewMode == 2) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                ) {
                                    Box(
                                        modifier = Modifier.padding(vertical = 7.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Default.DateRange,
                                                contentDescription = null,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Spacer(modifier = Modifier.width(3.dp))
                                            Text(
                                                text = "48г разом",
                                                fontWeight = if (scheduleViewMode == 2) FontWeight.Bold else FontWeight.Medium,
                                                fontSize = 12.sp,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Status & Last update indicator row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp, start = 2.dp, end = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(if (isOnlineSource) Color(0xFF4CAF50) else Color(0xFFFF9800))
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = lastUpdatedText,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (!lastPoeUpdateTime.isNullOrEmpty()) {
                                Text(
                                    text = "Оновлено ПОЕ: $lastPoeUpdateTime",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AccentYellow
                                )
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            Surface(
                color = Color(0xFF0D1422),
                border = BorderStroke(1.dp, Color(0xFF1E293B).copy(alpha = 0.6f))
            ) {
                NavigationBar(
                    containerColor = Color(0xFF0D1422),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    tonalElevation = 0.dp
                ) {
                    val navItemColors = NavigationBarItemDefaults.colors(
                        selectedIconColor = AccentYellow,
                        selectedTextColor = AccentYellow,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        indicatorColor = AccentYellow.copy(alpha = 0.15f)
                    )

                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { viewModel.selectTab(0) },
                        icon = { Icon(Icons.Default.Schedule, contentDescription = "Мій графік") },
                        label = { Text("Мій графік", fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Normal) },
                        colors = navItemColors
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { viewModel.selectTab(1) },
                        icon = { Icon(Icons.Default.ViewWeek, contentDescription = "Всі черги") },
                        label = { Text("Всі черги", fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Normal) },
                        colors = navItemColors
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { viewModel.selectTab(2) },
                        icon = { Icon(Icons.Default.NotificationsActive, contentDescription = "Сповіщення") },
                        label = { Text("Сповіщення", fontWeight = if (selectedTab == 2) FontWeight.Bold else FontWeight.Normal) },
                        colors = navItemColors
                    )
                    NavigationBarItem(
                        selected = selectedTab == 3,
                        onClick = { viewModel.selectTab(3) },
                        icon = { Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = "Де черга?") },
                        label = { Text("Де черга?", fontWeight = if (selectedTab == 3) FontWeight.Bold else FontWeight.Normal) },
                        colors = navItemColors
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
        ) {
            // Android 13+ Notification Permission Alert
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f)
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.NotificationsNone,
                            contentDescription = null,
                            tint = AccentYellow
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Увімкніть сповіщення для попереджень про відключення",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Дозволити", fontSize = 12.sp)
                        }
                    }
                }
            }

            when (selectedTab) {
                0 -> PullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = { viewModel.refreshData() },
                    modifier = Modifier.fillMaxSize()
                ) {
                    MyScheduleTab(
                        selectedQueue = selectedQueue,
                        scheduleViewMode = scheduleViewMode,
                        isTomorrowSelected = isTomorrowSelected,
                        schedule = activeSchedule,
                        todaySchedule = todaySchedule,
                        tomorrowSchedule = tomorrowSchedule,
                        scheduleDiff = activeDiff,
                        todayDiff = todayDiff,
                        tomorrowDiff = tomorrowDiff,
                        onDismissDiff = { isTom -> viewModel.dismissScheduleDiff(isTom) },
                        currentStatus = currentStatus,
                        announcement = announcementText,
                        liveAlert = liveAlert,
                        isOnlineSource = isOnlineSource,
                        colorblindMode = colorblindMode,
                        showTextSchedule = showTextSchedule,
                        onToggleTextSchedule = { viewModel.setShowTextSchedule(it) },
                        onQueueClick = { showQueueDialog = true },
                        onOpenTelegramChannel = {
                            val channel = PoltavaOEDataFetcher.getChannelForQueue(selectedQueue)
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/$channel"))
                            context.startActivity(intent)
                        },
                        onViewImage = { url, title, subtitle ->
                            activeImageModal = ImageModalData(title, subtitle, url)
                        },
                        onSwitchTo48h = { viewModel.setScheduleViewMode(2) }
                    )
                }
                1 -> PullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = { viewModel.refreshData() },
                    modifier = Modifier.fillMaxSize()
                ) {
                    AllQueuesTab(
                        viewModel = viewModel,
                        isTomorrowSelected = isTomorrowSelected,
                        currentSelectedQueue = selectedQueue,
                        onSelectQueue = { q ->
                            viewModel.selectQueue(q)
                            viewModel.selectTab(0)
                        },
                        onViewImage = { url, title, subtitle ->
                            activeImageModal = ImageModalData(title, subtitle, url)
                        }
                    )
                }
                2 -> NotificationsTab(
                    settings = notificationSettings,
                    selectedQueue = selectedQueue,
                    onUpdateSettings = { viewModel.updateNotificationSettings(it) },
                    onTestNotification = { viewModel.sendTestNotification() },
                    onToggleColorblind = { viewModel.setColorblindMode(it) }
                )
                3 -> QueueFinderTab(
                    viewModel = viewModel,
                    onSelectQueue = { q ->
                        viewModel.selectQueue(q)
                        viewModel.selectTab(0)
                    }
                )
            }
        }
    }

    if (showQueueDialog) {
        QueueSelectionDialog(
            currentQueue = selectedQueue,
            onDismiss = { showQueueDialog = false },
            onSelect = {
                viewModel.selectQueue(it)
                showQueueDialog = false
            }
        )
    }

    if (showAddFavoriteDialog) {
        AddFavoriteQueueDialog(
            currentQueue = selectedQueue,
            onDismiss = { showAddFavoriteDialog = false },
            onAdd = { queue, label ->
                viewModel.addFavoriteQueue(queue, label)
                viewModel.selectQueue(queue)
                showAddFavoriteDialog = false
            }
        )
    }

    if (activeImageModal != null) {
        InteractiveImageViewerModal(
            modalData = activeImageModal!!,
            onDismiss = { activeImageModal = null }
        )
    }
}

@Composable
fun MyScheduleTab(
    selectedQueue: String,
    scheduleViewMode: Int,
    isTomorrowSelected: Boolean,
    schedule: DaySchedule,
    todaySchedule: DaySchedule,
    tomorrowSchedule: DaySchedule,
    scheduleDiff: ScheduleDiffInfo? = null,
    todayDiff: ScheduleDiffInfo? = null,
    tomorrowDiff: ScheduleDiffInfo? = null,
    onDismissDiff: (isTomorrow: Boolean) -> Unit = {},
    currentStatus: CurrentStatusInfo,
    announcement: String?,
    liveAlert: LiveAlertInfo? = null,
    isOnlineSource: Boolean = false,
    colorblindMode: Boolean = false,
    showTextSchedule: Boolean = true,
    onToggleTextSchedule: (Boolean) -> Unit = {},
    onQueueClick: () -> Unit,
    onOpenTelegramChannel: () -> Unit = {},
    onViewImage: (String, String, String) -> Unit = { _, _, _ -> },
    onSwitchTo48h: () -> Unit = {}
) {
    val is48hMode = scheduleViewMode == 2

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Hero Status Card (Shown for today, tomorrow, or 48h combined)
        if (is48hMode || !isTomorrowSelected) {
            item {
                HeroStatusCard(
                    currentStatus = currentStatus,
                    queue = selectedQueue,
                    todaySchedule = todaySchedule,
                    tomorrowSchedule = tomorrowSchedule
                )
            }
        } else {
            // High-vibe Tomorrow Hero Status Card with live ticking countdown
            item {
                TomorrowHeroStatusCard(
                    schedule = schedule,
                    queue = selectedQueue,
                    tomorrowSchedule = tomorrowSchedule
                )
            }
        }

        // Official POE Schedule Photo Card
        item {
            val photoTitle = when {
                is48hMode -> "Офіційні графіки (Сьогодні та Завтра)"
                isTomorrowSelected -> "Офіційне фото зведеного графіка"
                else -> "Офіційне фото графіка (Черга $selectedQueue)"
            }
            val photoSubtitle = when {
                is48hMode -> "Бланки АТ «Полтаваобленерго» на обидва дні"
                isTomorrowSelected -> "Офіційний зведений бланк на всі черги ПОЕ"
                else -> "Оригінал бланка АТ «Полтаваобленерго»"
            }
            val imageUrl = if (isTomorrowSelected) {
                PoltavaOEDataFetcher.getAllQueuesTomorrowImageUrl()
            } else {
                PoltavaOEDataFetcher.getQueueScheduleImageUrl(selectedQueue)
            }
            OfficialPhotoActionCard(
                title = photoTitle,
                subtitle = photoSubtitle,
                badgeText = if (is48hMode) "48 годин" else if (isTomorrowSelected) "Всі черги" else "Черга $selectedQueue",
                onClick = {
                    onViewImage(
                        imageUrl,
                        if (isTomorrowSelected) "Зведений графік на завтра" else "Графік черги $selectedQueue",
                        "Офіційне фото АТ «Полтаваобленерго»"
                    )
                }
            )
        }

        if (is48hMode) {
            // 48-Hour Combined Overview Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                    )
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Огляд 48 годин",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(StatusLightOn))
                                Text(" Є", fontSize = 11.sp, modifier = Modifier.padding(start = 2.dp, end = 5.dp))
                                Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(StatusLightOff))
                                Text(" Немає", fontSize = 11.sp, modifier = Modifier.padding(start = 2.dp, end = 5.dp))
                                Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(StatusLightMaybe))
                                Text(" Можливо", fontSize = 11.sp, modifier = Modifier.padding(start = 2.dp))
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Stats side by side
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text("СЬОГОДНІ", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text("${todaySchedule.totalOnHours} год зі світлом", fontSize = 12.sp, color = StatusLightOn, fontWeight = FontWeight.SemiBold)
                                    Text("${todaySchedule.totalOffHours} год без світла", fontSize = 12.sp, color = StatusLightOff, fontWeight = FontWeight.SemiBold)
                                }
                            }

                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text("ЗАВТРА", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = AccentYellow)
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text("${tomorrowSchedule.totalOnHours} год зі світлом", fontSize = 12.sp, color = StatusLightOn, fontWeight = FontWeight.SemiBold)
                                    Text("${tomorrowSchedule.totalOffHours} год без світла", fontSize = 12.sp, color = StatusLightOff, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        if (todayDiff != null && todayDiff.segments.isNotEmpty()) {
                            ScheduleDiffBanner(
                                diff = todayDiff,
                                title = "Зміни на сьогодні",
                                onDismiss = { onDismissDiff(false) }
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                        }

                        Text("Стрічка на сьогодні:", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(4.dp))
                        HourlyStrip(
                            slots = todaySchedule.halfHourSlots,
                            previousSlots = todayDiff?.previousSlots,
                            currentHour = currentStatus.currentHour,
                            currentMinute = currentStatus.currentMinute,
                            highlightSlot = currentStatus.currentHour * 2 + (if (currentStatus.currentMinute >= 30) 1 else 0)
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        if (tomorrowDiff != null && tomorrowDiff.segments.isNotEmpty()) {
                            ScheduleDiffBanner(
                                diff = tomorrowDiff,
                                title = "Зміни на завтра",
                                onDismiss = { onDismissDiff(true) }
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                        }

                        Text("Стрічка на завтра:", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(4.dp))
                        HourlyStrip(
                            slots = tomorrowSchedule.halfHourSlots,
                            previousSlots = tomorrowDiff?.previousSlots,
                            highlightSlot = null
                        )
                    }
                }
            }

            // Unified Chronological Continuous Timeline of All 48h Intervals
            item {
                val combinedItems = remember(todaySchedule, tomorrowSchedule, currentStatus) {
                    PoltavaScheduleProvider.getCombined48HourSchedule(
                        todaySchedule,
                        tomorrowSchedule,
                        currentStatus.currentHour,
                        currentStatus.currentMinute
                    )
                }
                CombinedTimelineSection(items = combinedItems)
            }
        } else {
            // 24-hour Schedule Overview Card (Timeline + Daily Stats + 24-Hour Grid)
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                    )
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        // Header & Legend
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Графік на добу",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(StatusLightOn))
                                Text(" Є", fontSize = 11.sp, modifier = Modifier.padding(start = 2.dp, end = 5.dp))
                                Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(StatusLightOff))
                                Text(" Немає", fontSize = 11.sp, modifier = Modifier.padding(start = 2.dp, end = 5.dp))
                                Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(StatusLightMaybe))
                                Text(" Можливо", fontSize = 11.sp, modifier = Modifier.padding(start = 2.dp))
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Daily Stats Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(8.dp),
                                color = StatusLightOn.copy(alpha = 0.12f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 6.dp, horizontal = 2.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text("Зі світлом", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                    val onText = if (schedule.totalOnHours % 1.0 == 0.0) "${schedule.totalOnHours.toInt()} год" else "${schedule.totalOnHours} год"
                                    Text(onText, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = StatusLightOn, maxLines = 1)
                                }
                            }

                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(8.dp),
                                color = StatusLightOff.copy(alpha = 0.12f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 6.dp, horizontal = 2.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text("Без світла", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                    val offText = if (schedule.totalOffHours % 1.0 == 0.0) "${schedule.totalOffHours.toInt()} год" else "${schedule.totalOffHours} год"
                                    Text(offText, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = StatusLightOff, maxLines = 1)
                                    if (schedule.totalMaybeHours > 0) {
                                        val totalOutage = schedule.totalOffHours + schedule.totalMaybeHours
                                        val totalOutageText = if (totalOutage % 1.0 == 0.0) "${totalOutage.toInt()}" else "$totalOutage"
                                        Text(
                                            text = "разом ${totalOutageText}г",
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }

                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(8.dp),
                                color = StatusLightMaybe.copy(alpha = 0.12f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 6.dp, horizontal = 2.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text("Можливе", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                    val maybeText = if (schedule.totalMaybeHours % 1.0 == 0.0) "${schedule.totalMaybeHours.toInt()} год" else "${schedule.totalMaybeHours} год"
                                    Text(maybeText, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = StatusLightMaybe, maxLines = 1)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        if (scheduleDiff != null && scheduleDiff.segments.isNotEmpty()) {
                            ScheduleDiffBanner(
                                diff = scheduleDiff,
                                title = if (isTomorrowSelected) "Зміни в графіку на завтра" else "Графік змінено ПОЕ",
                                onDismiss = { onDismissDiff(isTomorrowSelected) }
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                        }

                        // 24-hour visual progress strip with hour ticks (+ visual previous vs current comparison)
                        HourlyStrip(
                            slots = schedule.halfHourSlots,
                            previousSlots = scheduleDiff?.previousSlots,
                            currentHour = if (!isTomorrowSelected) currentStatus.currentHour else -1,
                            currentMinute = if (!isTomorrowSelected) currentStatus.currentMinute else -1,
                            highlightSlot = if (!isTomorrowSelected) currentStatus.currentHour * 2 + (if (currentStatus.currentMinute >= 30) 1 else 0) else null
                        )

                        // Compact Outage & Turn-on Banner visible immediately without scrolling
                        val overviewOutageWindows = remember(schedule) { schedule.getOutageWindows() }
                        if (overviewOutageWindows.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0xFF1E1414),
                                border = BorderStroke(1.dp, StatusLightOff.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text("⚡️", fontSize = 13.sp)
                                            Spacer(modifier = Modifier.width(5.dp))
                                            Text(
                                                text = "Відключення та увімкнення:",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = StatusLightOff
                                            )
                                        }
                                        Text(
                                            text = "Гарантовано",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White.copy(alpha = 0.6f)
                                        )
                                    }
                                    overviewOutageWindows.forEach { win ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = "• ${win.timeRangeText}",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "(${win.durationText})",
                                                    fontSize = 11.sp,
                                                    color = Color.White.copy(alpha = 0.65f)
                                                )
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = StatusLightOn.copy(alpha = 0.18f),
                                                border = BorderStroke(1.dp, StatusLightOn.copy(alpha = 0.45f))
                                            ) {
                                                Text(
                                                    text = "💡 ${win.restoreTimeText}",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = StatusLightOn,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Погодинний стан (00:00 – 24:00):",
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (scheduleDiff != null && scheduleDiff.changedHourIndices.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = NeonCyan.copy(alpha = 0.15f),
                                    border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.5f))
                                ) {
                                    Text(
                                        text = "↻ Зміни (натисніть)",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = NeonCyan,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))

                        // 24-Hour Grid
                        HourlyGrid(
                            slots = schedule.halfHourSlots,
                            currentHour = if (!isTomorrowSelected) currentStatus.currentHour else null,
                            colorblindMode = colorblindMode,
                            scheduleDiff = scheduleDiff
                        )
                    }
                }
            }

            // Text Schedule Viewer & Copy Section
            item {
                TextScheduleCard(
                    queue = selectedQueue,
                    schedule = schedule,
                    isTomorrow = isTomorrowSelected,
                    showText = showTextSchedule,
                    onToggleShowText = onToggleTextSchedule
                )
            }

            // Outage Windows Section
            item {
                val outageWindows = schedule.getOutageWindows()
                OutageWindowsSection(
                    windows = outageWindows,
                    currentHour = currentStatus.currentHour,
                    currentMinute = currentStatus.currentMinute,
                    isTomorrow = isTomorrowSelected
                )
            }

            // Quick Switch to 48-Hour Continuous View Button
            item {
                Surface(
                    onClick = onSwitchTo48h,
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.DateRange,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Суцільний графік: Сьогодні + Завтра",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Усі відключення та періоди світла в одному неперервному списку",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // Official note footer
        item {
            Column(modifier = Modifier.padding(top = 8.dp)) {
                val tomorrowIsOfficial = PoltavaScheduleProvider.hasDynamicScheduleForDate(LocalDate.now().plusDays(1))
                val showOnlineSync = if (isTomorrowSelected) tomorrowIsOfficial else isOnlineSource
                if (showOnlineSync) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.CloudDone,
                            contentDescription = null,
                            tint = StatusLightOn,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Синхронізовано з сервером АТ «Полтаваобленерго»",
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusLightOn,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }
                Text(
                    text = schedule.notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun CombinedTimelineSection(
    items: List<CombinedScheduleItem>
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column {
            Text(
                text = "Повний ланцюжок відключень та світла",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "Усі періоди сьогодні та завтра у хронологічному порядку",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        items.forEach { item ->
            val isCurrent = item.isCurrentlyActive
            val isPast = item.isPast
            val itemColor = when {
                item.isOutage -> StatusLightOff
                item.isMaybe -> StatusLightMaybe
                else -> StatusLightOn
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isCurrent) {
                        itemColor.copy(alpha = 0.18f)
                    } else if (isPast) {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    }
                ),
                border = if (isCurrent) {
                    BorderStroke(2.dp, itemColor)
                } else if (!isPast) {
                    BorderStroke(1.dp, itemColor.copy(alpha = 0.35f))
                } else null
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (isPast) Color.Gray else itemColor,
                            modifier = Modifier.size(10.dp)
                        ) {}
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = item.timeRangeText,
                                    fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = if (isPast) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f) else MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (item.isCrossMidnight) AccentYellow.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceVariant
                                ) {
                                    Text(
                                        text = item.dayLabel,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (item.isCrossMidnight) AccentYellow else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = when {
                                    item.isOutage -> "${item.durationText} без світла"
                                    item.isMaybe -> "${item.durationText} можливе відключення"
                                    else -> "${item.durationText} зі світлом"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (isPast) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f) else itemColor
                            )
                        }
                    }

                    if (isCurrent) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = itemColor,
                            contentColor = Color.Black
                        ) {
                            Text(
                                text = "ЗАРАЗ",
                                fontWeight = FontWeight.Black,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    } else if (isPast) {
                        Text(
                            text = "минуло",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun UpcomingMiniEventsStrip(
    upcomingItems: List<CombinedScheduleItem>,
    currentStatus: CurrentStatusInfo,
    modifier: Modifier = Modifier
) {
    if (upcomingItems.isEmpty()) return

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "НАЙБЛИЖЧІ ПОДІЇ",
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            HorizontalDivider(
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.15f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            upcomingItems.take(3).forEachIndexed { index, item ->
                val isNow = index == 0 && item.isCurrentlyActive
                val cardColor = when {
                    item.isOutage -> StatusLightOff
                    item.isMaybe -> StatusLightMaybe
                    else -> StatusLightOn
                }

                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    color = if (isNow) cardColor.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                    border = BorderStroke(
                        width = if (isNow) 1.5.dp else 1.dp,
                        color = if (isNow) cardColor.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val badgeText = when {
                            isNow -> "ЗАРАЗ"
                            index == 1 -> "ДАЛІ"
                            else -> "ПОТІМ"
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isNow) cardColor else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (isNow) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                        ) {
                            Text(
                                text = badgeText,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.5.sp,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = item.timeRangeText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )

                        Spacer(modifier = Modifier.height(2.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(cardColor)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = when {
                                    item.isOutage -> "Без світла"
                                    item.isMaybe -> "Можливо"
                                    else -> "Світло є"
                                },
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                color = cardColor,
                                maxLines = 1
                            )
                        }

                        val remainingShort = if (currentStatus.minutesUntilNextChange >= 60) {
                            "${currentStatus.minutesUntilNextChange / 60}г ${currentStatus.minutesUntilNextChange % 60}хв"
                        } else {
                            "${currentStatus.minutesUntilNextChange} хв"
                        }

                        Text(
                            text = if (isNow) "ще $remainingShort" else item.durationText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TomorrowUpcomingMiniEventsStrip(
    windows: List<OutageWindow>,
    schedule: DaySchedule,
    modifier: Modifier = Modifier
) {
    val intervals = remember(schedule) { schedule.getIntervals() }
    if (intervals.isEmpty()) return

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "РОЗКЛАД НА ЗАВТРА (ПЕРШІ ПЕРІОДИ)",
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            HorizontalDivider(
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.15f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            intervals.take(3).forEachIndexed { index, interval ->
                val isOutage = interval.status == SlotStatus.OFF
                val cardColor = interval.status.color
                val badgeText = when (index) {
                    0 -> "00:00"
                    1 -> "ДАЛІ"
                    else -> "ПОТІМ"
                }

                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, cardColor.copy(alpha = 0.35f))
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ) {
                            Text(
                                text = badgeText,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.5.sp,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = interval.timeRangeText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )

                        Spacer(modifier = Modifier.height(2.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(cardColor)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = if (isOutage) "Без світла" else "Світло є",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                color = cardColor,
                                maxLines = 1
                            )
                        }

                        Text(
                            text = interval.durationText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun HeroStatusCard(
    currentStatus: CurrentStatusInfo,
    queue: String,
    todaySchedule: DaySchedule? = null,
    tomorrowSchedule: DaySchedule? = null
) {
    val statusColor = currentStatus.status.color
    val isLightOn = currentStatus.status == SlotStatus.ON

    // Live pulsing current animation ("ефект живого струму")
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )
    val auraGlow by infiniteTransition.animateFloat(
        initialValue = 0.10f,
        targetValue = 0.24f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "auraGlow"
    )

    val upcomingItems = remember(todaySchedule, tomorrowSchedule, currentStatus) {
        if (todaySchedule != null && tomorrowSchedule != null) {
            val allItems = PoltavaScheduleProvider.getCombined48HourSchedule(
                todaySchedule,
                tomorrowSchedule,
                currentStatus.currentHour,
                currentStatus.currentMinute
            )
            val activeIndex = allItems.indexOfFirst { it.isCurrentlyActive }.coerceAtLeast(0)
            allItems.drop(activeIndex).take(3)
        } else {
            emptyList()
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
        ),
        border = BorderStroke(
            1.5.dp,
            Brush.verticalGradient(
                listOf(
                    statusColor.copy(alpha = pulseAlpha * 0.7f),
                    statusColor.copy(alpha = 0.15f)
                )
            )
        )
    ) {
        Box(modifier = Modifier.fillMaxWidth().clipToBounds()) {
            // Ambient Radial Glow behind the countdown
            Box(
                modifier = Modifier
                    .size(260.dp)
                    .align(Alignment.TopCenter)
                    .graphicsLayer {
                        scaleX = pulseScale
                        scaleY = pulseScale
                    }
                    .background(
                        Brush.radialGradient(
                            listOf(statusColor.copy(alpha = auraGlow), Color.Transparent)
                        )
                    )
            )

            // Tech Watermark Silhouette Icon in the corner
            Icon(
                imageVector = if (isLightOn) Icons.Default.Lightbulb else Icons.Default.ElectricBolt,
                contentDescription = null,
                tint = statusColor.copy(alpha = 0.07f),
                modifier = Modifier
                    .size(130.dp)
                    .align(Alignment.TopEnd)
                    .offset(x = 24.dp, y = (-12).dp)
                    .rotate(if (isLightOn) -12f else 15f)
            )

            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top Status Header with Animated Double-Ring Reactor Core
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = statusColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        // Pulsing outer aura ring
                        Box(
                            modifier = Modifier.size(14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = pulseScale
                                        scaleY = pulseScale
                                        alpha = pulseAlpha
                                    }
                                    .clip(CircleShape)
                                    .background(statusColor.copy(alpha = 0.4f))
                            )
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(statusColor)
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Text(
                            text = currentStatus.status.title.uppercase(),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp,
                            letterSpacing = 1.sp,
                            color = statusColor
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // High-tech Digital Countdown Timer
                Text(
                    text = currentStatus.formattedClockCountdown,
                    fontWeight = FontWeight.Black,
                    fontSize = 38.sp,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    letterSpacing = (-0.5).sp,
                    color = statusColor,
                    maxLines = 1,
                    softWrap = false
                )

                val timerLabel = when {
                    currentStatus.status == SlotStatus.OFF && currentStatus.hasIntermediateMaybe ->
                        "залишилось до увімкнення світла (далі можливе)"
                    currentStatus.status == SlotStatus.OFF ->
                        "залишилось до увімкнення світла"
                    currentStatus.status == SlotStatus.ON && currentStatus.nextStatus == SlotStatus.MAYBE ->
                        "до можливого відключення"
                    currentStatus.status == SlotStatus.ON ->
                        "залишилось до відключення"
                    currentStatus.status == SlotStatus.MAYBE ->
                        "до гарантованого світла"
                    else -> "до зміни стану"
                }

                Text(
                    text = timerLabel,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
                )

                // Subtitle: Time Target Pill
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.3f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = null,
                            tint = statusColor,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = when {
                                currentStatus.status == SlotStatus.OFF && currentStatus.hasIntermediateMaybe ->
                                    "💡 Увімкнення о ${currentStatus.nextChangeTimeFormatted} • 🟡 Жовта зона до ${currentStatus.guaranteedLightTimeFormatted}"
                                currentStatus.status == SlotStatus.OFF ->
                                    "💡 Увімкнення о ${currentStatus.nextChangeTimeFormatted}"
                                currentStatus.status == SlotStatus.ON && currentStatus.nextStatus == SlotStatus.MAYBE ->
                                    "до можливого відключення • о ${currentStatus.nextChangeTimeFormatted}"
                                currentStatus.status == SlotStatus.ON ->
                                    "до відключення • о ${currentStatus.nextChangeTimeFormatted}"
                                else ->
                                    "до гарантованого світла • о ${currentStatus.nextChangeTimeFormatted}"
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Upcoming Events Strip ("Швидкий ланцюжок")
                UpcomingMiniEventsStrip(
                    upcomingItems = upcomingItems,
                    currentStatus = currentStatus
                )
            }
        }
    }
}

@Composable
fun TomorrowHeroStatusCard(
    schedule: DaySchedule,
    queue: String,
    tomorrowSchedule: DaySchedule? = null
) {
    val tomorrowDate = remember { LocalDate.now().plusDays(1) }
    val isOfficial = remember { PoltavaScheduleProvider.hasDynamicScheduleForDate(tomorrowDate) }
    val windows = schedule.getOutageWindows()
    val firstWindow = windows.firstOrNull()

    // Smooth per-second live ticker for countdown until tomorrow begins (00:00)
    var currentTime by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            currentTime = LocalDateTime.now()
        }
    }

    val targetMidnight = remember(tomorrowDate) {
        LocalDateTime.of(tomorrowDate, LocalTime.MIDNIGHT)
    }

    val duration = Duration.between(currentTime, targetMidnight)
    val totalSeconds = duration.seconds.coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    val formattedClock = String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)

    val startsWithLight = schedule.halfHourSlots.firstOrNull() == SlotStatus.ON
    val heroColor = when {
        windows.isEmpty() -> StatusLightOn
        !startsWithLight -> StatusLightOff
        else -> StatusLightOn
    }

    // Live pulsing current animation
    val infiniteTransition = rememberInfiniteTransition(label = "pulseTomorrow")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlphaT"
    )
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScaleT"
    )
    val auraGlow by infiniteTransition.animateFloat(
        initialValue = 0.10f,
        targetValue = 0.24f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "auraGlowT"
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
        ),
        border = BorderStroke(
            1.5.dp,
            Brush.verticalGradient(
                listOf(
                    heroColor.copy(alpha = pulseAlpha * 0.7f),
                    heroColor.copy(alpha = 0.15f)
                )
            )
        )
    ) {
        Box(modifier = Modifier.fillMaxWidth().clipToBounds()) {
            // Ambient Radial Glow
            Box(
                modifier = Modifier
                    .size(260.dp)
                    .align(Alignment.TopCenter)
                    .graphicsLayer {
                        scaleX = pulseScale
                        scaleY = pulseScale
                    }
                    .background(
                        Brush.radialGradient(
                            listOf(heroColor.copy(alpha = auraGlow), Color.Transparent)
                        )
                    )
            )

            // Tech Watermark Silhouette Icon
            Icon(
                imageVector = if (startsWithLight) Icons.Default.Lightbulb else Icons.Default.ElectricBolt,
                contentDescription = null,
                tint = heroColor.copy(alpha = 0.07f),
                modifier = Modifier
                    .size(130.dp)
                    .align(Alignment.TopEnd)
                    .offset(x = 24.dp, y = (-12).dp)
                    .rotate(if (startsWithLight) -12f else 15f)
            )

            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val firstTimeFormatted = if (firstWindow != null) String.format(Locale.US, "%02d:%02d", firstWindow.startHour, firstWindow.startMinute) else "24:00"

                // Top Badge: Status at start of tomorrow
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = heroColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, heroColor.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier.size(14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = pulseScale
                                        scaleY = pulseScale
                                        alpha = pulseAlpha
                                    }
                                    .clip(CircleShape)
                                    .background(heroColor.copy(alpha = 0.4f))
                            )
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(heroColor)
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Text(
                            text = when {
                                windows.isEmpty() -> "ВЕСЬ ДЕНЬ ЗІ СВІТЛОМ"
                                startsWithLight -> "ПОЧАТОК ДОБИ ЗІ СВІТЛОМ (ДО $firstTimeFormatted)"
                                else -> "ПОЧАТОК ДОБИ БЕЗ СВІТЛА"
                            },
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp,
                            letterSpacing = 0.5.sp,
                            color = heroColor
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Digital Countdown Clock to start of tomorrow
                Text(
                    text = formattedClock,
                    fontWeight = FontWeight.Black,
                    fontSize = 38.sp,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    letterSpacing = (-0.5).sp,
                    color = heroColor,
                    maxLines = 1,
                    softWrap = false
                )

                // Subtitle
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, heroColor.copy(alpha = 0.3f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = null,
                            tint = heroColor,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "до початку завтра (до 00:00)",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Tomorrow Upcoming Mini Events Strip
                TomorrowUpcomingMiniEventsStrip(
                    windows = windows,
                    schedule = schedule
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Source status badge
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isOfficial) Icons.Default.CloudDone else Icons.Default.Sync,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp),
                            tint = if (isOfficial) StatusLightOn else AccentYellow
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (isOfficial) {
                                "Офіційний графік ПОЕ"
                            } else {
                                "Прогноз за ротацією ПОЕ"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (isOfficial) StatusLightOn else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ScheduleDiffBanner(
    diff: ScheduleDiffInfo,
    title: String = "Графік змінено ПОЕ",
    onDismiss: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF0F1D2E),
        border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xFF0E2238),
                            Color(0xFF151E30)
                        )
                    )
                )
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = NeonCyan.copy(alpha = 0.18f),
                        modifier = Modifier.size(26.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Sync,
                                contentDescription = null,
                                tint = NeonCyan,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = title,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = NeonCyan
                        )
                        if (!diff.changedAtLabel.isNullOrBlank()) {
                            Text(
                                text = "Оновлено: ${diff.changedAtLabel}",
                                fontSize = 10.sp,
                                color = Color.White.copy(alpha = 0.65f)
                            )
                        }
                    }
                }

                Surface(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(8.dp),
                    color = Color.White.copy(alpha = 0.08f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Сховати зміни",
                            tint = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "Ок",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.75f)
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                diff.segments.forEach { seg ->
                    val rowBg = when {
                        seg.isWorse -> Color(0xFF2B141A)
                        seg.isBetter -> Color(0xFF0E291D)
                        else -> Color(0xFF282012)
                    }
                    val rowBorder = when {
                        seg.isWorse -> StatusLightOff.copy(alpha = 0.40f)
                        seg.isBetter -> StatusLightOn.copy(alpha = 0.40f)
                        else -> AccentYellow.copy(alpha = 0.35f)
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(9.dp),
                        color = rowBg,
                        border = BorderStroke(1.dp, rowBorder)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = seg.timeRangeText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                // Old status badge
                                Surface(
                                    shape = RoundedCornerShape(5.dp),
                                    color = seg.oldStatus.color.copy(alpha = 0.16f)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(seg.oldStatus.color)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = seg.oldStatus.shortTitle,
                                            fontSize = 10.sp,
                                            color = Color.White.copy(alpha = 0.75f),
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }

                                Text(
                                    text = "→",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NeonCyan
                                )

                                // New status badge
                                Surface(
                                    shape = RoundedCornerShape(5.dp),
                                    color = seg.newStatus.color.copy(alpha = 0.25f),
                                    border = BorderStroke(1.dp, seg.newStatus.color.copy(alpha = 0.6f))
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(seg.newStatus.color)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = seg.newStatus.shortTitle,
                                            fontSize = 10.sp,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HourlyStrip(
    slots: List<SlotStatus>,
    previousSlots: List<SlotStatus>? = null,
    highlightSlot: Int? = null,
    showCurrentTimeMarker: Boolean = true,
    currentHour: Int = -1,
    currentMinute: Int = -1
) {
    val currentMinuteOfDay = if (currentHour >= 0 && currentMinute >= 0) {
        currentHour * 60 + currentMinute
    } else {
        val now = LocalTime.now()
        now.hour * 60 + now.minute
    }
    val currentFraction = (currentMinuteOfDay / 1440f).coerceIn(0f, 1f)
    val hasDiffBar = previousSlots != null && previousSlots.size == 48 && previousSlots != slots

    Column(modifier = Modifier.fillMaxWidth()) {
        if (hasDiffBar && previousSlots != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Було раніше:",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.55f)
                )
                Text(
                    text = "Блакитна лінія — змінені години",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = NeonCyan
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFF1A1A22))
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val totalSlots = 48
                    val slotWidth = size.width / totalSlots
                    for (i in 0 until totalSlots) {
                        val oldStatus = previousSlots.getOrElse(i) { SlotStatus.ON }
                        val x = i * slotWidth
                        drawRect(
                            color = oldStatus.color.copy(alpha = 0.50f),
                            topLeft = Offset(x, 0f),
                            size = Size(slotWidth + 0.5f, size.height)
                        )
                    }
                    for (hour in 1..23) {
                        val x = hour * 2 * slotWidth
                        if (hour % 6 == 0) {
                            drawLine(
                                color = Color.White.copy(alpha = 0.35f),
                                start = Offset(x, 0f),
                                end = Offset(x, size.height),
                                strokeWidth = 1.dp.toPx()
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Актуально зараз:",
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = AccentYellow
            )
            Spacer(modifier = Modifier.height(2.dp))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF1E1E24))
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val totalSlots = 48
                val slotWidth = size.width / totalSlots

                // 1. Draw contiguous colored slots
                for (i in 0 until totalSlots) {
                    val status = slots.getOrElse(i) { SlotStatus.ON }
                    val x = i * slotWidth
                    drawRect(
                        color = status.color,
                        topLeft = Offset(x, 0f),
                        size = Size(slotWidth + 0.5f, size.height)
                    )
                    // Highlight changed slot with crisp NeonCyan top accent band
                    if (hasDiffBar && previousSlots != null && previousSlots.getOrNull(i) != status) {
                        drawRect(
                            color = NeonCyan,
                            topLeft = Offset(x, 0f),
                            size = Size(slotWidth + 0.5f, 3.dp.toPx())
                        )
                    }
                }

                // 2. Draw subtle vertical dividers at each hour (every 2 slots)
                for (hour in 1..23) {
                    val x = hour * 2 * slotWidth
                    val isQuarter = hour % 6 == 0 // every 6 hours (06, 12, 18)
                    val isThreeHour = hour % 3 == 0 // every 3 hours (03, 09, 15, 21)

                    val dividerColor = when {
                        isQuarter -> Color.White.copy(alpha = 0.65f)
                        isThreeHour -> Color.White.copy(alpha = 0.35f)
                        else -> Color.Black.copy(alpha = 0.20f)
                    }

                    val dividerWidth = if (isQuarter) 2.dp.toPx() else if (isThreeHour) 1.dp.toPx() else 0.5.dp.toPx()

                    drawLine(
                        color = dividerColor,
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = dividerWidth
                    )
                }

                // 3. Current time laser needle
                if (showCurrentTimeMarker && highlightSlot != null) {
                    val markerX = size.width * currentFraction

                    // Outer laser glow
                    drawLine(
                        color = Color.White.copy(alpha = 0.35f),
                        start = Offset(markerX, 0f),
                        end = Offset(markerX, size.height),
                        strokeWidth = 6.dp.toPx()
                    )

                    // Sharp laser needle
                    drawLine(
                        color = Color.White,
                        start = Offset(markerX, 0f),
                        end = Offset(markerX, size.height),
                        strokeWidth = 2.dp.toPx()
                    )

                    // Pin dots at top and bottom
                    drawCircle(
                        color = Color.White,
                        radius = 2.5.dp.toPx(),
                        center = Offset(markerX, 2.5.dp.toPx())
                    )
                    drawCircle(
                        color = Color.White,
                        radius = 2.5.dp.toPx(),
                        center = Offset(markerX, size.height - 2.5.dp.toPx())
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Time labels below the bar: aligned with the 4 quarters of the day (00:00, 06:00, 12:00, 18:00, 24:00)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            listOf("00:00", "06:00", "12:00", "18:00", "24:00").forEach { hourStr ->
                Text(
                    text = hourStr,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun HourlyGrid(
    slots: List<SlotStatus>,
    currentHour: Int?,
    colorblindMode: Boolean = false,
    scheduleDiff: ScheduleDiffInfo? = null
) {
    val changedHours = remember(scheduleDiff) { scheduleDiff?.changedHourIndices ?: emptySet() }
    var inspectedHour by remember(slots, scheduleDiff) { mutableStateOf<Int?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val periods = listOf(
            "🌙 Ніч (00–06)" to (0..5),
            "🌅 Ранок (06–12)" to (6..11),
            "☀️ День (12–18)" to (12..17),
            "🌆 Вечір (18–24)" to (18..23)
        )

        periods.forEach { (periodTitle, hourRange) ->
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = periodTitle,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.75f)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    hourRange.forEach { hour ->
                        val s1 = slots.getOrElse(hour * 2) { SlotStatus.ON }
                        val s2 = slots.getOrElse(hour * 2 + 1) { SlotStatus.ON }
                        val isCurrent = currentHour == hour
                        val isChanged = hour in changedHours
                        val oldS1 = if (isChanged) scheduleDiff?.previousSlots?.getOrNull(hour * 2) else null
                        val oldS2 = if (isChanged) scheduleDiff?.previousSlots?.getOrNull(hour * 2 + 1) else null

                        val isFullyOn = s1 == SlotStatus.ON && s2 == SlotStatus.ON
                        val isFullyOff = s1 == SlotStatus.OFF && s2 == SlotStatus.OFF

                        val cellBg = when {
                            colorblindMode && isFullyOff -> Color(0xFF381414)
                            colorblindMode && isFullyOn -> Color(0xFF10361F)
                            colorblindMode -> Color(0xFF3B2E14)
                            isFullyOff -> Color(0xFF2E1717)
                            isFullyOn -> Color(0xFF102619)
                            else -> Color(0xFF2C2210)
                        }

                        val cellBorder = when {
                            inspectedHour == hour -> BorderStroke(2.dp, Color.White)
                            isCurrent -> BorderStroke(2.dp, AccentYellow)
                            isChanged -> BorderStroke(1.6.dp, NeonCyan)
                            colorblindMode && isFullyOff -> BorderStroke(1.5.dp, StatusLightOff)
                            colorblindMode && isFullyOn -> BorderStroke(1.5.dp, StatusLightOn)
                            colorblindMode -> BorderStroke(1.5.dp, StatusLightMaybe)
                            isFullyOff -> BorderStroke(1.dp, StatusLightOff.copy(alpha = 0.35f))
                            isFullyOn -> BorderStroke(1.dp, StatusLightOn.copy(alpha = 0.25f))
                            else -> BorderStroke(1.dp, StatusLightMaybe.copy(alpha = 0.35f))
                        }

                        Surface(
                            onClick = {
                                if (isChanged) {
                                    inspectedHour = if (inspectedHour == hour) null else hour
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(if (colorblindMode || isChanged) 54.dp else 46.dp),
                            shape = RoundedCornerShape(8.dp),
                            color = cellBg,
                            border = cellBorder
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(vertical = 4.dp, horizontal = 2.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = String.format(Locale.US, "%02d", hour),
                                        fontSize = 11.sp,
                                        fontWeight = if (isCurrent || isChanged) FontWeight.ExtraBold else FontWeight.Bold,
                                        color = when {
                                            isCurrent -> AccentYellow
                                            isChanged -> NeonCyan
                                            else -> Color.White.copy(alpha = 0.9f)
                                        }
                                    )

                                    if (colorblindMode) {
                                        val glyph = when {
                                            isFullyOff -> "✕"
                                            isFullyOn -> "✓"
                                            else -> "?"
                                        }
                                        val glyphColor = when {
                                            isFullyOff -> StatusLightOff
                                            isFullyOn -> StatusLightOn
                                            else -> StatusLightMaybe
                                        }
                                        Text(
                                            text = glyph,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = glyphColor,
                                            lineHeight = 12.sp
                                        )
                                    }

                                    // If hour changed, show thin "was" micro-bar right above the current pill bar
                                    if (isChanged && oldS1 != null && oldS2 != null) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth(0.85f)
                                                .height(2.dp)
                                                .clip(RoundedCornerShape(1.dp))
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxHeight()
                                                    .background(oldS1.color.copy(alpha = 0.45f))
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxHeight()
                                                    .background(oldS2.color.copy(alpha = 0.45f))
                                            )
                                        }
                                    }

                                    // Dual segment pill indicator for the 2 half-hours
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth(0.85f)
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                                .background(s1.color)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                                .background(s2.color)
                                        )
                                    }

                                    if (isCurrent) {
                                        Text(
                                            text = "ЗАРАЗ",
                                            fontSize = 7.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = AccentYellow,
                                            lineHeight = 7.sp
                                        )
                                    }
                                }

                                // Top-right cyan change badge ↻
                                if (isChanged) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(2.dp)
                                            .size(11.dp)
                                            .clip(CircleShape)
                                            .background(NeonCyan.copy(alpha = 0.22f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "↻",
                                            fontSize = 8.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = NeonCyan,
                                            lineHeight = 8.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Detailed inspection box when user taps any changed hour cell
        val activeInspected = inspectedHour
        if (activeInspected != null && activeInspected in changedHours && scheduleDiff != null) {
            val hStr = String.format(Locale.US, "%02d", activeInspected)
            val nextHStr = String.format(Locale.US, "%02d", activeInspected + 1)
            val old1 = scheduleDiff.previousSlots.getOrElse(activeInspected * 2) { SlotStatus.ON }
            val old2 = scheduleDiff.previousSlots.getOrElse(activeInspected * 2 + 1) { SlotStatus.ON }
            val new1 = slots.getOrElse(activeInspected * 2) { SlotStatus.ON }
            val new2 = slots.getOrElse(activeInspected * 2 + 1) { SlotStatus.ON }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFF0E2034),
                border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.6f))
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "↻ Зміна для години $hStr:00 – $nextHStr:00",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = NeonCyan
                    )
                    if (old1 != new1) {
                        Text(
                            text = "• $hStr:00–$hStr:30: було «${old1.shortTitle}» → стало «${new1.shortTitle}»",
                            fontSize = 11.sp,
                            color = Color.White
                        )
                    }
                    if (old2 != new2) {
                        Text(
                            text = "• $hStr:30–$nextHStr:00: було «${old2.shortTitle}» → стало «${new2.shortTitle}»",
                            fontSize = 11.sp,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun OutageWindowsSection(
    windows: List<OutageWindow>,
    currentHour: Int,
    currentMinute: Int,
    isTomorrow: Boolean
) {
    val currentMinutesOfDay = currentHour * 60 + currentMinute

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column {
            Text(
                text = "Години відключень світла",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = if (windows.isEmpty()) "Відключень за графіком немає" else "Періоди, коли електроенергія буде відсутня",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (windows.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = StatusLightOn.copy(alpha = 0.12f)),
                border = BorderStroke(1.dp, StatusLightOn.copy(alpha = 0.3f))
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("🟢", fontSize = 18.sp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (isTomorrow) "Завтра електроенергія постачається безперервно!" else "Сьогодні електроенергія постачається безперервно!",
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        } else {
            windows.forEachIndexed { index, window ->
                val startMins = window.startHour * 60 + window.startMinute
                val endMins = window.endHour * 60 + window.endMinute
                val fullEndMins = if (window.maybeEndHour != null && window.maybeEndMinute != null) {
                    window.maybeEndHour * 60 + window.maybeEndMinute
                } else {
                    endMins
                }

                val isFirstTomorrow = isTomorrow && index == 0
                val isPast = !isTomorrow && currentMinutesOfDay >= fullEndMins
                val isCurrentGuaranteed = !isTomorrow && (currentMinutesOfDay in startMins until endMins)
                val isCurrentMaybe = !isTomorrow && (currentMinutesOfDay in endMins until fullEndMins)
                val isCurrent = isCurrentGuaranteed || isCurrentMaybe

                val themeOffColor = if (window.isPurelyMaybe) StatusLightMaybe else StatusLightOff

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = when {
                            isCurrentGuaranteed -> Color(0xFF331616)
                            isCurrentMaybe -> Color(0xFF2E2412)
                            isFirstTomorrow -> Color(0xFF231E12)
                            isPast -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                        }
                    ),
                    border = BorderStroke(
                        if (isCurrent || isFirstTomorrow) 1.5.dp else 1.dp,
                        when {
                            isCurrentGuaranteed -> StatusLightOff
                            isCurrentMaybe -> StatusLightMaybe
                            isFirstTomorrow -> AccentYellow.copy(alpha = 0.8f)
                            isPast -> MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)
                            else -> themeOffColor.copy(alpha = 0.4f)
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = when {
                                    isCurrentGuaranteed -> StatusLightOff
                                    isCurrentMaybe -> StatusLightMaybe
                                    isFirstTomorrow -> AccentYellow
                                    isPast -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
                                    window.isPurelyMaybe -> StatusLightMaybe
                                    else -> StatusLightOff.copy(alpha = 0.8f)
                                },
                                modifier = Modifier.size(10.dp)
                            ) {}

                            Spacer(modifier = Modifier.width(12.dp))

                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = window.timeRangeText,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (isPast) MaterialTheme.colorScheme.onSurfaceVariant else Color.White
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (isFirstTomorrow) AccentYellow.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f)
                                    ) {
                                        Text(
                                            text = window.durationText,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isFirstTomorrow) AccentYellow else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = window.detailsText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isPast) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f) else Color(0xFFD0D0D0),
                                    fontSize = 12.sp
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        // Status Badge
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = when {
                                isCurrentGuaranteed -> StatusLightOff.copy(alpha = 0.2f)
                                isCurrentMaybe -> StatusLightMaybe.copy(alpha = 0.25f)
                                isFirstTomorrow -> AccentYellow.copy(alpha = 0.25f)
                                isPast -> MaterialTheme.colorScheme.surfaceVariant
                                window.isPurelyMaybe -> StatusLightMaybe.copy(alpha = 0.18f)
                                else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                            }
                        ) {
                            Text(
                                text = when {
                                    isCurrentGuaranteed -> "⚡️ ВІДКЛЮЧЕННЯ"
                                    isCurrentMaybe -> "🟡 МОЖЛИВЕ"
                                    isFirstTomorrow -> "⚡️ ПЕРШЕ"
                                    isPast -> "✓ Минуло"
                                    window.isPurelyMaybe -> "🟡 Можливо"
                                    else -> "Очікується"
                                },
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = when {
                                    isCurrentGuaranteed -> StatusLightOff
                                    isCurrentMaybe -> StatusLightMaybe
                                    isFirstTomorrow -> AccentYellow
                                    isPast -> MaterialTheme.colorScheme.onSurfaceVariant
                                    window.isPurelyMaybe -> StatusLightMaybe
                                    else -> MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun IntervalCard(interval: TimeInterval) {
    val statusColor = interval.status.color
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = statusColor.copy(alpha = 0.08f)
        ),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.3f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = statusColor,
                    modifier = Modifier.size(10.dp)
                ) {}
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = interval.timeRangeText,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = interval.status.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = statusColor.copy(alpha = 0.18f)
            ) {
                Text(
                    text = interval.status.shortTitle,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = statusColor,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun AllQueuesTab(
    viewModel: MainScreenViewModel,
    isTomorrowSelected: Boolean,
    currentSelectedQueue: String,
    onSelectQueue: (String) -> Unit,
    onViewImage: (String, String, String) -> Unit = { _, _, _ -> }
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Огляд усіх черг Полтави",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = if (isTomorrowSelected) "Прогноз на завтра за плановою добовою ротацією черг" else "Поточний офіційний розклад на сьогодні",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Official summary photo action card (HA-LIGHY parity: gpv-all-today.png / gpv-all-tomorrow.png)
        item {
            val isTomorrow = isTomorrowSelected
            val allImageUrl = if (isTomorrow) {
                PoltavaOEDataFetcher.getAllQueuesTomorrowImageUrl()
            } else {
                PoltavaOEDataFetcher.getAllQueuesTodayImageUrl()
            }
            OfficialPhotoActionCard(
                title = if (isTomorrow) "Офіційне фото зведеного графіка на завтра" else "Офіційне фото зведеного графіка на сьогодні",
                subtitle = "Оригінал бланка на всі 6 черг (12 підчерг) АТ «Полтаваобленерго»",
                badgeText = "Зведене фото",
                onClick = {
                    onViewImage(
                        allImageUrl,
                        if (isTomorrow) "Зведений графік на завтра (Всі черги)" else "Зведений графік на сьогодні (Всі черги)",
                        "Офіційне фото АТ «Полтаваобленерго»"
                    )
                }
            )
        }

        items(PoltavaScheduleProvider.MAIN_QUEUES) { mainQueue ->
            val sub1 = "$mainQueue.1"
            val sub2 = "$mainQueue.2"
            val schedule1 = viewModel.getScheduleForOtherQueue(sub1, isTomorrowSelected)
            val schedule2 = viewModel.getScheduleForOtherQueue(sub2, isTomorrowSelected)

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Черга $mainQueue",
                            fontWeight = FontWeight.ExtraBold,
                            style = MaterialTheme.typography.titleMedium
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Subqueue .1
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Підчерга $sub1",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            if (schedule1.officialCardIntervals.isNotEmpty()) {
                                Text(
                                    text = schedule1.officialCardIntervals.joinToString(" • "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        IconButton(
                            onClick = {
                                onViewImage(
                                    PoltavaOEDataFetcher.getQueueScheduleImageUrl(sub1),
                                    "Графік підчерги $sub1",
                                    "Оригінал бланка АТ «Полтаваобленерго»"
                                )
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Image,
                                contentDescription = "Фото $sub1",
                                tint = AccentYellow,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        val isSelected1 = currentSelectedQueue == sub1
                        Button(
                            onClick = { onSelectQueue(sub1) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isSelected1) AccentYellow else MaterialTheme.colorScheme.primary,
                                contentColor = if (isSelected1) Color.Black else MaterialTheme.colorScheme.onPrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(if (isSelected1) "✓ Обрано" else "Обрати $sub1", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    HourlyStrip(slots = schedule1.halfHourSlots, highlightSlot = null)

                    Spacer(modifier = Modifier.height(16.dp))

                    // Subqueue .2
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Підчерга $sub2",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            if (schedule2.officialCardIntervals.isNotEmpty()) {
                                Text(
                                    text = schedule2.officialCardIntervals.joinToString(" • "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        IconButton(
                            onClick = {
                                onViewImage(
                                    PoltavaOEDataFetcher.getQueueScheduleImageUrl(sub2),
                                    "Графік підчерги $sub2",
                                    "Оригінал бланка АТ «Полтаваобленерго»"
                                )
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Image,
                                contentDescription = "Фото $sub2",
                                tint = AccentYellow,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        val isSelected2 = currentSelectedQueue == sub2
                        Button(
                            onClick = { onSelectQueue(sub2) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isSelected2) AccentYellow else MaterialTheme.colorScheme.primary,
                                contentColor = if (isSelected2) Color.Black else MaterialTheme.colorScheme.onPrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(if (isSelected2) "✓ Обрано" else "Обрати $sub2", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    HourlyStrip(slots = schedule2.halfHourSlots, highlightSlot = null)
                }
            }
        }
    }
}

@Composable
fun NotificationsTab(
    settings: NotificationSettings,
    selectedQueue: String,
    onUpdateSettings: (NotificationSettings) -> Unit,
    onTestNotification: () -> Unit,
    onToggleColorblind: (Boolean) -> Unit = {}
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                text = "Налаштування сповіщень",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleLarge
            )
        }

        // Master Toggle
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Увімкнути сповіщення",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Автоматичні нагадування за графіком вашої черги",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.enabled,
                        onCheckedChange = { onUpdateSettings(settings.copy(enabled = it)) }
                    )
                }
            }
        }

        if (settings.enabled) {
            // Card 1: Відключення світла (Вимкнення)
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.PowerOff,
                                contentDescription = null,
                                tint = StatusLightOff,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Відключення світла (Вимкнення)",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Advance outage warning
                        Text(
                            text = "Попереджати завчасно до вимкнення",
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "Надіслати нагадування перед початком відключення",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(15 to "15 хв", 30 to "30 хв", 60 to "1 год").forEach { (mins, label) ->
                                FilterChip(
                                    selected = settings.leadMinutes == mins,
                                    onClick = { onUpdateSettings(settings.copy(leadMinutes = mins)) },
                                    label = { Text(label) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                        Spacer(modifier = Modifier.height(14.dp))

                        // Exact moment of outage
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Сповіщати в момент вимкнення",
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = "Рівно о зазначеній годині (наприклад, о 16:00: «Світло вимкнено»)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.notifyAtOutageTime,
                                onCheckedChange = { onUpdateSettings(settings.copy(notifyAtOutageTime = it)) }
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                        Spacer(modifier = Modifier.height(14.dp))

                        // Ignore yellow/maybe outage alerts
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Ігнорувати можливі відключення (жовта зона)",
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = "Не турбувати сповіщеннями для годин з імовірним (не гарантованим) відключенням",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.ignoreYellowAlerts,
                                onCheckedChange = { onUpdateSettings(settings.copy(ignoreYellowAlerts = it)) }
                            )
                        }
                    }
                }
            }

            // Card 2: Відновлення світла (Увімкнення)
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Lightbulb,
                                contentDescription = null,
                                tint = StatusLightOn,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Відновлення світла (Увімкнення)",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Advance restore warning
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Попереджати завчасно про увімкнення",
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = "Наприклад, за 30 хв: «Скоро увімкнуть світло»",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.notifyBeforeRestore,
                                onCheckedChange = { onUpdateSettings(settings.copy(notifyBeforeRestore = it)) }
                            )
                        }

                        if (settings.notifyBeforeRestore) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(15 to "15 хв", 30 to "30 хв", 60 to "1 год").forEach { (mins, label) ->
                                    FilterChip(
                                        selected = settings.restoreLeadMinutes == mins,
                                        onClick = { onUpdateSettings(settings.copy(restoreLeadMinutes = mins)) },
                                        label = { Text(label) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                        Spacer(modifier = Modifier.height(14.dp))

                        // Exact moment of restoration
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Сповіщати в момент увімкнення",
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = "Рівно о зазначеній годині (наприклад, о 19:00: «Світло увімкнено»)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.notifyOnRestored,
                                onCheckedChange = { onUpdateSettings(settings.copy(notifyOnRestored = it)) }
                            )
                        }
                    }
                }
            }

            // Card 3: Зміни в офіційному графіку ПОЕ
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Sync,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Оновлення розкладу ПОЕ",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Сповіщати про зміну розкладу обленерго",
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = "Миттєве сповіщення, коли АТ «Полтаваобленерго» вносить корективи у графік вашої черги",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.notifyOnScheduleChange,
                                onCheckedChange = { onUpdateSettings(settings.copy(notifyOnScheduleChange = it)) }
                            )
                        }
                    }
                }
            }
        }

        // Accessibility / Colorblind Mode Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Palette,
                            contentDescription = null,
                            tint = AccentYellow,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Спеціальні можливості",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Режим для людей з вадами кольорового зору",
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "Чіткі символи (✓ Світло є, ✕ Немає, ? Можливо) та контрастні рамки в сітці годин",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.colorblindMode,
                            onCheckedChange = {
                                onToggleColorblind(it)
                            }
                        )
                    }
                }
            }
        }

        // Home Screen Widget Info Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Widgets,
                            contentDescription = null,
                            tint = AccentYellow,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Віджет на робочий стіл",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "Ви можете розмістити віджет «Світло Полтава» прямо на робочому столі телефона! Він у реальному часі показує поточний статус світла, таймер зворотного відліку та час наступного перемикання.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)
                    ) {
                        Text(
                            text = "💡 Як додати: затисніть вільне місце на робочому столі -> оберіть «Віджети» -> знайдіть «Світло Полтава».",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        }

        // Test Notification Button
        item {
            Button(
                onClick = onTestNotification,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentYellow,
                    contentColor = Color.Black
                )
            ) {
                Icon(imageVector = Icons.Default.NotificationsActive, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Надіслати тестове сповіщення",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Сповіщення налаштовані для черги $selectedQueue. Якщо графік зміниться, час сповіщень автоматично перерахується за офіційними даними ПОЕ.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

@Composable
fun QueueFinderTab(
    viewModel: MainScreenViewModel,
    onSelectQueue: (String) -> Unit
) {
    val context = LocalContext.current
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val isSearching by viewModel.isSearching.collectAsStateWithLifecycle()

    val popularStreets = remember {
        listOf(
            "Соборності", "Європейська", "Котляревського", "Зіньківська",
            "Половки", "Алмазна", "Шевченка", "Небесної Сотні"
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "Пошук черги за адресою",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleLarge
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Офлайн-база 1 700+ адрес Полтави. Введіть назву вулиці, щоб миттєво дізнатися свою чергу.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { viewModel.onSearchQueryChanged(it) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Введіть назву вулиці (напр. Соборності)...") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Пошук",
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onSearchQueryChanged("") }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Очистити"
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp)
            )
        }

        item {
            Column {
                Text(
                    text = "Швидкий вибір вулиць:",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(popularStreets) { street ->
                        SuggestionChip(
                            onClick = { viewModel.onSearchQueryChanged(street) },
                            label = { Text(street, fontSize = 12.sp) }
                        )
                    }
                }
            }
        }

        if (isSearching) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = AccentYellow
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Шукаємо в базі адрес...",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        if (searchQuery.trim().length >= 2 && !isSearching) {
            if (searchResults.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Адрес не знайдено",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "За запитом «$searchQuery» нічого не знайдено. Спробуйте ввести частину назви або перевірте на сайті ПОЕ нижче.",
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                item {
                    Text(
                        text = "Знайдено: ${searchResults.size} адрес",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = StatusLightOn
                    )
                }

                items(searchResults) { record ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = record.address,
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )

                            Spacer(modifier = Modifier.width(10.dp))

                            Button(
                                onClick = { onSelectQueue(record.queue) },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AccentYellow,
                                    contentColor = Color.Black
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "Черга ${record.queue}",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        // Information and Official Links
        item {
            Spacer(modifier = Modifier.height(8.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Як дізнатися свою чергу?",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleSmall
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Черга залежить від вашої адреси підключення до мережі «Полтаваобленерго». Область поділена на 6 черг, кожна з яких має дві підчерги (.1 та .2).",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        item {
            Text(
                text = "Офіційні ресурси «Полтаваобленерго»",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleSmall
            )
        }

        item {
            Button(
                onClick = {
                    val intent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://www.poe.pl.ua/disconnection/power-outages/")
                    )
                    context.startActivity(intent)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Language, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Перевірити чергу на сайті ПОЕ")
            }
        }

        item {
            Button(
                onClick = {
                    val intent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://t.me/Poltava_light_app_bot?start=support")
                    )
                    context.startActivity(intent)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = StatusLightOff.copy(alpha = 0.15f),
                    contentColor = StatusLightOff
                ),
                border = BorderStroke(1.dp, StatusLightOff.copy(alpha = 0.4f))
            ) {
                Icon(Icons.Default.Build, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("🛠 Повідомити про баг / Підтримка", fontWeight = FontWeight.Bold)
            }
        }

        item {
            OutlinedButton(
                onClick = {
                    val intent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://t.me/poe_notifications_bot")
                    )
                    context.startActivity(intent)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Відкрити Telegram-бот ПОЕ")
            }
        }

        item {
            OutlinedButton(
                onClick = {
                    val intent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://t.me/poltavaOE")
                    )
                    context.startActivity(intent)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.RssFeed, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Канал новин ПОЕ в Telegram")
            }
        }
    }
}

@Composable
fun QueueSelectionDialog(
    currentQueue: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Оберіть вашу чергу та підчергу", fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Полтавська область поділена на 6 черг, кожна має дві підчерги (.1 та .2):",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(modifier = Modifier.height(4.dp))

                (1..6).forEach { mainQ ->
                    val q1 = "$mainQ.1"
                    val q2 = "$mainQ.2"
                    val isSel1 = q1 == currentQueue
                    val isSel2 = q2 == currentQueue

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onSelect(q1) },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isSel1) AccentYellow else MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = if (isSel1) Color.Black else MaterialTheme.colorScheme.onSurface
                            ),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = if (isSel1) "✓ Черга $q1" else "Черга $q1",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }

                        Button(
                            onClick = { onSelect(q2) },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isSel2) AccentYellow else MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = if (isSel2) Color.Black else MaterialTheme.colorScheme.onSurface
                            ),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = if (isSel2) "✓ Черга $q2" else "Черга $q2",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Закрити")
            }
        }
    )
}

@Composable
fun AddFavoriteQueueDialog(
    currentQueue: String,
    onDismiss: () -> Unit,
    onAdd: (queue: String, label: String) -> Unit
) {
    var selectedQueue by remember { mutableStateOf(currentQueue) }
    var labelText by remember { mutableStateOf("Дім") }
    val presetLabels = listOf("Дім", "Робота", "Батьки", "Дача", "Офіс")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Додати обрану чергу", fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Збережіть чергу для швидкого перемикання в один дотик (наприклад, для дому, роботи чи батьків):",
                    style = MaterialTheme.typography.bodySmall
                )

                OutlinedTextField(
                    value = labelText,
                    onValueChange = { labelText = it },
                    label = { Text("Назва локації") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Quick preset tags
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presetLabels.forEach { preset ->
                        Surface(
                            onClick = { labelText = preset },
                            shape = RoundedCornerShape(8.dp),
                            color = if (labelText == preset) AccentYellow else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (labelText == preset) Color.Black else MaterialTheme.colorScheme.onSurfaceVariant
                        ) {
                            Text(
                                text = preset,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                Text(
                    text = "Оберіть чергу: $selectedQueue",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = AccentYellow
                )

                // 6x2 grid of queues
                (1..6).forEach { mainQ ->
                    val q1 = "$mainQ.1"
                    val q2 = "$mainQ.2"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(q1, q2).forEach { q ->
                            val isSel = q == selectedQueue
                            Surface(
                                onClick = { selectedQueue = q },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(8.dp),
                                color = if (isSel) AccentYellow else MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = if (isSel) Color.Black else MaterialTheme.colorScheme.onSurface
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (isSel) "✓ Черга $q" else "Черга $q",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val finalLabel = labelText.trim().ifEmpty { "Черга $selectedQueue" }
                    onAdd(selectedQueue, finalLabel)
                },
                colors = ButtonDefaults.buttonColors(containerColor = AccentYellow, contentColor = Color.Black)
            ) {
                Text("Зберегти", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Скасувати")
            }
        }
    )
}

fun generateTextSchedule(
    queue: String,
    date: LocalDate,
    schedule: DaySchedule,
    isTomorrow: Boolean
): String {
    val ukLocale = Locale("uk", "UA")
    val dateStr = date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", ukLocale))
    val dayPrefix = if (isTomorrow) "Завтра" else "Сьогодні"

    val sb = StringBuilder()
    sb.append("📅 Графік відключень світла (Полтава)\n")
    sb.append("⚡ Черга $queue • $dayPrefix ($dateStr)\n\n")

    val outageWindows = schedule.getOutageWindows()
    val offWindows = outageWindows.filter { win -> !win.isPurelyMaybe }
    val maybeWindows = outageWindows.filter { win -> win.isPurelyMaybe }

    if (offWindows.isNotEmpty()) {
        sb.append("🔴 Немає світла (гарантоване відключення):\n")
        offWindows.forEach { win ->
            sb.append("• ${win.timeRangeText}\n")
        }
        sb.append("\n")
    }

    if (maybeWindows.isNotEmpty()) {
        sb.append("🟡 Можливе відключення (за розпорядженням Укренерго):\n")
        maybeWindows.forEach { win ->
            sb.append("• ${win.timeRangeText}\n")
        }
        sb.append("\n")
    }

    if (offWindows.isEmpty() && maybeWindows.isEmpty()) {
        sb.append("🟢 Відключень за графіком не заплановано.\n\n")
    } else {
        sb.append("🟢 Світло є в решту годин доби.\n\n")
    }

    sb.append("📊 Всього зі світлом: ${schedule.totalOnHours} год, без світла: ${schedule.totalOffHours} год\n")
    sb.append("Джерело: АТ «Полтаваобленерго» • Додаток Світло Полтава")

    return sb.toString()
}

@Composable
fun TextScheduleCard(
    queue: String,
    schedule: DaySchedule,
    isTomorrow: Boolean,
    showText: Boolean,
    onToggleShowText: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val targetDate = remember(isTomorrow) {
        if (isTomorrow) LocalDate.now().plusDays(1) else LocalDate.now()
    }
    val textSchedule = remember(queue, schedule, targetDate, isTomorrow) {
        generateTextSchedule(queue, targetDate, schedule, isTomorrow)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Текстовий розклад",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Для Viber, Telegram та SMS",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                IconButton(onClick = { onToggleShowText(!showText) }) {
                    Icon(
                        imageVector = if (showText) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        contentDescription = if (showText) "Приховати текст" else "Показати текст",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (showText) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                ) {
                    Text(
                        text = textSchedule,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Quick Copy and Share Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clip = ClipData.newPlainText("Графік відключень світла", textSchedule)
                        clipboard.setPrimaryClip(clip)
                        Toast.makeText(context, "📋 Графік черги $queue скопійовано!", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentYellow,
                        contentColor = Color.Black
                    )
                ) {
                    Icon(imageVector = Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Скопіювати",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }

                OutlinedButton(
                    onClick = {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, textSchedule)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Поділитися розкладом"))
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Icon(imageVector = Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Поділитись",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}

@Composable
fun OfficialPhotoActionCard(
    title: String,
    subtitle: String,
    badgeText: String = "Оригінал ПОЕ",
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        ),
        border = BorderStroke(1.dp, AccentYellow.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AccentYellow.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Image,
                        contentDescription = null,
                        tint = AccentYellow,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = AccentYellow.copy(alpha = 0.2f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.ZoomIn,
                        contentDescription = null,
                        tint = AccentYellow,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = badgeText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = AccentYellow
                    )
                }
            }
        }
    }
}

@Composable
fun InteractiveImageViewerModal(
    modalData: ImageModalData,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var bitmap by remember(modalData.imageUrl) { mutableStateOf<ImageBitmap?>(ImageBitmapCache.get(modalData.imageUrl)) }
    var isLoading by remember(modalData.imageUrl) { mutableStateOf(bitmap == null) }
    var hasError by remember(modalData.imageUrl) { mutableStateOf(false) }
    var errorMessage by remember(modalData.imageUrl) { mutableStateOf<String?>(null) }

    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(modalData.imageUrl) {
        if (bitmap == null) {
            isLoading = true
            hasError = false
            withContext(Dispatchers.IO) {
                try {
                    val client = OkHttpClient.Builder()
                        .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                        .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                        .build()
                    val request = Request.Builder()
                        .url(modalData.imageUrl)
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android 14)")
                        .header("Cache-Control", "no-cache")
                        .build()
                    val response = client.newCall(request).execute()
                    if (response.isSuccessful) {
                        val bytes = response.body?.bytes()
                        if (bytes != null && bytes.isNotEmpty()) {
                            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            if (decoded != null) {
                                val imgBitmap = decoded.asImageBitmap()
                                ImageBitmapCache.put(modalData.imageUrl, imgBitmap)
                                bitmap = imgBitmap
                                isLoading = false
                            } else {
                                hasError = true
                                errorMessage = "Помилка декодування зображення"
                                isLoading = false
                            }
                        } else {
                            hasError = true
                            errorMessage = "Порожня відповідь сервера"
                            isLoading = false
                        }
                    } else if (response.code == 404) {
                        hasError = true
                        errorMessage = "Офіційне фото на цей день ще готується ПОЕ (зазвичай публікується після 18:00)."
                        isLoading = false
                    } else {
                        hasError = true
                        errorMessage = "Сервер повернув код помилки: ${response.code}"
                        isLoading = false
                    }
                } catch (e: Exception) {
                    hasError = true
                    errorMessage = "Не вдалося завантажити зображення: ${e.message}"
                    isLoading = false
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF0C0D11)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top App Bar
                Surface(
                    color = Color(0xFF161820),
                    shadowElevation = 4.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Закрити",
                                tint = Color.White
                            )
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 8.dp),
                            horizontalAlignment = Alignment.Start
                        ) {
                            Text(
                                text = modalData.title,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${modalData.subtitle} • ${(scale * 100).toInt()}%",
                                fontSize = 11.sp,
                                color = AccentYellow,
                                maxLines = 1
                            )
                        }

                        // Zoom Reset Button
                        if (scale > 1.05f) {
                            IconButton(onClick = {
                                scale = 1f
                                offset = Offset.Zero
                            }) {
                                Icon(
                                    imageVector = Icons.Default.ZoomOutMap,
                                    contentDescription = "Скинути масштаб",
                                    tint = AccentYellow
                                )
                            }
                        }

                        // Open in external browser
                        IconButton(onClick = {
                            try {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(modalData.imageUrl))
                                context.startActivity(intent)
                            } catch (e: Exception) {
                                // ignore
                            }
                        }) {
                            Icon(
                                imageVector = Icons.Default.OpenInBrowser,
                                contentDescription = "Відкрити в браузері",
                                tint = Color.White
                            )
                        }
                    }
                }

                // Interactive Image View Area with Gesture Detection
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds()
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(1f, 5f)
                                scale = newScale
                                offset = if (newScale > 1f) {
                                    Offset(offset.x + pan.x, offset.y + pan.y)
                                } else {
                                    Offset.Zero
                                }
                            }
                        }
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (scale > 1.2f) {
                                        scale = 1f
                                        offset = Offset.Zero
                                    } else {
                                        scale = 2.5f
                                    }
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        isLoading -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                CircularProgressIndicator(color = AccentYellow)
                                Spacer(modifier = Modifier.height(14.dp))
                                Text(
                                    text = "Завантаження оригінального бланка ПОЕ...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White.copy(alpha = 0.8f)
                                )
                            }
                        }
                        hasError -> {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.BrokenImage,
                                    contentDescription = null,
                                    tint = StatusLightOff,
                                    modifier = Modifier.size(56.dp)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = errorMessage ?: "Не вдалося завантажити фото",
                                    textAlign = TextAlign.Center,
                                    color = Color.White,
                                    fontSize = 14.sp
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Button(
                                    onClick = onDismiss,
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                                ) {
                                    Text("Повернутися до графіка", color = Color.White)
                                }
                            }
                        }
                        bitmap != null -> {
                            Image(
                                bitmap = bitmap!!,
                                contentDescription = modalData.title,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                        translationX = offset.x
                                        translationY = offset.y
                                    }
                            )
                        }
                    }
                }

                // Bottom hint bar
                Surface(
                    color = Color(0xFF161820),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "💡 Зведіть або розведіть пальці для зуму",
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                        Text(
                            text = if (scale > 1.05f) "Зум: ${(scale * 10).toInt() / 10.0}x" else "1.0x",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = AccentYellow
                        )
                    }
                }
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview(showBackground = true, widthDp = 360)
@Composable
fun ScheduleTimelinePreviewSmall() {
    MaterialTheme {
        Surface(color = Color(0xFF121214)) {
            val sampleSlots = PoltavaScheduleProvider.SCHEDULE_30_OCT["3.1"]?.let { data ->
                val list = MutableList(48) { SlotStatus.ON }
                data.guaranteedOff.forEach { (s, e) ->
                    val sh = s.substringBefore(':').toInt()
                    val sm = s.substringAfter(':').toInt()
                    val eh = e.substringBefore(':').toInt()
                    val em = e.substringAfter(':').toInt()
                    val startSlot = sh * 2 + sm / 30
                    val endSlot = if (eh == 24) 48 else eh * 2 + em / 30
                    for (i in startSlot until endSlot) list[i] = SlotStatus.OFF
                }
                data.possibleOff.forEach { (s, e) ->
                    val sh = s.substringBefore(':').toInt()
                    val sm = s.substringAfter(':').toInt()
                    val eh = e.substringBefore(':').toInt()
                    val em = e.substringAfter(':').toInt()
                    val startSlot = sh * 2 + sm / 30
                    val endSlot = if (eh == 24) 48 else eh * 2 + em / 30
                    for (i in startSlot until endSlot) list[i] = SlotStatus.MAYBE
                }
                list
            } ?: emptyList()

            Column(modifier = Modifier.padding(16.dp)) {
                HourlyStrip(slots = sampleSlots, highlightSlot = 20)
                Spacer(modifier = Modifier.height(16.dp))
                HourlyGrid(slots = sampleSlots, currentHour = 10)
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview(showBackground = true, widthDp = 380)
@Composable
fun TomorrowHeroPreview() {
    PoltavaLightTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background) {
            val sched = PoltavaScheduleProvider.getScheduleForQueue("3.1", LocalDate.now().plusDays(1))
            Column(modifier = Modifier.padding(16.dp)) {
                TomorrowHeroStatusCard(schedule = sched, queue = "3.1")
                Spacer(modifier = Modifier.height(16.dp))
                OutageWindowsSection(
                    windows = sched.getOutageWindows(),
                    currentHour = 13,
                    currentMinute = 25,
                    isTomorrow = true
                )
            }
        }
    }
}
