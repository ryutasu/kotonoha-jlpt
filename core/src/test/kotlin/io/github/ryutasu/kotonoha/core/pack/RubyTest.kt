package io.github.ryutasu.kotonoha.core.pack

import org.junit.Assert.assertEquals
import org.junit.Test

class RubyTest {
    @Test fun parsesFuriganaAndBold() {
        val segs = Ruby.parse("{妹|いもうと}は<b>{高校|こうこう}</b>に通う")
        assertEquals(
            listOf(
                RubySegment("妹", "いもうと", false),
                RubySegment("は", null, false),
                RubySegment("高校", "こうこう", true),
                RubySegment("に通う", null, false),
            ),
            segs,
        )
    }

    @Test fun plainTextAndBrokenMarkupStayLiteral() {
        assertEquals(listOf(RubySegment("ただの文", null, false)), Ruby.parse("ただの文"))
        assertEquals("{壊|れ", Ruby.parse("{壊|れ").joinToString("") { it.text })
    }

    @Test fun underlineMarksQuestionTarget() =
        assertEquals(
            listOf(RubySegment("この", null, false), RubySegment("案", "あん", false, true), RubySegment("は", null, false, true), RubySegment("却下", null, false)),
            Ruby.parse("この<u>{案|あん}は</u>却下"),
        )

    @Test fun stripGivesPlainText() =
        assertEquals("妹は高校に通う", Ruby.strip("{妹|いもうと}は<b>{高校|こうこう}</b>に通う"))
}
