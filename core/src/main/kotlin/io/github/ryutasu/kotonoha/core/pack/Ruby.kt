package io.github.ryutasu.kotonoha.core.pack

/** One run of text; [ruby] is furigana over [text]; [underline] marks the target of a question (`<u>`). */
data class RubySegment(val text: String, val ruby: String?, val bold: Boolean, val underline: Boolean = false)

/** Parser for the pack text markup: `{漢字|かな}`, `<b>…</b>` and `<u>…</u>` (docs/content-pack.md §3). */
object Ruby {
    private val TOKEN = Regex("""\{([^{}|]+)\|([^{}|]+)\}|</?[bu]>""")

    fun parse(markup: String): List<RubySegment> {
        val out = mutableListOf<RubySegment>()
        var bold = false
        var under = false
        var pos = 0
        fun plain(s: String) {
            if (s.isEmpty()) return
            val last = out.lastOrNull()
            if (last != null && last.ruby == null && last.bold == bold && last.underline == under) out[out.lastIndex] = last.copy(text = last.text + s)
            else out += RubySegment(s, null, bold, under)
        }
        for (m in TOKEN.findAll(markup)) {
            plain(markup.substring(pos, m.range.first))
            when (m.value) {
                "<b>" -> bold = true
                "</b>" -> bold = false
                "<u>" -> under = true
                "</u>" -> under = false
                else -> out += RubySegment(m.groupValues[1], m.groupValues[2], bold, under)
            }
            pos = m.range.last + 1
        }
        plain(markup.substring(pos))
        return out
    }

    fun strip(markup: String): String = parse(markup).joinToString("") { it.text }
}

/** One thing to lay out: a ruby cell, a single bare character, or a line break; [seg] indexes the parsed segments. */
sealed interface RubyPiece {
    val seg: Int
    data class Cell(override val seg: Int) : RubyPiece
    data class Letter(override val seg: Int, val ch: Char) : RubyPiece
    data class Break(override val seg: Int) : RubyPiece
}

/** Japanese line-breaking rules (禁則処理) for text laid out piece by piece. */
object Kinsoku {
    /** May not start a line: closing punctuation, brackets, small kana and the long-vowel mark. */
    const val NO_START = "。、，．,.・：；？！?!」』）)】〕〉》］]｝}ーぁぃぅぇぉっゃゅょゎゕゖァィゥェォッャュョヮヵヶ…‥々ゝゞヽヾ"

    /** May not end a line: opening brackets. */
    const val NO_END = "「『（(【〔〈《［[｛{"

    /**
     * Groups [segments] into units that must stay on one line: a piece that may not start a line joins the unit before it,
     * and a piece after one that may not end a line joins that unit. Line breaks are units of their own.
     */
    fun units(segments: List<RubySegment>): List<List<RubyPiece>> {
        val out = mutableListOf<MutableList<RubyPiece>>()
        var glueNext = false
        segments.forEachIndexed { i, s ->
            val pieces = if (s.ruby != null) listOf(RubyPiece.Cell(i)) else s.text.map { if (it == '\n') RubyPiece.Break(i) else RubyPiece.Letter(i, it) }
            for (p in pieces) {
                val text = when (p) {
                    is RubyPiece.Letter -> p.ch.toString()
                    is RubyPiece.Cell -> s.text
                    is RubyPiece.Break -> { out += mutableListOf<RubyPiece>(p); glueNext = false; continue }
                }
                val prev = out.lastOrNull()
                if (prev != null && prev.last() !is RubyPiece.Break && (glueNext || text.firstOrNull()?.let { it in NO_START } == true)) prev += p
                else out += mutableListOf(p)
                glueNext = text.lastOrNull()?.let { it in NO_END } == true
            }
        }
        return out
    }
}
