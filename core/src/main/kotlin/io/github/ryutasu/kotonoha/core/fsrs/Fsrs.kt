package io.github.ryutasu.kotonoha.core.fsrs

import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong

// Kotlin port of FSRS-6 as implemented by py-fsrs 6.3.4.
// Copyright (c) 2022 Open Spaced Repetition, MIT License: see third_party/py-fsrs-LICENSE.txt.
// Times are epoch milliseconds (UTC). Verified against tools/gen_fsrs_reference.py vectors.

enum class Rating(val value: Int) {
    Again(1), Hard(2), Good(3), Easy(4);

    companion object {
        fun fromValue(value: Int): Rating = entries.first { it.value == value }
    }
}

enum class State(val value: Int) {
    Learning(1), Review(2), Relearning(3);

    companion object {
        fun fromValue(value: Int): State = entries.first { it.value == value }
    }
}

data class FsrsCard(
    val state: State,
    val step: Int?,
    val stability: Double?,
    val difficulty: Double?,
    val dueMillis: Long,
    val lastReviewMillis: Long?,
) {
    companion object {
        fun new(dueMillis: Long) = FsrsCard(State.Learning, 0, null, null, dueMillis, null)
    }
}

class FsrsScheduler(
    val parameters: List<Double> = DEFAULT_PARAMETERS,
    val desiredRetention: Double = 0.9,
    val learningStepsMillis: List<Long> = listOf(MINUTE, 10 * MINUTE),
    val relearningStepsMillis: List<Long> = listOf(10 * MINUTE),
    val maximumIntervalDays: Int = 36500,
    val enableFuzzing: Boolean = true,
    private val random: () -> Double = { Math.random() },
) {
    private val w = parameters
    private val decay = -w[20]
    private val factor = 0.9.pow(1 / decay) - 1

    init {
        require(parameters.size == 21) { "Expected 21 parameters, got ${parameters.size}" }
        require(desiredRetention in 0.7..0.99) { "desiredRetention out of range: $desiredRetention" }
    }

    fun retrievability(card: FsrsCard, nowMillis: Long): Double {
        val last = card.lastReviewMillis ?: return 0.0
        val s = card.stability ?: return 0.0
        val elapsedDays = max(0L, floorDays(nowMillis - last))
        return (1 + factor * elapsedDays / s).pow(decay)
    }

    fun preview(card: FsrsCard, nowMillis: Long): Map<Rating, FsrsCard> =
        Rating.entries.associateWith { review(card, it, nowMillis) }

    fun review(card: FsrsCard, rating: Rating, nowMillis: Long): FsrsCard {
        val daysSince = card.lastReviewMillis?.let { floorDays(nowMillis - it) }
        var state = card.state
        var step = card.step
        val s: Double
        val d: Double
        val interval: Long

        fun updateMemory(): Pair<Double, Double> {
            val cs = card.stability
            val cd = card.difficulty
            return when {
                cs == null || cd == null -> initialStability(rating) to initialDifficulty(rating, clamp = true)
                daysSince != null && daysSince < 1 -> shortTermStability(cs, rating) to nextDifficulty(cd, rating)
                else -> nextStability(cd, cs, retrievability(card, nowMillis), rating) to nextDifficulty(cd, rating)
            }
        }

        when (card.state) {
            State.Learning, State.Relearning -> {
                val steps = if (card.state == State.Learning) learningStepsMillis else relearningStepsMillis
                val (ns, nd) = updateMemory()
                s = ns; d = nd
                val curStep = step ?: 0
                if (steps.isEmpty() || (curStep >= steps.size && rating != Rating.Again)) {
                    state = State.Review; step = null
                    interval = nextIntervalDays(s) * DAY
                } else when (rating) {
                    Rating.Again -> { step = 0; interval = steps[0] }
                    Rating.Hard -> interval = when {
                        curStep == 0 && steps.size == 1 -> (steps[0] * 1.5).toLong()
                        curStep == 0 -> (steps[0] + steps[1]) / 2
                        else -> steps[curStep]
                    }
                    Rating.Good -> if (curStep + 1 == steps.size) {
                        state = State.Review; step = null
                        interval = nextIntervalDays(s) * DAY
                    } else {
                        step = curStep + 1
                        interval = steps[curStep + 1]
                    }
                    Rating.Easy -> {
                        state = State.Review; step = null
                        interval = nextIntervalDays(s) * DAY
                    }
                }
            }
            State.Review -> {
                val cs = checkNotNull(card.stability)
                val cd = checkNotNull(card.difficulty)
                s = if (daysSince != null && daysSince < 1) shortTermStability(cs, rating)
                else nextStability(cd, cs, retrievability(card, nowMillis), rating)
                d = nextDifficulty(cd, rating)
                interval = if (rating == Rating.Again && relearningStepsMillis.isNotEmpty()) {
                    state = State.Relearning; step = 0
                    relearningStepsMillis[0]
                } else {
                    nextIntervalDays(s) * DAY
                }
            }
        }

        val finalInterval = if (enableFuzzing && state == State.Review) fuzz(interval) else interval
        return FsrsCard(state, step, s, d, nowMillis + finalInterval, nowMillis)
    }

    private fun clampD(d: Double) = d.coerceIn(MIN_DIFFICULTY, MAX_DIFFICULTY)
    private fun clampS(s: Double) = max(s, STABILITY_MIN)

    private fun initialStability(r: Rating) = clampS(w[r.value - 1])

    private fun initialDifficulty(r: Rating, clamp: Boolean): Double {
        val d = w[4] - exp(w[5] * (r.value - 1)) + 1
        return if (clamp) clampD(d) else d
    }

    private fun nextIntervalDays(s: Double): Long {
        val raw = (s / factor) * (desiredRetention.pow(1 / decay) - 1)
        return pyRound(raw).coerceIn(1L, maximumIntervalDays.toLong())
    }

    private fun shortTermStability(s: Double, r: Rating): Double {
        var inc = exp(w[17] * (r.value - 3 + w[18])) * s.pow(-w[19])
        if (r != Rating.Again) inc = max(inc, 1.0)
        return clampS(s * inc)
    }

    private fun nextDifficulty(d: Double, r: Rating): Double {
        val delta = -(w[6] * (r.value - 3))
        val damped = d + (10.0 - d) * delta / 9.0
        return clampD(w[7] * initialDifficulty(Rating.Easy, clamp = false) + (1 - w[7]) * damped)
    }

    private fun nextStability(d: Double, s: Double, r: Double, rating: Rating): Double {
        val next = if (rating == Rating.Again) {
            min(
                w[11] * d.pow(-w[12]) * ((s + 1).pow(w[13]) - 1) * exp((1 - r) * w[14]),
                s / exp(w[17] * w[18]),
            )
        } else {
            val hard = if (rating == Rating.Hard) w[15] else 1.0
            val easy = if (rating == Rating.Easy) w[16] else 1.0
            s * (1 + exp(w[8]) * (11 - d) * s.pow(-w[9]) * (exp((1 - r) * w[10]) - 1) * hard * easy)
        }
        return clampS(next)
    }

    private fun fuzz(intervalMillis: Long): Long {
        val days = floorDays(intervalMillis)
        if (days < 3) return intervalMillis
        var delta = 1.0
        for ((start, end, f) in FUZZ_RANGES) delta += f * max(min(days.toDouble(), end) - start, 0.0)
        val maxIvl = min(pyRound(days + delta), maximumIntervalDays.toLong())
        val minIvl = min(max(2L, pyRound(days - delta)), maxIvl)
        val fuzzed = min(floor(random() * (maxIvl - minIvl + 1) + minIvl).toLong(), maximumIntervalDays.toLong())
        return fuzzed * DAY
    }

    companion object {
        const val MINUTE = 60_000L
        const val DAY = 86_400_000L
        private const val STABILITY_MIN = 0.001
        private const val MIN_DIFFICULTY = 1.0
        private const val MAX_DIFFICULTY = 10.0
        private val FUZZ_RANGES = listOf(
            Triple(2.5, 7.0, 0.15),
            Triple(7.0, 20.0, 0.1),
            Triple(20.0, Double.POSITIVE_INFINITY, 0.05),
        )
        val DEFAULT_PARAMETERS = listOf(
            0.212, 1.2931, 2.3065, 8.2956, 6.4133, 0.8334, 3.0194, 0.001, 1.8722, 0.1666, 0.796,
            1.4835, 0.0614, 0.2629, 1.6483, 0.6014, 1.8729, 0.5425, 0.0912, 0.0658, 0.1542,
        )

        /** Python timedelta.days semantics: floor division. */
        private fun floorDays(millis: Long) = Math.floorDiv(millis, DAY)

        /** Python round(): banker's rounding. */
        private fun pyRound(x: Double): Long = Math.rint(x).toLong()
    }
}
