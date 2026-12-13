package io.github.ryutasu.kotonoha.data

import io.github.ryutasu.kotonoha.core.backup.AttemptRecord
import io.github.ryutasu.kotonoha.core.backup.Backup
import io.github.ryutasu.kotonoha.core.backup.ExamRecord
import io.github.ryutasu.kotonoha.core.backup.CardRecord
import io.github.ryutasu.kotonoha.core.backup.LogRecord
import io.github.ryutasu.kotonoha.core.fsrs.FsrsCard
import io.github.ryutasu.kotonoha.core.grammar.GrammarCard
import io.github.ryutasu.kotonoha.core.fsrs.FsrsScheduler
import io.github.ryutasu.kotonoha.core.fsrs.Rating
import io.github.ryutasu.kotonoha.core.study.DueItem
import io.github.ryutasu.kotonoha.core.study.JlptCalendar
import io.github.ryutasu.kotonoha.core.study.NextCard
import io.github.ryutasu.kotonoha.core.study.ReviewQueue
import io.github.ryutasu.kotonoha.core.study.StudyDay
import io.github.ryutasu.kotonoha.core.vocab.VocabCard
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton

const val VOCAB = "vocab"
const val GRAMMAR = "grammar"

data class TodaySummary(
    val today: LocalDate,
    val streak: Int,
    val dueToday: Int,
    val newToday: Int,
    val newIntroducedToday: Int,
    val reviewsToday: Int,
    val learned: Int,
    val available: Int,
    val retention30d: Double?,
    val targetLevel: Int,
    val examDate: LocalDate,
    val daysToExam: Long,
    val hasPacks: Boolean,
    val grammarDue: Int = 0,
    val grammarNew: Int = 0,
    val grammarIntroducedToday: Int = 0,
)

@Singleton
class StudyRepository @Inject constructor(
    private val dao: ProgressDao,
    private val packs: PackStore,
    private val settingsRepo: SettingsRepository,
) {
    private val zone: ZoneId get() = ZoneId.systemDefault()
    val scheduler = FsrsScheduler()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun today(): Flow<TodaySummary> = combine(settingsRepo.settings, packs.packs) { s, p -> s to p }.flatMapLatest { (s, p) ->
        val now = System.currentTimeMillis()
        val day = StudyDay.of(now, zone)
        val dayStart = StudyDay.startMillis(day, zone)
        val dayEnd = StudyDay.startMillis(day.plusDays(1), zone)
        val monthAgo = now - 30 * FsrsScheduler.DAY
        // Recount unseen words whenever a card is added, so "new today" never promises words that are gone.
        val available = dao.countCards(VOCAB).map {
            val candidates = packs.vocabCandidates(s.levels)
            val known = dao.keys(VOCAB).toHashSet()
            candidates.size to candidates.count { c -> c.mergeKey !in known }
        }
        val base = combine(
            dao.countDueBefore(VOCAB, dayEnd),
            dao.countIntroducedSince(VOCAB, dayStart),
            dao.countReviewsSince(dayStart),
            dao.countCards(VOCAB),
            available,
        ) { due, introduced, reviews, learned, avail -> listOf(due, introduced, reviews, learned, avail.first, avail.second) }
        val grammarUnseen = dao.countCards(GRAMMAR).map {
            val known = dao.keys(GRAMMAR).toHashSet()
            packs.grammarCandidates(s.levels).count { c -> c.mergeKey !in known }
        }
        val grammar = combine(dao.countDueBefore(GRAMMAR, dayEnd), dao.countIntroducedSince(GRAMMAR, dayStart), grammarUnseen) { due, intro, unseen ->
            Triple(due, intro, minOf((s.dailyNewGrammar - intro).coerceAtLeast(0), unseen))
        }
        combine(base, dao.countPassedSince(monthAgo), dao.countReviewsSince(monthAgo), dao.reviewTimes(), grammar) { b, passed, total, times, g ->
            val exam = JlptCalendar.nextExam(LocalDate.now(zone))
            TodaySummary(
                today = day,
                streak = StudyDay.streak(times.mapTo(HashSet()) { StudyDay.of(it, zone) }, day),
                dueToday = b[0],
                newToday = minOf((s.dailyNew - b[1]).coerceAtLeast(0), b[5]),
                newIntroducedToday = b[1],
                reviewsToday = b[2],
                learned = b[3],
                available = b[4],
                retention30d = if (total >= 20) passed.toDouble() / total else null,
                targetLevel = s.targetLevel,
                examDate = exam,
                daysToExam = ChronoUnit.DAYS.between(LocalDate.now(zone), exam),
                hasPacks = p.isNotEmpty(),
                grammarDue = g.first,
                grammarNew = g.third,
                grammarIntroducedToday = g.second,
            )
        }
    }

    /** Picks the next [itemType] card for a study session, or null when done for now. */
    suspend fun next(exclude: Set<String> = emptySet(), itemType: String = VOCAB): NextCard? {
        val now = System.currentTimeMillis()
        val s = settingsRepo.current()
        val dayStart = StudyDay.startMillis(StudyDay.of(now, zone), zone)
        val due = dao.dueBefore(itemType, now + ReviewQueue.LEARN_AHEAD_MILLIS).filter { it.key !in exclude }.map { DueItem(it.key, it.dueMillis) }
        val introduced = dao.introducedSince(itemType, dayStart)
        val daily = if (itemType == GRAMMAR) s.dailyNewGrammar else s.dailyNew
        val remaining = (daily - introduced).coerceAtLeast(0)
        val newKeys = if (remaining > 0 && due.none { it.dueMillis <= now }) {
            val known = dao.keys(itemType).toHashSet()
            val candidates = if (itemType == GRAMMAR) packs.grammarCandidates(s.levels) else packs.vocabCandidates(s.levels)
            candidates.asSequence().map { it.mergeKey }.filter { it !in known && it !in exclude }.take(1).toList()
        } else {
            emptyList()
        }
        return ReviewQueue.next(due, newKeys, remaining, now)
    }

    suspend fun card(mergeKey: String): VocabCard? = packs.vocabRows(mergeKey).takeIf { it.isNotEmpty() }?.let(VocabCard::assemble)

    suspend fun grammarCard(mergeKey: String): GrammarCard? = packs.grammarRows(mergeKey).takeIf { it.isNotEmpty() }?.let(GrammarCard::assemble)

    suspend fun fsrsCard(mergeKey: String, itemType: String = VOCAB): FsrsCard =
        dao.card(itemType, mergeKey)?.toFsrs() ?: FsrsCard.new(System.currentTimeMillis())

    suspend fun answer(mergeKey: String, rating: Rating, durationMillis: Long, itemType: String = VOCAB) {
        val now = System.currentTimeMillis()
        val existing = dao.card(itemType, mergeKey)
        val updated = scheduler.review(existing?.toFsrs() ?: FsrsCard.new(now), rating, now)
        dao.recordReview(
            CardEntity.from(itemType, mergeKey, updated, existing?.introducedMillis ?: now),
            ReviewLogEntity(itemType = itemType, key = mergeKey, rating = rating.value, reviewedMillis = now, durationMillis = durationMillis),
        )
    }

    suspend fun exportBackup(): String = Backup.encode(
        Backup(
            exportedAt = System.currentTimeMillis(),
            cards = dao.allCards().map {
                CardRecord(it.itemType, it.key, it.state, it.step, it.stability, it.difficulty, it.dueMillis, it.lastReviewMillis, it.introducedMillis)
            },
            logs = dao.allLogs().map { LogRecord(it.itemType, it.key, it.rating, it.reviewedMillis, it.durationMillis) },
            settings = settingsRepo.asMap(settingsRepo.current()),
            attempts = dao.allAttempts().map { AttemptRecord(it.packId, it.questionKey, it.picked, it.correct, it.answeredMillis, it.durationMillis) },
            exams = dao.allSessions().map { ExamRecord(it.examId, it.startedMillis, it.finishedMillis, it.state) },
        ),
    )

    /** Replaces all progress with [json]; throws IllegalArgumentException for an invalid file. */
    suspend fun importBackup(json: String): Int {
        val b = Backup.decode(json)
        dao.replaceAll(
            b.cards.map {
                CardEntity(it.itemType, it.key, it.state, it.step, it.stability, it.difficulty, it.dueMillis, it.lastReviewMillis, it.introducedMillis)
            },
            b.logs.map { ReviewLogEntity(itemType = it.itemType, key = it.key, rating = it.rating, reviewedMillis = it.reviewedMillis, durationMillis = it.durationMillis) },
            b.attempts.map {
                AttemptEntity(packId = it.packId, questionKey = it.questionKey, picked = it.picked, correct = it.correct, answeredMillis = it.answeredMillis, durationMillis = it.durationMillis)
            },
            b.exams.map { ExamSessionEntity(examId = it.examId, startedMillis = it.startedMillis, finishedMillis = it.finishedMillis, state = it.state) },
        )
        val restored = settingsRepo.fromMap(b.settings)
        settingsRepo.update { restored }
        return b.cards.size
    }
}
