package io.github.ryutasu.kotonoha.core.study

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class StudyTest {
    private val now = 1_000_000_000_000L
    private val min = 60_000L

    @Test fun dueCardsComeBeforeNewOnes() {
        val next = ReviewQueue.next(listOf(DueItem("a", now - 5), DueItem("b", now - 10)), listOf("n1"), 5, now)
        assertEquals(NextCard("b", isNew = false), next)
    }

    @Test fun newCardWhenNothingDueAndQuotaLeft() {
        assertEquals(NextCard("n1", true), ReviewQueue.next(listOf(DueItem("a", now + 5 * min)), listOf("n1"), 1, now))
    }

    @Test fun learnAheadOnlyWhenNoNewLeft() {
        assertEquals(NextCard("a", false), ReviewQueue.next(listOf(DueItem("a", now + 5 * min)), listOf("n1"), 0, now))
        assertNull(ReviewQueue.next(listOf(DueItem("a", now + 25 * min)), emptyList(), 0, now))
    }

    @Test fun studyDayRollsOverAt4am() {
        val zone = ZoneId.of("Asia/Taipei")
        val at = { h: Int -> ZonedDateTime.of(2026, 12, 12, h, 0, 0, 0, zone).toInstant().toEpochMilli() }
        assertEquals(LocalDate.of(2026, 12, 11), StudyDay.of(at(3), zone))
        assertEquals(LocalDate.of(2026, 12, 12), StudyDay.of(at(4), zone))
        assertEquals(at(4), StudyDay.startMillis(LocalDate.of(2026, 12, 12), zone))
    }

    @Test fun streakCountsBackFromTodayOrYesterday() {
        val d = LocalDate.of(2026, 12, 12)
        assertEquals(3, StudyDay.streak(setOf(d, d.minusDays(1), d.minusDays(2), d.minusDays(4)), d))
        assertEquals(2, StudyDay.streak(setOf(d.minusDays(1), d.minusDays(2)), d))
        assertEquals(0, StudyDay.streak(setOf(d.minusDays(2)), d))
    }

    @Test fun nextJlptIsFirstSundayOfJulyOrDecember() {
        assertEquals(LocalDate.of(2026, 12, 6), JlptCalendar.nextExam(LocalDate.of(2026, 7, 6)))
        assertEquals(LocalDate.of(2026, 12, 6), JlptCalendar.nextExam(LocalDate.of(2026, 12, 6)))
        assertEquals(LocalDate.of(2027, 7, 4), JlptCalendar.nextExam(LocalDate.of(2026, 12, 12)))
    }
}
