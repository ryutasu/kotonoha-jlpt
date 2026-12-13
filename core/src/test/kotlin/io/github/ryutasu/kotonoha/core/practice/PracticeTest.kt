package io.github.ryutasu.kotonoha.core.practice

import org.junit.Assert.assertEquals
import org.junit.Test

class PracticeTest {
    private fun q(key: String, section: String, subtype: String? = null, examRef: String? = "p.10", answer: Int = 0) =
        Question("book", "書", key, 2, section, subtype, examRef, null, "問", listOf("あ", "い", "う"), answer, null, null, null)

    @Test fun groupsBySectionAndTypeInJlptOrderAndSkipsExams() {
        val groups = Practice.groups(
            listOf(
                q("r1", "reading"), q("v1", "vocab", "漢字読み"), q("m1", "vocab", "漢字読み", examRef = "模擬試験第1回 問1"),
                q("v2", "vocab", "文脈規定"), q("v3", "vocab", "漢字読み"), q("x", "reading", answer = 5), q("e", "grammar", examRef = "2019-07"),
            ),
        )
        assertEquals(listOf("book|vocab|漢字読み", "book|vocab|文脈規定", "book|reading|"), groups.map { it.id })
        assertEquals(listOf("v1", "v3"), groups[0].questions.map { it.key })
        assertEquals("讀解", groups[2].title)
    }

    @Test fun resumeAndWrongFollowLatestAttempts() {
        val g = Practice.groups(listOf(q("a", "grammar"), q("b", "grammar"), q("c", "grammar"))).single()
        val last = mapOf(("book" to "a") to LastAttempt(true), ("book" to "b") to LastAttempt(false))
        assertEquals(2, g.resumeAt(last))
        assertEquals(listOf("b"), g.wrong(last).map { it.key })
        assertEquals(1, g.correct(last))
        assertEquals(0, g.resumeAt(last + (("book" to "c") to LastAttempt(true))))
    }

    @Test fun scriptTurnsDropLabelsJoinWrapsAndSplitOnSpeakerChange() {
        val script = "男と女が話しています。男はこのあと\n何をしますか。\n男：{明日|あした}の会議は\n十時からです。\n女：わかりました。\n男：資料もお願いします。\n男はこのあと何をしますか。"
        assertEquals(
            listOf("男と女が話しています。男はこのあと何をしますか。", "明日の会議は十時からです。", "わかりました。", "資料もお願いします。", "男はこのあと何をしますか。"),
            Practice.turns(script),
        )
    }
}
