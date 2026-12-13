package io.github.ryutasu.kotonoha.data

import io.github.ryutasu.kotonoha.core.exam.ExamProgress
import io.github.ryutasu.kotonoha.core.exam.Exams
import io.github.ryutasu.kotonoha.core.exam.MockExam
import io.github.ryutasu.kotonoha.core.practice.Question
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

    /** The unfinished sitting of [examId], if any. */
    suspend fun open(examId: String): Pair<Long, ExamProgress>? = dao.openSession(examId)?.let { it.id to ExamProgress.decode(it.state) }

    /** A new sitting, created only once the first section starts so that just looking at an exam leaves no trace. */
    suspend fun start(examId: String, progress: ExamProgress): Long =
        dao.insertSession(ExamSessionEntity(examId = examId, startedMillis = System.currentTimeMillis(), finishedMillis = null, state = progress.encode()))

    /** Finished sittings of [examId], newest first. */
    suspend fun finished(examId: String): List<Pair<Long, ExamProgress>> = dao.finishedSessions(examId).map { it.id to ExamProgress.decode(it.state) }

    /** The questions answered wrong (or left blank) in a finished sitting, for practice mode. */
    suspend fun wrong(sessionId: Long): Pair<MockExam, List<Question>>? {
        val session = dao.session(sessionId) ?: return null
        val exam = exam(session.examId) ?: return null
        val answers = ExamProgress.decode(session.state).answers
        return exam to exam.questions.filter { answers[it.key] != it.answer }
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
