package io.github.ryutasu.kotonoha.core.fsrs

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FsrsSchedulerTest {
    @Serializable
    private data class RefStep(
        val rating: Int,
        val reviewedAt: Long,
        val state: Int,
        val step: Int?,
        val stability: Double,
        val difficulty: Double,
        val due: Long,
    )

    @Serializable
    private data class RefSequence(val lateness: Double, val steps: List<RefStep>)

    private val scheduler = FsrsScheduler(enableFuzzing = false)

    /** Vectors generated from py-fsrs 6.3.4 by tools/gen_fsrs_reference.py. */
    @Test
    fun matchesPyFsrsReference() {
        val text = javaClass.getResource("/fsrs-reference.json")!!.readText()
        val sequences = Json.decodeFromString<List<RefSequence>>(text)
        assertEquals(12, sequences.size)
        for ((i, seq) in sequences.withIndex()) {
            var card = FsrsCard.new(dueMillis = seq.steps.first().reviewedAt)
            for ((j, ref) in seq.steps.withIndex()) {
                card = scheduler.review(card, Rating.fromValue(ref.rating), ref.reviewedAt)
                val where = "sequence $i step $j"
                assertEquals(where, ref.state, card.state.value)
                assertEquals(where, ref.step, card.step)
                assertEquals(where, ref.stability, card.stability!!, 1e-9)
                assertEquals(where, ref.difficulty, card.difficulty!!, 1e-9)
                assertEquals(where, ref.due, card.dueMillis)
                assertEquals(where, ref.reviewedAt, card.lastReviewMillis)
            }
        }
    }

    @Test
    fun newCardGoodGoesToSecondLearningStep() {
        val now = 1_000_000_000_000L
        val card = scheduler.review(FsrsCard.new(now), Rating.Good, now)
        assertEquals(State.Learning, card.state)
        assertEquals(1, card.step)
        assertEquals(now + 10 * 60_000L, card.dueMillis)
    }

    @Test
    fun previewGivesOneOutcomePerRatingWithoutMutating() {
        val now = 1_000_000_000_000L
        val card = FsrsCard.new(now)
        val preview = scheduler.preview(card, now)
        assertEquals(Rating.entries.toSet(), preview.keys)
        assertEquals(now + 60_000L, preview.getValue(Rating.Again).dueMillis)
        assertEquals(State.Review, preview.getValue(Rating.Easy).state)
        assertNull(card.stability)
    }

    @Test
    fun fuzzStaysWithinRangeAndAboveTwoDays() {
        val fuzzy = FsrsScheduler(enableFuzzing = true, random = { 0.999 })
        val plain = FsrsScheduler(enableFuzzing = false)
        val day = 86_400_000L
        var a = FsrsCard.new(0)
        var b = FsrsCard.new(0)
        var now = 0L
        repeat(6) {
            a = fuzzy.review(a, Rating.Good, now)
            b = plain.review(b, Rating.Good, now)
            if (b.state == State.Review) {
                val plainDays = (b.dueMillis - now) / day
                val fuzzDays = (a.dueMillis - now) / day
                if (plainDays >= 3) assertTrue("fuzz $fuzzDays vs $plainDays", fuzzDays >= plainDays)
            }
            now = b.dueMillis
            a = a.copy(dueMillis = b.dueMillis)
        }
    }

    @Test
    fun retrievabilityIsOneRightAfterReviewAndDecays() {
        val now = 0L
        val card = scheduler.review(scheduler.review(FsrsCard.new(now), Rating.Good, now), Rating.Good, now + 600_000)
        assertEquals(1.0, scheduler.retrievability(card, card.lastReviewMillis!!), 1e-9)
        assertTrue(scheduler.retrievability(card, card.lastReviewMillis!! + 30L * 86_400_000) < 0.9)
    }
}
