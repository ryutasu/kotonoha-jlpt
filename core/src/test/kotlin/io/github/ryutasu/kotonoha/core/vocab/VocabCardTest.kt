package io.github.ryutasu.kotonoha.core.vocab

import io.github.ryutasu.kotonoha.core.pack.PackKind
import org.junit.Assert.assertEquals
import org.junit.Test

class VocabCardTest {
    private fun row(pack: String, kind: PackKind, key: String, level: Int?, sort: Double?, meaning: String) = VocabRow(
        packId = pack, packTitle = "T-$pack", packKind = kind, vocabKey = key, mergeKey = "本|ほん",
        level = level, sortKey = sort, headword = "本", reading = "ほん", pitch = "1", pos = "名",
        meaningZh = meaning, tags = emptyList(), examples = emptyList(),
    )

    @Test fun mergesRowsPublicFirstAndTakesEasiestLevel() {
        val card = VocabCard.assemble(
            listOf(
                row("personal-books", PackKind.Personal, "b1", 2, 1.0, "書"),
                row("kotonoha-public", PackKind.Public, "p2", 2, 9.0, "本…（接頭語）"),
                row("kotonoha-public", PackKind.Public, "p1", 5, 1.0, "書本；書籍"),
            ),
        )
        assertEquals("本|ほん", card.mergeKey)
        assertEquals(5, card.level)
        assertEquals(listOf("kotonoha-public", "personal-books"), card.sections.map { it.packId })
        assertEquals(listOf("p1", "p2"), card.sections[0].senses.map { it.vocabKey })
        assertEquals(listOf("書本", "書籍"), card.sections[0].senses[0].meanings)
        assertEquals(listOf("T-personal-books"), card.alsoIn)
    }

    @Test fun sourceWithChineseMeaningLeadsWhenPublicHasNone() {
        val card = VocabCard.assemble(
            listOf(
                row("kotonoha-public", PackKind.Public, "p1", 5, 1.0, ""),
                row("personal-books", PackKind.Personal, "b1", 5, 1.0, "書"),
            ),
        )
        assertEquals("personal-books", card.sections[0].packId)
        assertEquals(emptyList<String>(), card.sections[1].senses[0].meanings)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsEmpty() { VocabCard.assemble(emptyList()) }
}
