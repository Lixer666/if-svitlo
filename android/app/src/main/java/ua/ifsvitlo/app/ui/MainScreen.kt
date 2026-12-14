package ua.ifsvitlo.app.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ua.ifsvitlo.app.data.*
import java.time.LocalTime
import kotlin.math.cos
import kotlin.math.sin

private val BgOled = Color(0xFF09090B)
private val CardSurface = Color(0xFF141418)
private val CtrlSurface = Color(0xFF1C1C22)
private val ActiveSlider = Color(0xFF27272F)
private val PillLight = Color(0xFFF4F4F5)
private val TextPrimary = Color(0xFFFAFAFA)
private val TextSecondary = Color(0xFF8E8E98)
private val TextMuted = Color(0xFF52525B)
private val DividerColor = Color(0xFF23232A)

private val ColorOn = Color(0xFF30D158)
private val ColorOff = Color(0xFFFF453A)
private val ColorMaybe = Color(0xFFFF9F0A)

private fun statusColor(status: LightStatus): Color = when (status) {
    LightStatus.ON -> ColorOn
    LightStatus.OFF -> ColorOff
    LightStatus.MAYBE -> ColorMaybe
}

private fun formatDuration(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h > 0 && m > 0 -> "$h год $m хв"
        h > 0 -> "$h год"
        else -> "$m хв"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    selectedQueue: String,
    widgetMode: WidgetDisplayMode,
    schedule: QueueSchedule?,
    lastSyncTime: String,
    isLoading: Boolean,
    errorMessage: String?,
    onSelectQueue: (String) -> Unit,
    onSelectWidgetMode: (WidgetDisplayMode) -> Unit,
    onRefresh: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var viewMode by remember { mutableStateOf(WidgetDisplayMode.CLOCK_24H) }
    var now by remember { mutableStateOf(LocalTime.now()) }
    var isPm by remember { mutableStateOf(LocalTime.now().hour >= 12) }
    var queueMenuExpanded by remember { mutableStateOf(false) }
    var widgetMenuExpanded by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var isDownloadingUpdate by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        availableUpdate = UpdateChecker.checkForUpdate()
    }

    LaunchedEffect(Unit) {
        while (true) {
            now = LocalTime.now()
            delay(1000L)
        }
    }

    availableUpdate?.let { update ->
        AlertDialog(
            onDismissRequest = { if (!isDownloadingUpdate) availableUpdate = null },
            containerColor = CardSurface,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text("Оновлення v${update.version}", fontWeight = FontWeight.SemiBold) },
            text = {
                Column {
                    Text(update.releaseNotes, fontSize = 14.sp)
                    if (isDownloadingUpdate) {
                        Spacer(modifier = Modifier.height(12.dp))
                        LinearProgressIndicator(
                            progress = { downloadProgress },
                            color = PillLight,
                            trackColor = CtrlSurface,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Завантаження: ${(downloadProgress * 100).toInt()}%",
                            fontSize = 12.sp,
                            color = TextPrimary
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isDownloadingUpdate,
                    onClick = {
                        isDownloadingUpdate = true
                        downloadProgress = 0f
                        scope.launch {
                            val ok = UpdateChecker.downloadAndInstallApk(context, update.downloadUrl) {
                                downloadProgress = it
                            }
                            isDownloadingUpdate = false
                            if (ok) {
                                availableUpdate = null
                            } else {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(update.downloadUrl))
                                context.startActivity(intent)
                                availableUpdate = null
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PillLight, contentColor = BgOled),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(if (isDownloadingUpdate) "Завантаження..." else "Оновити", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                if (!isDownloadingUpdate) {
                    TextButton(onClick = { availableUpdate = null }) {
                        Text("Пізніше", color = TextSecondary)
                    }
                }
            }
        )
    }

    val nextInfo = schedule?.let {
        computeNextChange(it.today.intervals, it.tomorrow?.intervals, now)
    }
    val glowColor = statusColor(nextInfo?.currentStatus ?: LightStatus.ON)

    Scaffold(containerColor = BgOled) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(glowColor.copy(alpha = 0.13f), Color.Transparent),
                        center = Offset(540f, 180f),
                        radius = 700f
                    )
                )
                .padding(padding)
        ) {
            PullToRefreshBox(
                isRefreshing = isLoading,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize()
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 18.dp),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 32.dp)
                ) {
                    // 1. Clean TopBar
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "ІФ Світло",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (-0.3).sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                color = TextPrimary,
                                modifier = Modifier.weight(1f)
                            )

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box {
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(CtrlSurface)
                                            .clickable { queueMenuExpanded = true }
                                            .padding(horizontal = 14.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = "Черга $selectedQueue ▾",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TextPrimary,
                                            maxLines = 1
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = queueMenuExpanded,
                                        onDismissRequest = { queueMenuExpanded = false },
                                        containerColor = CardSurface
                                    ) {
                                        ScheduleRepository.ALL_QUEUES.forEach { q ->
                                            DropdownMenuItem(
                                                text = { Text("Черга $q", color = TextPrimary) },
                                                onClick = {
                                                    queueMenuExpanded = false
                                                    onSelectQueue(q)
                                                }
                                            )
                                        }
                                    }
                                }

                                Box {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(CtrlSurface)
                                            .clickable { widgetMenuExpanded = true },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("⚙", fontSize = 15.sp, color = TextSecondary)
                                    }
                                    DropdownMenu(
                                        expanded = widgetMenuExpanded,
                                        onDismissRequest = { widgetMenuExpanded = false },
                                        containerColor = CardSurface
                                    ) {
                                        WidgetDisplayMode.entries.forEach { mode ->
                                            DropdownMenuItem(
                                                text = {
                                                    val prefix = if (mode == widgetMode) "✓ " else "   "
                                                    Text("${prefix}Віджет: ${mode.label}", color = TextPrimary)
                                                },
                                                onClick = {
                                                    widgetMenuExpanded = false
                                                    onSelectWidgetMode(mode)
                                                }
                                            )
                                        }
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(CtrlSurface)
                                        .clickable(enabled = !isLoading) { onRefresh() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(if (isLoading) "·" else "↻", fontSize = 15.sp, color = TextSecondary)
                                }
                            }
                        }
                    }

                    item {
                        Spacer(modifier = Modifier.height(10.dp))
                        BackgroundHelperBanner(context = context)
                    }

                    if (errorMessage != null && schedule == null) {
                        item {
                            Text(
                                text = "Помилка завантаження: $errorMessage",
                                color = ColorOff,
                                fontSize = 14.sp,
                                modifier = Modifier.padding(vertical = 16.dp)
                            )
                        }
                    }

                    if (schedule != null && nextInfo != null) {
                        val activeDay = if (selectedTab == 0) schedule.today else (schedule.tomorrow ?: schedule.today)
                        val isToday = selectedTab == 0
                        val nowMin = now.hour * 60 + now.minute

                        // 2. Hero Status Block (borderless, airy typography)
                        item {
                            HeroStatusBlock(info = nextInfo, emergency = schedule.emergency)
                        }

                        // 3. Single Segmented Control: Today / Tomorrow
                        item {
                            val shortToday = schedule.today.date.take(5)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(CardSurface)
                                    .padding(4.dp)
                            ) {
                                SegmentedTab(
                                    label = "Сьогодні · $shortToday",
                                    selected = selectedTab == 0,
                                    enabled = true,
                                    modifier = Modifier.weight(1f),
                                    onClick = { selectedTab = 0 }
                                )
                                SegmentedTab(
                                    label = "Завтра",
                                    selected = selectedTab == 1,
                                    enabled = schedule.tomorrow != null,
                                    modifier = Modifier.weight(1f),
                                    onClick = { selectedTab = 1 }
                                )
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                        }

                        // 4. Visualization Card (#141418, 24.dp)
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(CardSurface)
                                    .padding(16.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        WidgetDisplayMode.entries.forEach { mode ->
                                            val sel = viewMode == mode
                                            Box(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(if (sel) CtrlSurface else Color.Transparent)
                                                    .clickable { viewMode = mode }
                                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Text(
                                                    text = mode.label,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (sel) TextPrimary else TextSecondary,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }

                                    if (viewMode != WidgetDisplayMode.GRID_24H) {
                                        Row(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(CtrlSurface)
                                                .padding(2.dp)
                                        ) {
                                            AmPmPill("AM", !isPm) { isPm = false }
                                            AmPmPill("PM", isPm) { isPm = true }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(14.dp))

                                when (viewMode) {
                                    WidgetDisplayMode.CLOCK_24H -> {
                                        Clock12hView(
                                            intervals = activeDay.intervals,
                                            isPm = isPm,
                                            now = if (isToday) now else null
                                        )
                                    }
                                    WidgetDisplayMode.BAR_24H -> {
                                        TimelineBar12h(
                                            intervals = activeDay.intervals,
                                            isPm = isPm,
                                            now = if (isToday) now else null
                                        )
                                    }
                                    WidgetDisplayMode.GRID_24H -> {
                                        HourlyGrid24h(
                                            intervals = activeDay.intervals,
                                            currentHour = if (isToday) now.hour else -1
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(22.dp))
                        }

                        // 5. Grouped Schedule List
                        item {
                            Text(
                                text = "РОЗКЛАД НА ДЕНЬ",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.6.sp,
                                color = TextSecondary,
                                modifier = Modifier.padding(start = 6.dp, bottom = 10.dp)
                            )

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(CardSurface)
                            ) {
                                activeDay.intervals.forEachIndexed { index, iv ->
                                    val sMin = parseMinutes(iv.start)
                                    val eMin = parseMinutes(iv.end)
                                    val isPast = isToday && eMin <= nowMin
                                    val isCurrent = isToday && nowMin in sMin until eMin

                                    GroupedIntervalRow(
                                        iv = iv,
                                        durationMinutes = eMin - sMin,
                                        isPast = isPast,
                                        isCurrent = isCurrent
                                    )
                                    if (index < activeDay.intervals.lastIndex) {
                                        HorizontalDivider(
                                            thickness = 0.5.dp,
                                            color = DividerColor,
                                            modifier = Modifier.padding(start = 34.dp, end = 16.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(22.dp))
                        }

                        // 6. Technical Footer
                        item {
                            val parts = buildList {
                                if (schedule.approvedSince.isNotEmpty()) add("Затверджено: ${schedule.approvedSince}")
                                if (lastSyncTime.isNotEmpty()) add("Оновлено: $lastSyncTime")
                            }
                            Text(
                                text = parts.joinToString(" · "),
                                fontSize = 12.sp,
                                color = TextMuted,
                                textAlign = TextAlign.Center,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    } else if (isLoading) {
                        item {
                            Box(
                                modifier = Modifier.fillParentMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = PillLight)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroStatusBlock(info: NextChangeInfo, emergency: Boolean) {
    val accent = statusColor(info.currentStatus)
    val badgeText = if (emergency) "Екстрене (ГАВ)" else info.currentStatus.label

    val mainDigits: String
    val subText: String
    if (info.nextChangeTime == null) {
        mainDigits = "Без змін"
        subText = "До кінця доби відключень не заплановано"
    } else {
        val h = info.secondsRemaining / 3600
        val m = (info.secondsRemaining % 3600) / 60
        mainDigits = if (h > 0) "$h год $m хв" else "$m хв"
        val act = if (info.nextStatus == LightStatus.ON) "Увімкнуть" else "Вимкнуть"
        subText = if (info.isTomorrow) "$act завтра о ${info.nextChangeTime}" else "$act о ${info.nextChangeTime}"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.15f))
                .padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(accent))
            Text(text = badgeText, color = accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = mainDigits,
            color = TextPrimary,
            fontSize = 38.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-1).sp,
            style = TextStyle(fontFeatureSettings = "tnum")
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = subText,
            color = Color(0xFFA1A1AA),
            fontSize = 15.sp
        )
    }
}

@Composable
private fun SegmentedTab(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) ActiveSlider else Color.Transparent)
            .alpha(if (enabled) 1f else 0.35f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) TextPrimary else TextSecondary,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun AmPmPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) PillLight else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (selected) BgOled else TextSecondary
        )
    }
}

@Composable
private fun GroupedIntervalRow(
    iv: TimeInterval,
    durationMinutes: Int,
    isPast: Boolean,
    isCurrent: Boolean
) {
    val accent = statusColor(iv.status)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isCurrent) accent.copy(alpha = 0.08f) else Color.Transparent)
            .alpha(if (isPast) 0.4f else 1f)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(28.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${iv.start} – ${iv.end}",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextPrimary,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                    if (isCurrent) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(CtrlSurface)
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text("Зараз", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                        }
                    }
                }
                Text(
                    text = formatDuration(durationMinutes),
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            }
        }
        Text(
            text = iv.status.label,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = accent
        )
    }
}

@Composable
private fun BackgroundHelperBanner(context: Context) {
    val pm = remember { context.getSystemService(Context.POWER_SERVICE) as PowerManager }
    var ignoringBattery by remember { mutableStateOf(pm.isIgnoringBatteryOptimizations(context.packageName)) }
    val manufacturer = Build.MANUFACTURER.lowercase()
    val isXiaomi = manufacturer.contains("xiaomi") || manufacturer.contains("redmi") || manufacturer.contains("poco")
    var dismissed by remember { mutableStateOf(false) }

    if (dismissed || (ignoringBattery && !isXiaomi)) return

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(CardSurface)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!ignoringBattery) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(CtrlSurface)
                    .clickable {
                        val intent = Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:${context.packageName}")
                        )
                        runCatching { context.startActivity(intent) }
                        ignoringBattery = pm.isIgnoringBatteryOptimizations(context.packageName)
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text("Увімкнути фон", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            }
        }
        if (isXiaomi) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(CtrlSurface)
                    .clickable {
                        val miuiIntent = Intent().apply {
                            component = ComponentName(
                                "com.miui.securitycenter",
                                "com.miui.permcenter.autostart.AutoStartManagementActivity"
                            )
                        }
                        try {
                            context.startActivity(miuiIntent)
                        } catch (_: Exception) {
                            val fallback = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${context.packageName}")
                            )
                            context.startActivity(fallback)
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text("Автозапуск Xiaomi", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            }
        }
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = "✕",
            color = TextSecondary,
            fontSize = 13.sp,
            modifier = Modifier
                .clickable { dismissed = true }
                .padding(4.dp)
        )
    }
}

@Composable
private fun Clock12hView(
    intervals: List<TimeInterval>,
    isPm: Boolean,
    now: LocalTime?
) {
    val halfStartMin = if (isPm) 720 else 0
    val halfEndMin = if (isPm) 1440 else 720

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(230.dp)) {
            val strokeWidth = 16.dp.toPx()
            val pad = 6.dp.toPx()
            val diameter = size.minDimension - pad * 2 - strokeWidth
            val topLeft = Offset(pad + strokeWidth / 2f, pad + strokeWidth / 2f)
            val arcSize = Size(diameter, diameter)
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = diameter / 2f

            // Soft inner dial
            drawCircle(
                color = Color(0xFF1A1A20),
                radius = radius - strokeWidth / 2f,
                center = center
            )

            // Status arcs with 1.8° separation
            val gapDeg = 1.8f
            intervals.forEach { iv ->
                val s = maxOf(parseMinutes(iv.start), halfStartMin)
                val e = minOf(parseMinutes(iv.end), halfEndMin)
                if (e > s) {
                    val startAngle = -90f + ((s - halfStartMin) / 720f) * 360f + gapDeg / 2f
                    val sweep = ((e - s) / 720f) * 360f - gapDeg
                    if (sweep > 0.2f) {
                        drawArc(
                            color = statusColor(iv.status),
                            startAngle = startAngle,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                        )
                    }
                }
            }

            // 60 ticks
            for (m in 0 until 60) {
                val isHour = m % 5 == 0
                val rad = Math.toRadians(-90.0 + (m / 60.0) * 360.0)
                val outerR = radius - strokeWidth / 2f - 5.dp.toPx()
                val innerR = outerR - (if (isHour) 7.dp.toPx() else 3.dp.toPx())
                drawLine(
                    color = if (isHour) TextPrimary.copy(alpha = 0.65f) else TextPrimary.copy(alpha = 0.18f),
                    start = Offset(center.x + (outerR * cos(rad)).toFloat(), center.y + (outerR * sin(rad)).toFloat()),
                    end = Offset(center.x + (innerR * cos(rad)).toFloat(), center.y + (innerR * sin(rad)).toFloat()),
                    strokeWidth = if (isHour) 1.5.dp.toPx() else 1.dp.toPx()
                )
            }

            // Numbers 12, 1..11
            val normalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.rgb(142, 142, 152)
                textSize = 12.sp.toPx()
                textAlign = Paint.Align.CENTER
                typeface = Typeface.DEFAULT
            }
            val majorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.rgb(250, 250, 250)
                textSize = 14.sp.toPx()
                textAlign = Paint.Align.CENTER
                typeface = Typeface.DEFAULT_BOLD
            }

            for (h in 0 until 12) {
                val label = if (h == 0) "12" else "$h"
                val isMajor = h % 3 == 0
                val rad = Math.toRadians(-90.0 + (h / 12.0) * 360.0)
                val labelR = radius - strokeWidth / 2f - 23.dp.toPx()
                val lx = center.x + (labelR * cos(rad)).toFloat()
                val ly = center.y + (labelR * sin(rad)).toFloat() + 5.dp.toPx()
                drawContext.canvas.nativeCanvas.drawText(
                    label, lx, ly, if (isMajor) majorPaint else normalPaint
                )
            }

            // White hour hand + silver minute hand + accent center dot
            if (now != null && (now.hour >= 12) == isPm) {
                val hourIn12 = (now.hour % 12) + now.minute / 60f
                val hourRad = Math.toRadians(-90.0 + (hourIn12 / 12.0) * 360.0)
                val hourLen = radius * 0.44f
                drawLine(
                    color = TextPrimary,
                    start = center,
                    end = Offset(center.x + (hourLen * cos(hourRad)).toFloat(), center.y + (hourLen * sin(hourRad)).toFloat()),
                    strokeWidth = 3.5.dp.toPx(),
                    cap = StrokeCap.Round
                )

                val minRad = Math.toRadians(-90.0 + (now.minute / 60.0) * 360.0)
                val minLen = radius * 0.66f
                drawLine(
                    color = Color(0xFFA1A1AA),
                    start = center,
                    end = Offset(center.x + (minLen * cos(minRad)).toFloat(), center.y + (minLen * sin(minRad)).toFloat()),
                    strokeWidth = 2.2.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawCircle(color = ColorOff, radius = 4.dp.toPx(), center = center)
            }
        }
    }
}

@Composable
private fun TimelineBar12h(intervals: List<TimeInterval>, isPm: Boolean, now: LocalTime?) {
    val halfStartMin = if (isPm) 720 else 0
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .clip(RoundedCornerShape(11.dp))
            ) {
                for (step in 0 until 24) {
                    val midMin = halfStartMin + step * 30 + 15
                    val st = intervals.firstOrNull {
                        midMin in parseMinutes(it.start) until parseMinutes(it.end)
                    }?.status ?: LightStatus.ON
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(statusColor(st))
                    )
                }
            }
            if (now != null && (now.hour >= 12) == isPm) {
                val relMin = (now.hour * 60 + now.minute) - halfStartMin
                val fraction = (relMin / 720f).coerceIn(0f, 1f)
                BoxWithConstraints(modifier = Modifier.fillMaxWidth().height(22.dp)) {
                    Box(
                        modifier = Modifier
                            .offset(x = maxWidth * fraction - 1.25.dp)
                            .width(2.5.dp)
                            .fillMaxHeight()
                            .background(TextPrimary)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        val labels = if (isPm) listOf("12", "15", "18", "21", "24") else listOf("00", "03", "06", "09", "12")
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            labels.forEach {
                Text(it, fontSize = 11.sp, color = TextSecondary, style = TextStyle(fontFeatureSettings = "tnum"))
            }
        }
    }
}

@Composable
private fun HourlyGrid24h(intervals: List<TimeInterval>, currentHour: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (row in 0 until 4) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (col in 0 until 6) {
                    val hour = row * 6 + col
                    val st = statusForHour(intervals, hour)
                    val isCurrent = hour == currentHour
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(statusColor(st).copy(alpha = if (isCurrent) 1f else 0.78f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "%02d".format(hour) + if (isCurrent) "•" else "",
                            color = TextPrimary,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 12.sp,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }
            }
        }
    }
}
