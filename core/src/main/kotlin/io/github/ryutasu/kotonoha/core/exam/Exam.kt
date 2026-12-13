package io.github.ryutasu.kotonoha.core.exam

import io.github.ryutasu.kotonoha.core.practice.Practice
import io.github.ryutasu.kotonoha.core.practice.Question
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

/** One sitting of the test: what is answered in it and how long it lasts. */
data class Sitting(val name: String, val minutes: Int, val sections: Set<String>)

/** A scoring section (得点区分): its maximum, its sectional pass mark (基準点) and which question sections count toward it. */
data class ScoreSection(val name: String, val max: Int, val base: Int, val sections: Set<String>)

data class JlptSpec(val level: Int, val sittings: List<Sitting>, val scoring: List<ScoreSection>, val passMark: Int) {
    val maxTotal: Int get() = scoring.sumOf { it.max }
}

/**
 * Official JLPT test times and scoring, all in one place so the UI never hard-codes them.
 * Sources (Japan Foundation / JEES):
 * - 試験科目と試験時間: https://www.jlpt.jp/guideline/testsections.html
 * - 得点区分・合否判定（合格点・基準点）: https://www.jlpt.jp/guideline/results.html
 * Listening times are the published maximums; the real test may run a little shorter.
 */
object JlptSpecs {
    private const val KNOWLEDGE = "言語知識（文字・語彙・文法）"
    private val LISTEN = setOf("listening")
    private val VOCAB = setOf("vocab")
    private val GRAMMAR_READING = setOf("grammar", "reading")
    private val ALL_BUT_LISTEN = setOf("vocab", "grammar", "reading")

    private fun upper(level: Int, knowledgeReading: Int, listening: Int, pass: Int) = JlptSpec(
        level,
        listOf(Sitting("言語知識（文字・語彙・文法）・讀解", knowledgeReading, ALL_BUT_LISTEN), Sitting("聽解", listening, LISTEN)),
        listOf(
            ScoreSection(KNOWLEDGE, 60, 19, setOf("vocab", "grammar")),
            ScoreSection("讀解", 60, 19, setOf("reading")),
            ScoreSection("聽解", 60, 19, LISTEN),
        ),
        pass,
    )

    private fun n3(level: Int, vocab: Int, grammarReading: Int, listening: Int, pass: Int) = JlptSpec(
        level,
        listOf(
            Sitting("言語知識（文字・語彙）", vocab, VOCAB),
            Sitting("言語知識（文法）・讀解", grammarReading, GRAMMAR_READING),
            Sitting("聽解", listening, LISTEN),
        ),
        listOf(
            ScoreSection(KNOWLEDGE, 60, 19, setOf("vocab", "grammar")),
            ScoreSection("讀解", 60, 19, setOf("reading")),
            ScoreSection("聽解", 60, 19, LISTEN),
        ),
        pass,
    )

    private fun lower(level: Int, vocab: Int, grammarReading: Int, listening: Int, pass: Int) = JlptSpec(
        level,
        listOf(
            Sitting("言語知識（文字・語彙）", vocab, VOCAB),
            Sitting("言語知識（文法）・讀解", grammarReading, GRAMMAR_READING),
            Sitting("聽解", listening, LISTEN),
        ),
        listOf(ScoreSection("言語知識（文字・語彙・文法）・讀解", 120, 38, ALL_BUT_LISTEN), ScoreSection("聽解", 60, 19, LISTEN)),
        pass,
    )

    private val SPECS = mapOf(
        1 to upper(1, 110, 55, 100),
        2 to upper(2, 105, 50, 90),
        3 to n3(3, 30, 70, 40, 95),
        4 to lower(4, 25, 55, 35, 90),
        5 to lower(5, 20, 40, 30, 80),
    )

    fun of(level: Int): JlptSpec? = SPECS[level]
}

/** A whole mock or past exam from one pack, in sitting order. */
data class MockExam(val id: String, val packId: String, val packTitle: String, val title: String, val spec: JlptSpec, val questions: List<Question>) {
    fun sitting(i: Int): List<Question> = questions.filter { it.section in spec.sittings[i].sections }
}

/** In-progress or finished answers of one exam sitting-through, stored as JSON in progress.db. */
@Serializable
data class ExamProgress(
    val sitting: Int = 0,
    val index: Int = 0,
    /** question_key -> picked choice. */
    val answers: Map<String, Int> = emptyMap(),
    val marked: Set<String> = emptySet(),
    /** Time spent per sitting, pauses excluded. */
    val elapsedMillis: List<Long> = emptyList(),
    /** Listening items already played (each plays once, as in the real test). */
    val played: Set<String> = emptySet(),
    val inSitting: Boolean = false,
) {
    fun elapsed(sitting: Int) = elapsedMillis.getOrElse(sitting) { 0L }

    fun withElapsed(sitting: Int, millis: Long) =
        copy(elapsedMillis = List(maxOf(elapsedMillis.size, sitting + 1)) { if (it == sitting) millis else elapsed(it) })

    fun encode(): String = JSON.encodeToString(serializer(), this)

    companion object {
        private val JSON = Json { ignoreUnknownKeys = true }
        fun decode(text: String): ExamProgress = runCatching { JSON.decodeFromString(serializer(), text) }.getOrDefault(ExamProgress())
    }
}

data class SectionScore(val section: ScoreSection, val correct: Int, val total: Int) {
    /** Estimated points: the share answered correctly, scaled to the section maximum (not the official equated score). */
    val points: Int get() = if (total == 0) 0 else (section.max * correct.toDouble() / total).roundToInt()
    val passed: Boolean get() = points >= section.base
}

data class ExamScore(val sections: List<SectionScore>, val passMark: Int, val maxTotal: Int) {
    val total: Int get() = sections.sumOf { it.points }
    val passed: Boolean get() = total >= passMark && sections.all { it.passed }
}

data class Weakness(val name: String, val wrong: Int, val total: Int)

object Exams {
    private val MOCK = Regex("""^模擬試験第(\d+)回""")
    private val REAL = Regex("""^(\d{4}-\d{2})""")

    /** Mock and past exams found in [questions] (book order), one per pack and sitting; needs a known level. */
    fun list(questions: List<Question>): List<MockExam> =
        questions.filter { Practice.isExam(it) && it.answer in it.choices.indices }
            .groupBy { q ->
                val ref = q.examRef.orEmpty()
                MOCK.find(ref)?.let { "${q.packId}|mock|${it.groupValues[1]}" } ?: REAL.find(ref)?.let { "${q.packId}|real|${it.groupValues[1]}" }
            }
            .mapNotNull { (id, qs) ->
                id ?: return@mapNotNull null
                val level = qs.firstNotNullOfOrNull { it.level } ?: return@mapNotNull null
                val spec = JlptSpecs.of(level) ?: return@mapNotNull null
                val (_, kind, n) = id.split("|")
                val title = if (kind == "mock") "N$level 模擬考 · 第 $n 回" else "N$level 真題 · $n"
                MockExam(id, qs.first().packId, qs.first().packTitle, title, spec, qs.filter { q -> spec.sittings.any { q.section in it.sections } })
            }
            .sortedWith(compareBy({ it.spec.level }, { it.id }))

    fun score(exam: MockExam, answers: Map<String, Int>): ExamScore = ExamScore(
        exam.spec.scoring.map { s ->
            val qs = exam.questions.filter { it.section in s.sections }
            SectionScore(s, qs.count { answers[it.key] == it.answer }, qs.size)
        },
        exam.spec.passMark,
        exam.spec.maxTotal,
    )

    /** Question types with the highest error rate, worst first; unanswered counts as wrong. */
    fun weaknesses(exam: MockExam, answers: Map<String, Int>, limit: Int = 3): List<Weakness> =
        exam.questions.groupBy { it.subtype ?: Practice.SECTION_NAMES[it.section] ?: it.section }
            .map { (name, qs) -> Weakness(name, qs.count { answers[it.key] != it.answer }, qs.size) }
            .filter { it.wrong > 0 }
            .sortedWith(compareByDescending<Weakness> { it.wrong.toDouble() / it.total }.thenByDescending { it.wrong })
            .take(limit)
}
