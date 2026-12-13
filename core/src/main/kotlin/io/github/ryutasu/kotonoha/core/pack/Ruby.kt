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
