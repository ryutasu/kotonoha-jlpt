package io.github.ryutasu.kotonoha.data

import io.github.ryutasu.kotonoha.core.exam.ExamProgress
import io.github.ryutasu.kotonoha.core.exam.Exams
import io.github.ryutasu.kotonoha.core.exam.MockExam
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapLatest
import javax.inject.Inject
import javax.inject.Singleton

/** Mock and past exams from installed packs, and their sittings in progress.db (exam_session). */
@Singleton
class ExamRepository @Inject constructor(private val dao: ProgressDao, private val packs: PackStore) {
    @OptIn(ExperimentalCoroutinesApi::class)
    val exams: Flow<List<MockExam>> = packs.packs.mapLatest { Exams.list(packs.questions()) }

    val sessions: Flow<List<ExamSessionEntity>> = dao.sessions()

    suspend fun exam(id: String): MockExam? = Exams.list(packs.questions()).firstOrNull { it.id == id }

    /** The unfinished sitting of [examId], or a new one. */
    suspend fun openOrStart(examId: String): Pair<Long, ExamProgress> {
        dao.openSession(examId)?.let { return it.id to ExamProgress.decode(it.state) }
        val fresh = ExamProgress()
        return dao.insertSession(ExamSessionEntity(examId = examId, startedMillis = System.currentTimeMillis(), finishedMillis = null, state = fresh.encode())) to fresh
    }

    suspend fun save(sessionId: Long, progress: ExamProgress) = dao.saveSessionState(sessionId, progress.encode())

    /** Closes the sitting and adds every answered question to the question history. */
    suspend fun finish(sessionId: Long, exam: MockExam, progress: ExamProgress) {
        val now = System.currentTimeMillis()
        val attempts = exam.questions.mapNotNull { q ->
            progress.answers[q.key]?.let { AttemptEntity(packId = q.packId, questionKey = q.key, picked = it, correct = it == q.answer, answeredMillis = now, durationMillis = null) }
        }
        dao.finishSession(sessionId, progress.encode(), now, attempts)
    }
}
