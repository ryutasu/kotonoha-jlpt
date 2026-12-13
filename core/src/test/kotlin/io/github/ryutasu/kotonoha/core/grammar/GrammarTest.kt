package io.github.ryutasu.kotonoha.core.grammar

import io.github.ryutasu.kotonoha.core.pack.PackKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GrammarTest {
    private fun row(pack: String, kind: PackKind, pattern: String, examples: List<GrammarExample> = emptyList(), forms: List<String> = emptyList(), connection: String? = null) =
        GrammarRow(pack, "包 $pack", kind, "$pack-$pattern", "にもかかわらず", 2, 1.0, pattern, null, "のに", connection, null, null, forms, examples)

    private val ex = GrammarExample("雨にもかかわらず、試合は行われた。", "{雨|あめ}<b>にもかかわらず</b>、{試合|しあい}は{行|おこな}われた。", "儘管下雨")
    private val card = GrammarCard.assemble(
        listOf(row("personal", PackKind.Personal, "〜にもかかわらず"), row("public", PackKind.Public, "〜にもかかわらず", listOf(ex), connection = "名詞＋")),
    )

    @Test
    fun publicPackIsPrimary() {
        assertEquals("public", card.primary.packId)
        assertEquals(2, card.sections.size)
    }

    @Test
    fun clozeBlanksTheBoldPartAndKeepsFurigana() {
        val pool = listOf(
            GrammarOption("a", "〜ばかりか", emptyList(), null),
            GrammarOption("b", "〜に限って", emptyList(), "動詞＋"),
            GrammarOption("c", "〜をはじめ", emptyList(), null),
        )
        val q = ClozeMaker.make(card, pool, Random(1))!!
        assertEquals("{雨|あめ}（　　）、{試合|しあい}は{行|おこな}われた。", q.stem)
        assertEquals("にもかかわらず", q.choices[q.answer])
        assertEquals(setOf("にもかかわらず", "ばかりか", "に限って", "をはじめ"), q.choices.toSet())
    }

    @Test
    fun unsafeDistractorsAreDropped() {
        val pool = listOf(
            GrammarOption("にもかかわらず", "〜にもかかわらず", emptyList(), null), // same merge_key
            GrammarOption("x", "〜もかかわらず", emptyList(), null), // contained in the answer
            GrammarOption("y", "〜のに", listOf("にもかかわらず"), null), // shares a form
            GrammarOption("z", "〜くせに", emptyList(), "名詞＋"), // same connection
            GrammarOption("a", "〜ばかりか", emptyList(), null),
            GrammarOption("b", "〜に限って", emptyList(), null),
        )
        assertNull(ClozeMaker.make(card, pool, Random(1)))
        val q = ClozeMaker.make(card, pool + GrammarOption("c", "〜をはじめ", emptyList(), null), Random(1))!!
        assertTrue(q.choices.none { it in setOf("もかかわらず", "のに", "くせに") })
    }

    @Test
    fun choiceTextDropsTildeAndSenseLabel() {
        assertEquals("に", ClozeMaker.display("〜に（時間）"))
        assertEquals("に限って", ClozeMaker.display("～に{限|かぎ}って"))
    }

    @Test
    fun noMarkedExampleMeansNoQuestion() {
        val plain = GrammarCard.assemble(listOf(row("public", PackKind.Public, "〜とか", listOf(ex.copy(ruby = "{雨|あめ}とか")))))
        assertNull(ClozeMaker.make(plain, List(5) { GrammarOption("o$it", "〜p$it", emptyList(), null) }, Random(1)))
    }
}
