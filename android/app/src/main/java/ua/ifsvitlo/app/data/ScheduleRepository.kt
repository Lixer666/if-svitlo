package ua.ifsvitlo.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class ScheduleRepository(private val context: Context) {

    companion object {
        val ALL_QUEUES = listOf(
            "1.1", "1.2", "2.1", "2.2", "3.1", "3.2",
            "4.1", "4.2", "5.1", "5.2", "6.1", "6.2"
        )
        private const val PREFS_NAME = "svitlo_prefs"
        private const val KEY_QUEUE = "selected_queue"
        private const val KEY_WIDGET_MODE = "widget_display_mode"
        private const val KEY_CACHED_JSON = "cached_schedule_json"
        private const val KEY_LAST_SYNC_MILLIS = "last_sync_millis"
        private const val KEY_LAST_SYNC_TIME = "last_sync_time"
        private const val DIRECT_API_BASE = "https://be-svitlo.oe.if.ua/schedule-by-queue?queue="
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getSelectedQueue(): String = prefs.getString(KEY_QUEUE, "1.1") ?: "1.1"

    fun setSelectedQueue(queue: String) {
        prefs.edit().putString(KEY_QUEUE, queue).apply()
    }

    fun getWidgetMode(): WidgetDisplayMode {
        val raw = prefs.getString(KEY_WIDGET_MODE, WidgetDisplayMode.CLOCK_24H.name)
        return runCatching { WidgetDisplayMode.valueOf(raw ?: "") }
            .getOrDefault(WidgetDisplayMode.CLOCK_24H)
    }

    fun setWidgetMode(mode: WidgetDisplayMode) {
        prefs.edit().putString(KEY_WIDGET_MODE, mode.name).apply()
    }

    fun getLastSyncTime(): String = prefs.getString(KEY_LAST_SYNC_TIME, "") ?: ""

    fun shouldSkipBackgroundSync(): Boolean {
        val last = prefs.getLong(KEY_LAST_SYNC_MILLIS, 0L)
        return System.currentTimeMillis() - last < 5 * 60_000L
    }

    suspend fun fetchSchedule(queue: String): Result<QueueSchedule> = withContext(Dispatchers.IO) {
        try {
            val raw = httpGet("$DIRECT_API_BASE$queue")
            val parsed = parseDirectApi(queue, raw)
            saveCache(parsed)
            val nowTime = java.time.LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
            prefs.edit()
                .putLong(KEY_LAST_SYNC_MILLIS, System.currentTimeMillis())
                .putString(KEY_LAST_SYNC_TIME, nowTime)
                .apply()
            Result.success(parsed)
        } catch (directErr: Exception) {
            loadCache(queue)?.let { Result.success(it) }
                ?: Result.failure(directErr)
        }
    }

    fun hasScheduleChanged(old: QueueSchedule?, new: QueueSchedule): Boolean {
        if (old == null) return false
        return old.today.intervals != new.today.intervals ||
            old.tomorrow?.intervals != new.tomorrow?.intervals
    }

    fun loadCache(queue: String): QueueSchedule? {
        val raw = prefs.getString("${KEY_CACHED_JSON}_$queue", null) ?: return null
        return try {
            val obj = JSONObject(raw)
            if (obj.optString("queue") != queue) return null
            val fmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")
            val todayStr = LocalDate.now().format(fmt)
            val tomorrowStr = LocalDate.now().plusDays(1).format(fmt)

            val cachedToday = parseDayObject(obj.getJSONObject("today"))
            val cachedTomorrow = obj.optJSONObject("tomorrow")?.let { parseDayObject(it) }

            val (resolvedToday, resolvedTomorrow) = when {
                cachedToday.date == todayStr -> {
                    cachedToday to cachedTomorrow?.takeIf { it.date == tomorrowStr }
                }
                cachedTomorrow?.date == todayStr -> {
                    cachedTomorrow to null
                }
                else -> return null
            }

            QueueSchedule(
                queue = queue,
                approvedSince = obj.optString("approvedSince", ""),
                source = "Кеш",
                emergency = obj.optBoolean("emergency", false),
                today = resolvedToday,
                tomorrow = resolvedTomorrow
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun saveCache(schedule: QueueSchedule) {
        val obj = JSONObject().apply {
            put("queue", schedule.queue)
            put("approvedSince", schedule.approvedSince)
            put("emergency", schedule.emergency)
            put("today", dayToJson(schedule.today))
            schedule.tomorrow?.let { put("tomorrow", dayToJson(it)) }
        }
        prefs.edit().putString("${KEY_CACHED_JSON}_${schedule.queue}", obj.toString()).apply()
    }

    private fun dayToJson(day: DaySchedule): JSONObject {
        val arr = JSONArray()
        day.intervals.forEach { iv ->
            arr.put(JSONObject().apply {
                put("start", iv.start)
                put("end", iv.end)
                put("status", iv.status.name)
            })
        }
        return JSONObject().apply {
            put("date", day.date)
            put("intervals", arr)
        }
    }

    private fun parseDayObject(obj: JSONObject): DaySchedule {
        val arr = obj.getJSONArray("intervals")
        val list = (0 until arr.length()).map { i ->
            val item = arr.getJSONObject(i)
            TimeInterval(
                start = item.getString("start"),
                end = item.getString("end"),
                status = LightStatus.valueOf(item.getString("status"))
            )
        }
        return DaySchedule(obj.getString("date"), list)
    }

    private fun parseDirectApi(queue: String, raw: String): QueueSchedule {
        val arr = JSONArray(raw)
        val fmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")
        val todayStr = LocalDate.now().format(fmt)
        val tomorrowStr = LocalDate.now().plusDays(1).format(fmt)

        var approvedSince = ""
        val dayMap = mutableMapOf<String, List<TimeInterval>>()

        for (i in 0 until arr.length()) {
            val dayObj = arr.getJSONObject(i)
            val date = dayObj.optString("eventDate", "")
            val approved = dayObj.optString("scheduleApprovedSince", "")
            if (approved.isNotEmpty()) approvedSince = approved

            val queuesObj = dayObj.optJSONObject("queues")
            val rawSlots = queuesObj?.optJSONArray(queue) ?: JSONArray()
            dayMap[date] = buildTimeline(rawSlots)
        }

        val todayIntervals = dayMap[todayStr] ?: listOf(TimeInterval("00:00", "24:00", LightStatus.ON))
        val tomorrowIntervals = dayMap[tomorrowStr]

        return QueueSchedule(
            queue = queue,
            approvedSince = approvedSince,
            source = "be-svitlo.oe.if.ua",
            emergency = false,
            today = DaySchedule(todayStr, todayIntervals),
            tomorrow = tomorrowIntervals?.let { DaySchedule(tomorrowStr, it) }
        )
    }

    private fun parseGithubFallback(queue: String, raw: String): QueueSchedule {
        val root = JSONObject(raw)
        val qObj = root.getJSONObject("queues").getJSONObject(queue)
        val todayObj = qObj.getJSONObject("today")
        val tomorrowObj = qObj.optJSONObject("tomorrow")

        return QueueSchedule(
            queue = queue,
            approvedSince = qObj.optString("approved_since", ""),
            source = "GitHub (резерв)",
            emergency = root.optBoolean("emergency", false),
            today = parseNormalizedDay(todayObj),
            tomorrow = if (tomorrowObj != null && tomorrowObj.optJSONArray("intervals")?.length() ?: 0 > 0) {
                parseNormalizedDay(tomorrowObj)
            } else null
        )
    }

    private fun parseNormalizedDay(obj: JSONObject): DaySchedule {
        val arr = obj.getJSONArray("intervals")
        val list = (0 until arr.length()).map { i ->
            val item = arr.getJSONObject(i)
            val status = when (item.getString("status")) {
                "off" -> LightStatus.OFF
                "maybe" -> LightStatus.MAYBE
                else -> LightStatus.ON
            }
            TimeInterval(item.getString("start"), item.getString("end"), status)
        }
        return DaySchedule(obj.getString("date"), list)
    }

    private fun buildTimeline(rawSlots: JSONArray): List<TimeInterval> {
        if (rawSlots.length() == 0) {
            return listOf(TimeInterval("00:00", "24:00", LightStatus.ON))
        }
        val slots = (0 until rawSlots.length()).map { i ->
            val o = rawSlots.getJSONObject(i)
            val rawStart = o.getString("from")
            val rawEnd = o.getString("to")
            val end = if (rawEnd == "00:00") "24:00" else rawEnd
            Triple(
                rawStart,
                end,
                when (o.optInt("status", 1)) {
                    1 -> LightStatus.OFF
                    2 -> LightStatus.MAYBE
                    else -> LightStatus.ON
                }
            )
        }.sortedBy { it.first }

        val result = mutableListOf<TimeInterval>()
        var cursor = "00:00"
        for ((start, end, status) in slots) {
            if (start > cursor) {
                result.add(TimeInterval(cursor, start, LightStatus.ON))
            }
            result.add(TimeInterval(start, end, status))
            if (end > cursor) cursor = end
        }
        if (cursor < "24:00") {
            result.add(TimeInterval(cursor, "24:00", LightStatus.ON))
        }
        return result
    }

    private fun httpGet(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Accept", "application/json")
        }
        return conn.inputStream.bufferedReader().use { it.readText() }
    }
}
