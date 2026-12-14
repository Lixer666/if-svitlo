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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ua.ifsvitlo.app.data.*
import java.time.LocalTime
import kotlin.math.cos
import kotlin.math.sin

private val BgDark = Color(0xFF0F1115)
private val CardDark = Color(0xFF171A21)
private val SecondaryDark = Color(0xFF1E232D)
private val BorderDark = Color(0xFF2C3340)
private val AccentSky = Color(0xFF38BDF8)

private val ColorOn = Color(0xFF22C55E).copy(alpha = 0.82f)
private val ColorOnSolid = Color(0xFF22C55E)
private val ColorOff = Color(0xFFEF4444)
private val ColorMaybe = Color(0xFFF59E0B)

private fun statusColor(status: LightStatus): Color = when (status) {
    LightStatus.ON -> ColorOn
    LightStatus.OFF -> ColorOff
    LightStatus.MAYBE -> ColorMaybe
}

private fun statusSolidColor(status: LightStatus): Color = when (status) {
    LightStatus.ON -> ColorOnSolid
    LightStatus.OFF -> ColorOff
    LightStatus.MAYBE -> ColorMaybe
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
            containerColor = CardDark,
            titleContentColor = Color.White,
            textContentColor = Color(0xFFCBD5E1),
            title = { Text("Доступне оновлення v${update.version}", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(update.releaseNotes, fontSize = 14.sp)
                    if (isDownloadingUpdate) {
                        Spacer(modifier = Modifier.height(12.dp))
                        LinearProgressIndicator(
                            progress = { downloadProgress },
                            color = AccentSky,
                            trackColor = SecondaryDark,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Завантаження: ${(downloadProgress * 100).toInt()}%",
                            fontSize = 12.sp,
                            color = AccentSky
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
                    colors = ButtonDefaults.buttonColors(containerColor = AccentSky, contentColor = BgDark)
                ) {
                    Text(if (isDownloadingUpdate) "Завантаження..." else "Оновити", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                if (!isDownloadingUpdate) {
                    TextButton(onClick = { availableUpdate = null }) {
                        Text("Пізніше", color = Color(0xFF94A3B8))
                    }
                }
            }
        )
    }

    Scaffold(containerColor = BgDark) { padding ->
        PullToRefreshBox(
            isRefreshing = isLoading,
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            // Single-line header + compact controls that never clip
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ІФ Світло",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    color = Color.White,
                    modifier = Modifier.weight(1f)
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        OutlinedButton(
                            onClick = { queueMenuExpanded = true },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, BorderDark),
                            colors = ButtonDefaults.outlinedButtonColors(containerColor = SecondaryDark)
                        ) {
                            Text(selectedQueue, fontSize = 12.sp, color = Color.White, maxLines = 1)
                        }
                        DropdownMenu(
                            expanded = queueMenuExpanded,
                            onDismissRequest = { queueMenuExpanded = false }
                        ) {
                            ScheduleRepository.ALL_QUEUES.forEach { q ->
                                DropdownMenuItem(
                                    text = { Text("Черга $q") },
                                    onClick = {
                                        queueMenuExpanded = false
                                        onSelectQueue(q)
                                    }
                                )
                            }
                        }
                    }

                    Box {
                        OutlinedButton(
                            onClick = { widgetMenuExpanded = true },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, BorderDark),
                            colors = ButtonDefaults.outlinedButtonColors(containerColor = SecondaryDark),
                            modifier = Modifier.defaultMinSize(minWidth = 40.dp, minHeight = 36.dp)
                        ) {
                            Text("⚙", fontSize = 15.sp, color = AccentSky, maxLines = 1)
                        }
                        DropdownMenu(
                            expanded = widgetMenuExpanded,
                            onDismissRequest = { widgetMenuExpanded = false }
                        ) {
                            WidgetDisplayMode.entries.forEach { mode ->
                                DropdownMenuItem(
                                    text = { Text("Віджет: ${mode.label}") },
                                    onClick = {
                                        widgetMenuExpanded = false
                                        onSelectWidgetMode(mode)
                                    }
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = onRefresh,
                        enabled = !isLoading,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BorderDark),
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = SecondaryDark),
                        modifier = Modifier.defaultMinSize(minWidth = 40.dp, minHeight = 36.dp)
                    ) {
                        Text(if (isLoading) "..." else "↻", fontSize = 15.sp, color = Color.White)
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            BackgroundHelperBanner(context = context)

            if (errorMessage != null && schedule == null) {
                Text(
                    text = "Помилка завантаження: $errorMessage",
                    color = ColorOff,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            }

            if (schedule != null) {
                val activeDay = if (selectedTab == 0) schedule.today else (schedule.tomorrow ?: schedule.today)
                val nextInfo = computeNextChange(
                    todayIntervals = schedule.today.intervals,
                    tomorrowIntervals = schedule.tomorrow?.intervals,
                    now = now
                )
                StatusBannerCard(nextInfo, schedule, lastSyncTime, activeDay.intervals, isPm)

                Spacer(modifier = Modifier.height(10.dp))

                // Today / Tomorrow tabs
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CardDark)
                        .border(1.dp, BorderDark, RoundedCornerShape(12.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val todaySelected = selectedTab == 0
                    val shortTodayDate = schedule.today.date.take(5)
                    Button(
                        onClick = { selectedTab = 0 },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (todaySelected) SecondaryDark else Color.Transparent,
                            contentColor = if (todaySelected) Color.White else Color(0xFF94A3B8)
                        ),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)
                    ) {
                        Text("Сьогодні · $shortTodayDate", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = { selectedTab = 1 },
                        enabled = schedule.tomorrow != null,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (!todaySelected) SecondaryDark else Color.Transparent,
                            contentColor = if (!todaySelected) Color.White else Color(0xFF94A3B8)
                        ),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)
                    ) {
                        Text("Завтра", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // View mode row (compact buttons so labels never clip)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    WidgetDisplayMode.entries.forEach { mode ->
                        val selected = viewMode == mode
                        OutlinedButton(
                            onClick = { viewMode = mode },
                            modifier = Modifier.weight(1f).height(34.dp),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (selected) AccentSky else BorderDark),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (selected) AccentSky.copy(alpha = 0.16f) else CardDark,
                                contentColor = if (selected) AccentSky else Color(0xFF94A3B8)
                            ),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                        ) {
                            Text(mode.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                        }
                    }
                }

                if (viewMode != WidgetDisplayMode.GRID_24H) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AmPmButton("AM (00–12)", !isPm, Modifier.weight(1f)) { isPm = false }
                        AmPmButton("PM (12–24)", isPm, Modifier.weight(1f)) { isPm = true }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                val showNowMarker = selectedTab == 0

                when (viewMode) {
                    WidgetDisplayMode.CLOCK_24H -> {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            item {
                                Clock12hView(
                                    intervals = activeDay.intervals,
                                    isPm = isPm,
                                    now = if (showNowMarker) now else null
                                )
                            }
                            item { LegendRow() }
                            items(activeDay.intervals) { iv -> IntervalRow(iv) }
                        }
                    }
                    WidgetDisplayMode.BAR_24H -> {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            item {
                                TimelineBar12h(
                                    intervals = activeDay.intervals,
                                    isPm = isPm,
                                    now = if (showNowMarker) now else null
                                )
                            }
                            item { LegendRow() }
                            items(activeDay.intervals) { iv -> IntervalRow(iv) }
                        }
                    }
                    WidgetDisplayMode.GRID_24H -> {
                        HourlyGrid24h(
                            intervals = activeDay.intervals,
                            currentHour = if (showNowMarker) now.hour else -1
                        )
                    }
                }
            } else if (isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AccentSky)
                }
            }
        }
        }
    }
}

@Composable
private fun AmPmButton(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(34.dp),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (selected) AccentSky else BorderDark),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (selected) AccentSky.copy(alpha = 0.15f) else CardDark,
            contentColor = if (selected) AccentSky else Color(0xFF94A3B8)
        ),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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
            .clip(RoundedCornerShape(12.dp))
            .background(SecondaryDark)
            .border(1.dp, BorderDark, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!ignoringBattery) {
            OutlinedButton(
                onClick = {
                    val intent = Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:${context.packageName}")
                    )
                    runCatching { context.startActivity(intent) }
                    ignoringBattery = pm.isIgnoringBatteryOptimizations(context.packageName)
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, AccentSky),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentSky)
            ) {
                Text("Увімкнути фон", fontSize = 12.sp, maxLines = 1)
            }
        }
        if (isXiaomi) {
            OutlinedButton(
                onClick = {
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
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, BorderDark),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
            ) {
                Text("Автозапуск Xiaomi", fontSize = 12.sp, maxLines = 1)
            }
        }
        Spacer(modifier = Modifier.weight(1f))
        TextButton(
            onClick = { dismissed = true },
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text("✕", color = Color(0xFF94A3B8), fontSize = 12.sp)
        }
    }
}

@Composable
private fun StatusBannerCard(
    info: NextChangeInfo,
    schedule: QueueSchedule,
    lastSyncTime: String,
    intervals: List<TimeInterval>,
    isPm: Boolean
) {
    val accent = statusSolidColor(info.currentStatus)
    val statusText = if (schedule.emergency) "ЕКСТРЕНЕ (ГАВ)" else info.currentStatus.label

    val timerPart = if (info.nextChangeTime == null) {
        "До кінця доби змін немає"
    } else {
        val actionWord = if (info.nextStatus == LightStatus.ON) "Увімкнуть" else "Вимкнуть"
        val h = info.secondsRemaining / 3600
        val m = (info.secondsRemaining % 3600) / 60
        val dur = if (h > 0) "$h год $m хв" else "$m хв"
        val target = if (info.isTomorrow) "завтра о ${info.nextChangeTime}" else "о ${info.nextChangeTime}"
        "$actionWord через $dur ($target)"
    }

    val otherHalfStart = if (isPm) 0 else 720
    val otherHalfEnd = if (isPm) 720 else 1440
    val hasOtherHalfOutages = intervals.any { iv ->
        iv.status != LightStatus.ON &&
            parseMinutes(iv.end) > otherHalfStart &&
            parseMinutes(iv.start) < otherHalfEnd
    }
    val otherHalfLabel = if (isPm) "AM (00–12)" else "PM (12–24)"
    val hintText = if (hasOtherHalfOutages) {
        "У $otherHalfLabel є планові відключення"
    } else {
        "У $otherHalfLabel відключень не заплановано"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CardDark)
            .border(1.dp, accent.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(accent))
            Text(
                text = "$statusText · $timerPart",
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        val syncPart = if (lastSyncTime.isNotEmpty()) " • Оновлено: $lastSyncTime" else ""
        Text(
            text = "$hintText • Затверджено: ${schedule.approvedSince.ifEmpty { "—" }}$syncPart",
            color = Color(0xFF94A3B8),
            fontSize = 12.sp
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

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = CardDark),
        border = BorderStroke(1.dp, BorderDark),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(220.dp)) {
                val strokeWidth = 22.dp.toPx()
                val pad = 8.dp.toPx()
                val diameter = size.minDimension - pad * 2 - strokeWidth
                val topLeft = Offset(pad + strokeWidth / 2f, pad + strokeWidth / 2f)
                val arcSize = Size(diameter, diameter)
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = diameter / 2f

                // Inner dial background
                drawCircle(
                    color = SecondaryDark,
                    radius = radius - strokeWidth / 2f,
                    center = center
                )

                // Colored status ring for selected 12h half (1-min precision)
                intervals.forEach { iv ->
                    val s = maxOf(parseMinutes(iv.start), halfStartMin)
                    val e = minOf(parseMinutes(iv.end), halfEndMin)
                    if (e > s) {
                        val relStart = s - halfStartMin
                        val relDur = e - s
                        val startAngle = -90f + (relStart / 720f) * 360f
                        val sweep = (relDur / 720f) * 360f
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

                // 60 minute ticks + 12 hour ticks
                for (m in 0 until 60) {
                    val isHour = m % 5 == 0
                    val rad = Math.toRadians(-90.0 + (m / 60.0) * 360.0)
                    val outerR = radius - strokeWidth / 2f - 4.dp.toPx()
                    val innerR = outerR - (if (isHour) 9.dp.toPx() else 4.dp.toPx())
                    drawLine(
                        color = if (isHour) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.3f),
                        start = Offset(center.x + (outerR * cos(rad)).toFloat(), center.y + (outerR * sin(rad)).toFloat()),
                        end = Offset(center.x + (innerR * cos(rad)).toFloat(), center.y + (innerR * sin(rad)).toFloat()),
                        strokeWidth = if (isHour) 2.dp.toPx() else 1.dp.toPx()
                    )
                }

                // Numbers 12, 1..11 inside the ring
                val normalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.rgb(203, 213, 225)
                    textSize = 13.sp.toPx()
                    textAlign = Paint.Align.CENTER
                    typeface = Typeface.DEFAULT
                }
                val majorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.WHITE
                    textSize = 16.sp.toPx()
                    textAlign = Paint.Align.CENTER
                    typeface = Typeface.DEFAULT_BOLD
                }

                for (h in 0 until 12) {
                    val label = if (h == 0) "12" else "$h"
                    val isMajor = h % 3 == 0
                    val rad = Math.toRadians(-90.0 + (h / 12.0) * 360.0)
                    val labelR = radius - strokeWidth / 2f - 25.dp.toPx()
                    val lx = center.x + (labelR * cos(rad)).toFloat()
                    val ly = center.y + (labelR * sin(rad)).toFloat() + 5.dp.toPx()
                    drawContext.canvas.nativeCanvas.drawText(
                        label, lx, ly, if (isMajor) majorPaint else normalPaint
                    )
                }

                // Real-time hour & minute hands if now is in selected half
                if (now != null && (now.hour >= 12) == isPm) {
                    val hourIn12 = (now.hour % 12) + now.minute / 60f
                    val hourRad = Math.toRadians(-90.0 + (hourIn12 / 12.0) * 360.0)
                    val hourLen = radius * 0.45f
                    drawLine(
                        color = Color.White,
                        start = center,
                        end = Offset(center.x + (hourLen * cos(hourRad)).toFloat(), center.y + (hourLen * sin(hourRad)).toFloat()),
                        strokeWidth = 4.dp.toPx(),
                        cap = StrokeCap.Round
                    )

                    val minRad = Math.toRadians(-90.0 + (now.minute / 60.0) * 360.0)
                    val minLen = radius * 0.68f
                    drawLine(
                        color = AccentSky,
                        start = center,
                        end = Offset(center.x + (minLen * cos(minRad)).toFloat(), center.y + (minLen * sin(minRad)).toFloat()),
                        strokeWidth = 2.5.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawCircle(color = AccentSky, radius = 5.dp.toPx(), center = center)
                }
            }
        }
    }
}

@Composable
private fun TimelineBar12h(intervals: List<TimeInterval>, isPm: Boolean, now: LocalTime?) {
    val halfStartMin = if (isPm) 720 else 0
    val halfEndMin = if (isPm) 1440 else 720

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CardDark)
            .border(1.dp, BorderDark, RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .clip(RoundedCornerShape(13.dp))
            ) {
                // 24 steps of 30 min each for the 12h half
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
                BoxWithConstraints(modifier = Modifier.fillMaxWidth().height(26.dp)) {
                    Box(
                        modifier = Modifier
                            .offset(x = maxWidth * fraction - 1.5.dp)
                            .width(3.dp)
                            .fillMaxHeight()
                            .background(Color.White)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        val labels = if (isPm) listOf("12", "15", "18", "21", "24") else listOf("00", "03", "06", "09", "12")
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            labels.forEach { Text(it, fontSize = 11.sp, color = Color(0xFF94A3B8)) }
        }
    }
}

@Composable
private fun HourlyGrid24h(intervals: List<TimeInterval>, currentHour: Int) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CardDark)
            .border(1.dp, BorderDark, RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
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
                            .height(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(statusColor(st))
                            .then(
                                if (isCurrent) Modifier.border(2.dp, Color.White, RoundedCornerShape(10.dp))
                                else Modifier
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "%02d:00".format(hour),
                            color = Color.White,
                            fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        LegendRow()
    }
}

@Composable
private fun LegendRow() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        LegendItem(ColorOnSolid, "Є")
        LegendItem(ColorOff, "Немає")
        LegendItem(ColorMaybe, "Можливо")
    }
}

@Composable
private fun LegendItem(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(color))
        Text(label, fontSize = 12.sp, color = Color(0xFF94A3B8))
    }
}

@Composable
private fun IntervalRow(iv: TimeInterval) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardDark)
            .border(1.dp, BorderDark, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("${iv.start} – ${iv.end}", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Color.White)
        Text(iv.status.label, color = statusSolidColor(iv.status), fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}
