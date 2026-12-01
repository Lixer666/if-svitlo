package ua.ifsvitlo.app.data

import java.time.LocalTime

enum class LightStatus(val label: String) {
    ON("Світло є"),
    OFF("Відключення"),
    MAYBE("Можливе відключення")
}

enum class WidgetDisplayMode(val label: String) {
    CLOCK_24H("Годинник"),
    BAR_24H("Шкала"),
    GRID_24H("Сітка")
}

data class TimeInterval(
    val start: String,
    val end: String,
    val status: LightStatus
)

data class DaySchedule(
    val date: String,
    val intervals: List<TimeInterval>
)

data class QueueSchedule(
    val queue: String,
    val approvedSince: String,
    val source: String,
    val emergency: Boolean,
    val today: DaySchedule,
    val tomorrow: DaySchedule?
)

data class NextChangeInfo(
    val currentStatus: LightStatus,
    val nextStatus: LightStatus?,
    val nextChangeTime: String?,
    val secondsRemaining: Long,
    val isTomorrow: Boolean = false
)

fun computeNextChange(
    todayIntervals: List<TimeInterval>,
    tomorrowIntervals: List<TimeInterval>? = null,
    now: LocalTime = LocalTime.now()
): NextChangeInfo {
    val nowMinutes = now.hour * 60 + now.minute
    val currentIdx = todayIntervals.indexOfFirst { iv ->
        nowMinutes in parseMinutes(iv.start) until parseMinutes(iv.end)
    }.let { if (it == -1) 0 else it }

    val currentStatus = todayIntervals.getOrNull(currentIdx)?.status ?: LightStatus.ON

    // Find next interval today with a different status
    for (i in (currentIdx + 1) until todayIntervals.size) {
        val iv = todayIntervals[i]
        if (iv.status != currentStatus) {
            val startMin = parseMinutes(iv.start)
            val secLeft = (startMin - nowMinutes) * 60L - now.second
            return NextChangeInfo(
                currentStatus = currentStatus,
                nextStatus = iv.status,
                nextChangeTime = iv.start,
                secondsRemaining = maxOf(0L, secLeft),
                isTomorrow = false
            )
        }
    }

    // No more changes today; check tomorrow if available
    if (!tomorrowIntervals.isNullOrEmpty()) {
        for (iv in tomorrowIntervals) {
            if (iv.status != currentStatus) {
                val startMin = parseMinutes(iv.start)
                val secLeft = ((24 * 60 - nowMinutes) + startMin) * 60L - now.second
                return NextChangeInfo(
                    currentStatus = currentStatus,
                    nextStatus = iv.status,
                    nextChangeTime = iv.start,
                    secondsRemaining = maxOf(0L, secLeft),
                    isTomorrow = true
                )
            }
        }
    }

    return NextChangeInfo(
        currentStatus = currentStatus,
        nextStatus = null,
        nextChangeTime = null,
        secondsRemaining = 0L,
        isTomorrow = false
    )
}

fun statusForHour(intervals: List<TimeInterval>, hour: Int): LightStatus {
    val midMin = hour * 60 + 30
    for (iv in intervals) {
        if (midMin in parseMinutes(iv.start) until parseMinutes(iv.end)) {
            return iv.status
        }
    }
    return LightStatus.ON
}

fun parseMinutes(hhmm: String): Int {
    if (hhmm == "24:00") return 24 * 60
    val parts = hhmm.split(":")
    if (parts.size != 2) return 0
    return (parts[0].toIntOrNull() ?: 0) * 60 + (parts[1].toIntOrNull() ?: 0)
}
