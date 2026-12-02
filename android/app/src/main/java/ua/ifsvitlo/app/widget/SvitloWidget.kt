package ua.ifsvitlo.app.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import kotlinx.coroutines.launch
import ua.ifsvitlo.app.MainActivity
import ua.ifsvitlo.app.data.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.cos
import kotlin.math.sin

class SvitloWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = ScheduleRepository(context)
        val queue = repo.getSelectedQueue()
        val mode = repo.getWidgetMode()
        val todayStr = LocalDate.now().format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
        var schedule = repo.loadCache(queue)
        if (schedule == null || schedule.today.date != todayStr) {
            schedule = repo.fetchSchedule(queue).getOrNull() ?: schedule
        }

        provideContent {
            WidgetContent(queue = queue, mode = mode, schedule = schedule)
        }
    }
}

class RefreshWidgetAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val repo = ScheduleRepository(context)
        val queue = repo.getSelectedQueue()
        repo.fetchSchedule(queue)
        SvitloWidget().updateAll(context)
    }
}

@Composable
private fun WidgetContent(
    queue: String,
    mode: WidgetDisplayMode,
    schedule: QueueSchedule?
) {
    val now = LocalTime.now()
    val info = schedule?.let {
        computeNextChange(it.today.intervals, it.tomorrow?.intervals, now)
    }
    val statusColor = when (info?.currentStatus) {
        LightStatus.OFF -> Color(0xFFEF4444)
        LightStatus.MAYBE -> Color(0xFFF59E0B)
        else -> Color(0xFF22C55E)
    }

    val timerText = if (info == null) {
        "Оновіть у додатку"
    } else if (info.nextChangeTime == null) {
        "До кінця доби змін немає"
    } else {
        val actionWord = if (info.nextStatus == LightStatus.ON) "Увімкнуть" else "Вимкнуть"
        val mins = info.secondsRemaining / 60
        val h = mins / 60
        val m = mins % 60
        val dur = if (h > 0) "${h}г ${m}хв" else "${m}хв"
        val target = if (info.isTomorrow) "завтра о ${info.nextChangeTime}" else "о ${info.nextChangeTime}"
        "$actionWord через $dur ($target)"
    }

    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(Color(0xFF171A21))
            .padding(10.dp)
            .clickable(actionStartActivity<MainActivity>()),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(
                text = "Черга $queue • ${info?.currentStatus?.label ?: "Немає даних"}",
                style = TextStyle(
                    color = ColorProvider(statusColor),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            )
            Spacer(modifier = GlanceModifier.height(2.dp))
            Text(
                text = timerText,
                style = TextStyle(
                    color = ColorProvider(Color(0xFFF8FAFC)),
                    fontSize = 12.sp
                )
            )
            if (schedule != null && mode == WidgetDisplayMode.BAR_24H) {
                Spacer(modifier = GlanceModifier.height(6.dp))
                WidgetBar12h(schedule.today.intervals, now.hour >= 12)
            } else if (schedule != null && mode == WidgetDisplayMode.GRID_24H) {
                Spacer(modifier = GlanceModifier.height(6.dp))
                WidgetGrid24h(schedule.today.intervals)
            }
        }

        if (schedule != null && mode == WidgetDisplayMode.CLOCK_24H) {
            Spacer(modifier = GlanceModifier.width(8.dp))
            val bmp = renderClock12hBitmap(schedule.today.intervals, now)
            Image(
                provider = ImageProvider(bmp),
                contentDescription = "12h Clock",
                modifier = GlanceModifier.size(62.dp).clickable(actionRunCallback<RefreshWidgetAction>())
            )
        } else {
            Spacer(modifier = GlanceModifier.width(6.dp))
            Text(
                text = "↻",
                style = TextStyle(color = ColorProvider(Color(0xFF38BDF8)), fontSize = 18.sp, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier.padding(4.dp).clickable(actionRunCallback<RefreshWidgetAction>())
            )
        }
    }
}

@Composable
private fun WidgetBar12h(intervals: List<TimeInterval>, isPm: Boolean) {
    val halfStart = if (isPm) 720 else 0
    Row(modifier = GlanceModifier.fillMaxWidth().height(8.dp)) {
        for (step in 0 until 24) {
            val midMin = halfStart + step * 30 + 15
            val st = intervals.firstOrNull {
                midMin in parseMinutes(it.start) until parseMinutes(it.end)
            }?.status ?: LightStatus.ON
            val color = when (st) {
                LightStatus.ON -> Color(0xFF22C55E)
                LightStatus.OFF -> Color(0xFFEF4444)
                LightStatus.MAYBE -> Color(0xFFF59E0B)
            }
            Box(
                modifier = GlanceModifier
                    .defaultWeight()
                    .fillMaxHeight()
                    .background(color)
            ) {}
        }
    }
}

@Composable
private fun WidgetGrid24h(intervals: List<TimeInterval>) {
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        for (row in 0 until 2) {
            Row(modifier = GlanceModifier.fillMaxWidth().height(8.dp)) {
                for (col in 0 until 12) {
                    val hour = row * 12 + col
                    val st = statusForHour(intervals, hour)
                    val color = when (st) {
                        LightStatus.ON -> Color(0xFF22C55E)
                        LightStatus.OFF -> Color(0xFFEF4444)
                        LightStatus.MAYBE -> Color(0xFFF59E0B)
                    }
                    Box(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .fillMaxHeight()
                            .background(color)
                    ) {}
                    if (col < 11) {
                        Spacer(modifier = GlanceModifier.width(1.dp))
                    }
                }
            }
            if (row == 0) Spacer(modifier = GlanceModifier.height(2.dp))
        }
    }
}

private fun renderClock12hBitmap(intervals: List<TimeInterval>, now: LocalTime): Bitmap {
    val size = 180
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val stroke = 16f
    val pad = 6f
    val rect = RectF(pad + stroke / 2f, pad + stroke / 2f, size - pad - stroke / 2f, size - pad - stroke / 2f)
    val cx = size / 2f
    val cy = size / 2f
    val radius = (size - pad * 2 - stroke) / 2f

    // Dial background
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.rgb(30, 35, 45)
        style = Paint.Style.FILL
    }
    canvas.drawCircle(cx, cy, radius - stroke / 2f, bgPaint)

    val isPm = now.hour >= 12
    val halfStart = if (isPm) 720 else 0
    val halfEnd = if (isPm) 1440 else 720

    val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
    }

    intervals.forEach { iv ->
        val s = maxOf(parseMinutes(iv.start), halfStart)
        val e = minOf(parseMinutes(iv.end), halfEnd)
        if (e > s) {
            val startAngle = -90f + ((s - halfStart) / 720f) * 360f
            val sweep = ((e - s) / 720f) * 360f
            arcPaint.color = when (iv.status) {
                LightStatus.ON -> android.graphics.Color.argb(210, 34, 197, 94)
                LightStatus.OFF -> android.graphics.Color.rgb(239, 68, 68)
                LightStatus.MAYBE -> android.graphics.Color.rgb(245, 158, 11)
            }
            canvas.drawArc(rect, startAngle, sweep, false, arcPaint)
        }
    }

    // Numbers 12, 1..11
    val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textSize = 14f
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    for (h in 0 until 12) {
        val label = if (h == 0) "12" else "$h"
        val rad = Math.toRadians(-90.0 + (h / 12.0) * 360.0)
        val lr = radius - stroke / 2f - 16f
        canvas.drawText(
            label,
            cx + (lr * cos(rad)).toFloat(),
            cy + (lr * sin(rad)).toFloat() + 5f,
            numPaint
        )
    }

    // Hour & minute hands
    val hourIn12 = (now.hour % 12) + now.minute / 60f
    val hRad = Math.toRadians(-90.0 + (hourIn12 / 12.0) * 360.0)
    val hourPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        strokeWidth = 5f
        strokeCap = Paint.Cap.ROUND
    }
    canvas.drawLine(cx, cy, cx + (radius * 0.42f * cos(hRad)).toFloat(), cy + (radius * 0.42f * sin(hRad)).toFloat(), hourPaint)

    val mRad = Math.toRadians(-90.0 + (now.minute / 60.0) * 360.0)
    val minPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.rgb(56, 189, 248)
        strokeWidth = 3f
        strokeCap = Paint.Cap.ROUND
    }
    canvas.drawLine(cx, cy, cx + (radius * 0.65f * cos(mRad)).toFloat(), cy + (radius * 0.65f * sin(mRad)).toFloat(), minPaint)
    canvas.drawCircle(cx, cy, 4f, minPaint)

    return bmp
}

class SvitloWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SvitloWidget()

    override fun onUpdate(
        context: Context,
        appWidgetManager: android.appwidget.AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        scheduleTick(context)
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        scheduleTick(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        cancelTick(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TICK) {
            scheduleTick(context)
            val pendingResult = goAsync()
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                try {
                    SvitloWidget().updateAll(context)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    companion object {
        private const val ACTION_TICK = "ua.ifsvitlo.app.WIDGET_TICK"

        fun scheduleTick(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val pi = tickPendingIntent(context)
            val now = System.currentTimeMillis()
            val nextMinute = ((now / 60_000L) + 1L) * 60_000L
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC,
                nextMinute,
                pi
            )
        }

        fun cancelTick(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            alarmManager.cancel(tickPendingIntent(context))
        }

        private fun tickPendingIntent(context: Context): PendingIntent {
            val intent = Intent(context, SvitloWidgetReceiver::class.java).apply { action = ACTION_TICK }
            return PendingIntent.getBroadcast(
                context,
                2001,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
