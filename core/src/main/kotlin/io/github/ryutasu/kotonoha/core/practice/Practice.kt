package io.github.ryutasu.kotonoha.core.practice

import io.github.ryutasu.kotonoha.core.pack.Ruby

/** One `question` row (docs/content-pack.md §4.8); progress is keyed by (packId, key). */
data class Question(
    val packId: String,
    val packTitle: String,
    val key: String,
    val level: Int?,
    val section: String,
    val subtype: String?,
    val examRef: String?,
    val passageKey: String?,
    val stem: String,
    val choices: List<String>,
    val answer: Int,
    val explanationZh: String?,
    val explanationJa: String?,
    val audioMediaKey: String?,
)

/** A reading text or a listening script. */
data class Passage(val key: String, val title: String?, val ruby: String, val zh: String?, val audioMediaKey: String?)

/** The latest answer to a question. */
data class LastAttempt(val correct: Boolean)

/** Questions of one pack, section and question type, in book order: one row of the practice list. */
data class PracticeGroup(val packId: String, val packTitle: String, val section: String, val subtype: String?, val questions: List<Question>) {
    val id: String get() = "$packId|$section|${subtype.orEmpty()}"
    val title: String get() = subtype ?: Practice.SECTION_NAMES[section] ?: section

    fun answered(last: Map<Pair<String, String>, LastAttempt>) = questions.count { (it.packId to it.key) in last }
    fun correct(last: Map<Pair<String, String>, LastAttempt>) = questions.count { last[it.packId to it.key]?.correct == true }
    fun wrong(last: Map<Pair<String, String>, LastAttempt>) = questions.filter { last[it.packId to it.key]?.correct == false }

    /** Where "continue" starts: the first unanswered question, or the beginning once all are done. */
    fun resumeAt(last: Map<Pair<String, String>, LastAttempt>) = questions.indexOfFirst { (it.packId to it.key) !in last }.coerceAtLeast(0)
}

object Practice {
    /** JLPT order of the sections. */
    val SECTIONS = listOf("vocab", "grammar", "reading", "listening")

    private val REAL_EXAM = Regex("""^\d{4}-\d{2}""")

    /** Whole mock or past exams are taken as one sitting (M4), not as practice. */
    fun isExam(q: Question): Boolean = q.examRef?.let { it.startsWith("模擬試験") || REAL_EXAM.containsMatchIn(it) } == true

    /** Practice questions grouped by pack, section and type; [questions] are in book order. */
    fun groups(questions: List<Question>): List<PracticeGroup> =
        questions.filter { !isExam(it) && it.section in SECTIONS && it.answer in it.choices.indices }
            .groupBy { Triple(it.packId, it.section, it.subtype) }
            .map { (k, qs) -> PracticeGroup(k.first, qs.first().packTitle, k.second, k.third, qs) }
            .sortedBy { SECTIONS.indexOf(it.section) } // stable: keeps book order inside a section

    private val SENTENCE_END = setOf('。', '！', '？', '」', '!', '?')
    private val SPEAKER = Regex("""^(\S{1,3})[：:]\s*""")

    /**
     * A listening script as spoken turns for TTS: furigana and speaker labels (「男：」) removed,
     * wrapped lines joined to the turn they continue, so the reader pauses only where the speaker changes.
     * An unlabelled line after a finished sentence is the narrator again (the question repeated at the end).
     */
    fun turns(scriptRuby: String): List<String> {
        val out = mutableListOf<String>()
        var speaker: String? = null
        for (raw in Ruby.strip(scriptRuby).lines()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val m = SPEAKER.find(line)
            val narrator = m == null && speaker != null && out.lastOrNull()?.last() in SENTENCE_END
            if (m != null || out.isEmpty() || narrator) {
                val who = m?.groupValues?.get(1)
                val text = if (m != null) line.substring(m.range.last + 1) else line
                if (out.isNotEmpty() && who == speaker) out[out.lastIndex] += text else out += text
                speaker = who
            } else {
                out[out.lastIndex] += line
            }
        }
        return out.filter { it.isNotBlank() }
    }

    val SECTION_NAMES = mapOf("vocab" to "文字語彙", "grammar" to "文法", "reading" to "讀解", "listening" to "聽解")
}
