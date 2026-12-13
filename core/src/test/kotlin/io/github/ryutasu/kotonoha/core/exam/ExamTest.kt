package io.github.ryutasu.kotonoha.core.exam

import io.github.ryutasu.kotonoha.core.practice.Question
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExamTest {
    private fun q(key: String, section: String, ref: String?, level: Int? = 2, subtype: String? = null) =
        Question("book", "書", key, level, section, subtype, ref, null, "問", listOf("a", "b", "c", "d"), 0, null, null, null)

    private val questions = listOf(
        q("v1", "vocab", "模擬試験第1回 問1", subtype = "漢字読み"), q("v2", "vocab", "模擬試験第1回 問2", subtype = "漢字読み"),
        q("g1", "grammar", "模擬試験第1回 問3", subtype = "文法形式"), q("r1", "reading", "模擬試験第1回 問4"),
        q("l1", "listening", "模擬試験第1回 聴解 問題1 1番", subtype = "課題理解"),
        q("w1", "vocab", "模擬試験第2回 問1"), q("p1", "vocab", "p.10"), q("x1", "vocab", "模擬試験第3回 問1", level = null),
        q("y1", "grammar", "2019-07 問5", level = 1),
    )

    @Test fun groupsMockAndPastExamsAndSkipsPracticeAndUnknownLevel() {
        val exams = Exams.list(questions)
        assertEquals(listOf("book|real|2019-07", "book|mock|1", "book|mock|2"), exams.map { it.id })
        assertEquals("N2 模擬考 · 第 1 回", exams[1].title)
        assertEquals("N1 真題 · 2019-07", exams[0].title)
        val n2 = exams[1]
        assertEquals(listOf("v1", "v2", "g1", "r1"), n2.sitting(0).map { it.key })
        assertEquals(listOf("l1"), n2.sitting(1).map { it.key })
    }

    @Test fun estimatedScoreScalesEachSectionAndNeedsEveryBasePoint() {
        val exam = Exams.list(questions)[1]
        val all = Exams.score(exam, mapOf("v1" to 0, "v2" to 0, "g1" to 0, "r1" to 0, "l1" to 0))
        assertEquals(180, all.total)
        assertTrue(all.passed)
        // Knowledge 2/3 = 40, reading 60, listening 0: total 100 passes the 90 mark but listening misses its 19 base.
        val noListening = Exams.score(exam, mapOf("v1" to 0, "v2" to 1, "g1" to 0, "r1" to 0))
        assertEquals(listOf(40, 60, 0), noListening.sections.map { it.points })
        assertFalse(noListening.passed)
        assertEquals(listOf(Weakness("課題理解", 1, 1), Weakness("漢字読み", 1, 2)), Exams.weaknesses(exam, mapOf("v1" to 0, "g1" to 0, "r1" to 0)))
    }

    @Test fun lowerLevelsCombineKnowledgeAndReadingAndSplitTheFirstSitting() {
        val n4 = JlptSpecs.of(4)!!
        assertEquals(listOf(120, 60), n4.scoring.map { it.max })
        assertEquals(listOf(25, 55, 35), n4.sittings.map { it.minutes })
        assertEquals(180, JlptSpecs.of(1)!!.maxTotal)
    }

    @Test fun progressRoundTripsAndToleratesGarbage() {
        val p = ExamProgress(sitting = 1, answers = mapOf("v1" to 2), marked = setOf("g1"), played = setOf("l1")).withElapsed(1, 5000)
        assertEquals(p, ExamProgress.decode(p.encode()))
        assertEquals(listOf(0L, 5000L), p.elapsedMillis)
        assertEquals(ExamProgress(), ExamProgress.decode("not json"))
    }
}
