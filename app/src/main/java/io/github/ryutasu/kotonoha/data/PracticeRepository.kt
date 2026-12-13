package io.github.ryutasu.kotonoha.data

import io.github.ryutasu.kotonoha.core.practice.LastAttempt
import io.github.ryutasu.kotonoha.core.practice.Passage
import io.github.ryutasu.kotonoha.core.practice.Practice
import io.github.ryutasu.kotonoha.core.practice.PracticeGroup
import io.github.ryutasu.kotonoha.core.practice.Question
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import javax.inject.Inject
import javax.inject.Singleton

/** Question practice from installed packs: groups, passages and the answer history (question_attempt). */
@Singleton
class PracticeRepository @Inject constructor(private val dao: ProgressDao, private val packs: PackStore) {
    /** Latest answer per (pack_id, question_key); attempts come oldest first, so the newest wins. */
    val lastAttempts: Flow<Map<Pair<String, String>, LastAttempt>> =
        dao.attempts().map { list -> list.associate { (it.packId to it.questionKey) to LastAttempt(it.correct) } }

    /** Practice groups, refreshed when packs are installed or removed. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val groups: Flow<List<PracticeGroup>> = packs.packs.mapLatest { groups() }

    suspend fun groups(): List<PracticeGroup> = Practice.groups(packs.questions())

    suspend fun passage(q: Question): Passage? = q.passageKey?.let { packs.passage(q.packId, it) }

    suspend fun hasMedia(key: String): Boolean = packs.media(key) != null

    suspend fun answer(q: Question, picked: Int, durationMillis: Long) = dao.insertAttempt(
        AttemptEntity(
            packId = q.packId, questionKey = q.key, picked = picked, correct = picked == q.answer,
            answeredMillis = System.currentTimeMillis(), durationMillis = durationMillis,
        ),
    )
}
