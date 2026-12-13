package io.github.ryutasu.kotonoha.core.grammar

import io.github.ryutasu.kotonoha.core.pack.PackKind
import io.github.ryutasu.kotonoha.core.pack.Ruby
import kotlin.random.Random

data class GrammarExample(val ja: String, val ruby: String, val zh: String?)

/** One `grammar` row of one pack, with its examples (docs/content-pack.md §4.8). */
data class GrammarRow(
    val packId: String,
    val packTitle: String,
    val packKind: PackKind,
    val grammarKey: String,
    val mergeKey: String,
    val level: Int?,
    val sortKey: Double?,
    val pattern: String,
    val meaningZh: String?,
    val meaningJa: String?,
    val connection: String?,
    val explanationZh: String?,
    val note: String?,
    val forms: List<String>,
    val examples: List<GrammarExample>,
)

/** All rows sharing a merge_key: public pack first, other packs shown as「也收錄於」sections. */
data class GrammarCard(val mergeKey: String, val level: Int?, val sections: List<GrammarRow>) {
    val primary: GrammarRow get() = sections.first()

    companion object {
        fun assemble(rows: List<GrammarRow>): GrammarCard {
            require(rows.isNotEmpty()) { "no rows" }
            val sorted = rows.sortedWith(
                compareBy<GrammarRow>({ it.packKind != PackKind.Public }, { it.packId }).thenBy(nullsLast()) { it.sortKey },
            )
            return GrammarCard(sorted.first().mergeKey, rows.mapNotNull { it.level }.maxOrNull(), sorted)
        }
    }
}

/** What a distractor needs: other patterns of the same level. */
data class GrammarOption(val mergeKey: String, val pattern: String, val forms: List<String>, val connection: String?)

/** Fill-in-the-blank question built from an example sentence; [stem] is ruby markup with the blank as （　　）. */
data class Cloze(val stem: String, val choices: List<String>, val answer: Int, val example: GrammarExample)

object ClozeMaker {
    const val BLANK = "（　　）"

    private val sense = Regex("[（(][^）)]*[）)]")

    /** Pattern as a choice: no 〜 at either end, no furigana markup, no sense label like（時間）that would give it away. */
    fun display(pattern: String): String = Ruby.strip(pattern).replace(sense, "").trim().trim('〜', '～', '~').trim()

    /**
     * A question for [card] from one of its examples whose grammar part is marked <b>…</b>, or null when there is
     * no such example or not three safe distractors. Distractors share no form with the answer, do not contain it
     * (or vice versa), and differ in connection when both have one, so that only one choice fits.
     */
    fun make(card: GrammarCard, pool: List<GrammarOption>, random: Random): Cloze? {
        val example = card.sections.flatMap { it.examples }.filter { e -> Ruby.parse(e.ruby).any { it.bold } }.randomOrNull(random) ?: return null
        val segments = Ruby.parse(example.ruby)
        val answer = segments.filter { it.bold }.joinToString("") { it.text }
        val stem = buildString {
            var blanked = false
            for (s in segments) {
                when {
                    s.bold && !blanked -> { append(BLANK); blanked = true }
                    s.bold -> Unit
                    s.ruby != null -> append("{${s.text}|${s.ruby}}")
                    else -> append(s.text)
                }
            }
        }
        val own = card.sections.flatMap { it.forms + display(it.pattern) }.toSet() + answer
        val connections = card.sections.mapNotNull { it.connection?.takeIf(String::isNotBlank) }.toSet()
        val distractors = pool.asSequence()
            .filter { it.mergeKey != card.mergeKey }
            .map { it to display(it.pattern) }
            .filter { (o, text) ->
                text.isNotEmpty() && own.none { x -> x.contains(text) || text.contains(x) } &&
                    o.forms.none { it in own } && (o.connection.isNullOrBlank() || o.connection !in connections)
            }
            .map { it.second }
            .distinct()
            .toList()
            .shuffled(random)
            .take(3)
        if (distractors.size < 3) return null
        val choices = (distractors + answer).shuffled(random)
        return Cloze(stem, choices, choices.indexOf(answer), example)
    }
}
