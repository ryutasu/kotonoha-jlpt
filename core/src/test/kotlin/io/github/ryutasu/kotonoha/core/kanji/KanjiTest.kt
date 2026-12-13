package io.github.ryutasu.kotonoha.core.kanji

import org.junit.Test
import org.junit.Assert.assertEquals

class KanjiTest {
    @Test
    fun kanjiInTextSkipsKanaAndRepeats() {
        assertEquals(listOf("人", "𠮟"), Kanji.inText("人々の𠮟る人"))
    }

    @Test
    fun levelIsTheEasiestWordContainingTheKanji() {
        val levels = Kanji.levels(sequenceOf("天気" to 5, "気配" to 2, "配る" to 3, "謎" to null))
        assertEquals(mapOf("天" to 5, "気" to 5, "配" to 3), levels)
    }

    @Test
    fun strokesKeepOrder() {
        assertEquals(listOf("M1,2", "M3,4"), Kanji.strokes("""[{"d":"M1,2","type":"㇐"},{"d":"M3,4","type":"㇑"}]"""))
    }
}
