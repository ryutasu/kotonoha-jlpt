package io.github.ryutasu.kotonoha.core.pack

import org.junit.Assert.assertEquals
import org.junit.Test

class KinsokuTest {
    /** Each unit as its text, ruby cells shown by their base text, breaks as "⏎". */
    private fun units(markup: String): List<String> {
        val segs = Ruby.parse(markup)
        return Kinsoku.units(segs).map { u ->
            u.joinToString("") { p ->
                when (p) {
                    is RubyPiece.Cell -> segs[p.seg].text
                    is RubyPiece.Letter -> p.ch.toString()
                    is RubyPiece.Break -> "⏎"
                }
            }
        }
    }

    @Test
    fun closingPunctuationStaysWithThePreviousPiece() {
        assertEquals(listOf("使", "う。", "次"), units("使う。次"))
        assertEquals(listOf("期間。"), units("{期間|きかん}。"))
        assertEquals(listOf("言", "う」。"), units("言う」。"))
        assertEquals(listOf("ちょっ", "と"), units("ちょっと"))
    }

    @Test
    fun openingBracketStaysWithTheNextPiece() {
        assertEquals(listOf("は", "「本」", "を"), units("は「{本|ほん}」を"))
    }

    @Test
    fun lineBreaksAreNeverJoined() {
        assertEquals(listOf("a", "⏎", "。", "b"), units("a\n。b"))
        assertEquals(listOf("「", "⏎", "b"), units("「\nb"))
    }
}
