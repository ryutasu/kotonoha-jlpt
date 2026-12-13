package io.github.ryutasu.kotonoha.core.synonym

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SynonymTest {
    private fun note(vararg members: String) = SynonymNote("p", "書", "k", members.joinToString("／") { it.substringBefore("|") }, members.toList(), "說明", null, emptyList())
    private val words = listOf(
        WordRef("上手|じょうず", "上手", "じょうず", "擅長", 5),
        WordRef("上手|うわて", "上手", "うわて", "高明", 1),
        WordRef("得意|とくい", "得意", "とくい", "拿手", 3),
    )

    @Test
    fun spellingOnlyMemberMatchesEveryReading() {
        val e = Synonyms.resolve(listOf(note("上手|", "得意|とくい", "巧み|")), words).single()
        assertEquals(listOf("上手|じょうず", "上手|うわて"), e.members[0].words.map { it.mergeKey })
        assertEquals(1, e.members[1].words.size)
        assertTrue(e.members[2].words.isEmpty())
        assertEquals(1, e.level)
        assertTrue(e.contains("上手|うわて"))
        assertFalse(e.contains("下手|へた"))
    }

    @Test
    fun noMatchedMemberHasNoLevel() {
        assertNull(Synonyms.resolve(listOf(note("巧み|")), words).single().level)
    }

    @Test
    fun searchCoversSpellingAndReadingInEitherKana() {
        val e = Synonyms.resolve(listOf(note("上手|", "得意|とくい")), words).single()
        assertTrue(e.matches("トクイ"))
        assertTrue(e.matches("うわて"))
        assertTrue(e.matches("上手"))
        assertFalse(e.matches("へた"))
    }
}
