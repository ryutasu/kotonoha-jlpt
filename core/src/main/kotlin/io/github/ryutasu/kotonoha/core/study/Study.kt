package io.github.ryutasu.kotonoha.core.study

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

data class DueItem(val key: String, val dueMillis: Long)
data class NextCard(val key: String, val isNew: Boolean)

object ReviewQueue {
    const val LEARN_AHEAD_MILLIS = 20 * 60_000L

    /** Due cards first (oldest due first), then new cards, then learning cards due within 20 minutes. */
    fun next(due: List<DueItem>, newKeys: List<String>, newRemaining: Int, nowMillis: Long): NextCard? {
        val earliest = due.minByOrNull { it.dueMillis }
        if (earliest != null && earliest.dueMillis <= nowMillis) return NextCard(earliest.key, false)
        if (newRemaining > 0) newKeys.firstOrNull()?.let { return NextCard(it, true) }
        if (earliest != null && earliest.dueMillis <= nowMillis + LEARN_AHEAD_MILLIS) return NextCard(earliest.key, false)
        return null
    }
}

/** A study day starts at 04:00 local time, so late-night reviews count for the previous day. */
object StudyDay {
    private const val ROLLOVER_HOUR = 4L

    fun of(millis: Long, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(millis).atZone(zone).minusHours(ROLLOVER_HOUR).toLocalDate()

    fun startMillis(day: LocalDate, zone: ZoneId): Long =
        day.atStartOfDay(zone).plusHours(ROLLOVER_HOUR).toInstant().toEpochMilli()

    /** Consecutive study days ending today, or yesterday if today has no reviews yet. */
    fun streak(days: Set<LocalDate>, today: LocalDate): Int {
        var d = if (today in days) today else today.minusDays(1)
        var n = 0
        while (d in days) { n++; d = d.minusDays(1) }
        return n
    }
}

/** JLPT is held on the first Sunday of July and December. */
object JlptCalendar {
    fun nextExam(today: LocalDate): LocalDate =
        generateSequence(today.year) { it + 1 }
            .flatMap { y -> sequenceOf(7, 12).map { m -> LocalDate.of(y, m, 1).with(TemporalAdjusters.firstInMonth(DayOfWeek.SUNDAY)) } }
            .first { !it.isBefore(today) }
}
