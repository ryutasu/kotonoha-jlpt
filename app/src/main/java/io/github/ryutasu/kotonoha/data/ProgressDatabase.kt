package io.github.ryutasu.kotonoha.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import io.github.ryutasu.kotonoha.core.fsrs.FsrsCard
import io.github.ryutasu.kotonoha.core.fsrs.State
import kotlinx.coroutines.flow.Flow

/** FSRS state of one study item, keyed by (item_type, merge_key) per docs/content-pack.md §7. */
@Entity(tableName = "card", primaryKeys = ["itemType", "key"], indices = [Index("dueMillis")])
data class CardEntity(
    val itemType: String,
    val key: String,
    val state: Int,
    val step: Int?,
    val stability: Double?,
    val difficulty: Double?,
    val dueMillis: Long,
    val lastReviewMillis: Long?,
    val introducedMillis: Long,
) {
    fun toFsrs() = FsrsCard(State.fromValue(state), step, stability, difficulty, dueMillis, lastReviewMillis)

    companion object {
        fun from(itemType: String, key: String, c: FsrsCard, introducedMillis: Long) = CardEntity(
            itemType, key, c.state.value, c.step, c.stability, c.difficulty, c.dueMillis, c.lastReviewMillis, introducedMillis,
        )
    }
}

@Entity(tableName = "review_log", indices = [Index("reviewedMillis")])
data class ReviewLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val itemType: String,
    val key: String,
    val rating: Int,
    val reviewedMillis: Long,
    val durationMillis: Long?,
)

/** One answer to a pack question; progress for questions is keyed by (packId, questionKey), docs/content-pack.md §7. */
@Entity(tableName = "question_attempt", indices = [Index("packId", "questionKey")])
data class AttemptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packId: String,
    val questionKey: String,
    val picked: Int,
    val correct: Boolean,
    val answeredMillis: Long,
    val durationMillis: Long?,
)

/** One sitting-through of a mock or past exam; [state] is core ExamProgress as JSON, [finishedMillis] null while in progress. */
@Entity(tableName = "exam_session", indices = [Index("examId")])
data class ExamSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val examId: String,
    val startedMillis: Long,
    val finishedMillis: Long?,
    val state: String,
)

data class DueRow(val key: String, val dueMillis: Long)

@Dao
interface ProgressDao {
    @Query("SELECT `key`, dueMillis FROM card WHERE itemType = :type AND dueMillis <= :until")
    suspend fun dueBefore(type: String, until: Long): List<DueRow>

    @Query("SELECT COUNT(*) FROM card WHERE itemType = :type AND dueMillis < :until")
    fun countDueBefore(type: String, until: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM card WHERE itemType = :type")
    fun countCards(type: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM card WHERE itemType = :type AND introducedMillis >= :since")
    fun countIntroducedSince(type: String, since: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM card WHERE itemType = :type AND introducedMillis >= :since")
    suspend fun introducedSince(type: String, since: Long): Int

    @Query("SELECT `key` FROM card WHERE itemType = :type")
    suspend fun keys(type: String): List<String>

    @Query("SELECT * FROM card WHERE itemType = :type AND `key` = :key")
    suspend fun card(type: String, key: String): CardEntity?

    @Upsert
    suspend fun upsert(card: CardEntity)

    @Insert
    suspend fun insertLog(log: ReviewLogEntity)

    @Query("SELECT COUNT(*) FROM review_log WHERE reviewedMillis >= :since")
    fun countReviewsSince(since: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM review_log WHERE reviewedMillis >= :since AND rating > 1")
    fun countPassedSince(since: Long): Flow<Int>

    // shortcut: loads every review timestamp for the streak; switch to a per-day summary table if logs reach ~10^6 rows.
    @Query("SELECT reviewedMillis FROM review_log")
    fun reviewTimes(): Flow<List<Long>>

    @Query("SELECT * FROM card")
    suspend fun allCards(): List<CardEntity>

    @Query("SELECT * FROM review_log ORDER BY reviewedMillis")
    suspend fun allLogs(): List<ReviewLogEntity>

    @Insert
    suspend fun insertAttempt(attempt: AttemptEntity)

    @Query("SELECT * FROM question_attempt ORDER BY answeredMillis, id")
    fun attempts(): Flow<List<AttemptEntity>>

    @Query("SELECT * FROM question_attempt ORDER BY answeredMillis, id")
    suspend fun allAttempts(): List<AttemptEntity>

    @Query("DELETE FROM question_attempt")
    suspend fun clearAttempts()

    @Insert
    suspend fun insertAttempts(attempts: List<AttemptEntity>)

    @Insert
    suspend fun insertSession(session: ExamSessionEntity): Long

    @Query("UPDATE exam_session SET state = :state WHERE id = :id")
    suspend fun saveSessionState(id: Long, state: String)

    @Query("SELECT * FROM exam_session WHERE examId = :examId AND finishedMillis IS NULL ORDER BY id DESC LIMIT 1")
    suspend fun openSession(examId: String): ExamSessionEntity?

    @Query("SELECT * FROM exam_session WHERE id = :id")
    suspend fun session(id: Long): ExamSessionEntity?

    @Query("SELECT * FROM exam_session WHERE examId = :examId AND finishedMillis IS NOT NULL ORDER BY id DESC")
    suspend fun finishedSessions(examId: String): List<ExamSessionEntity>

    @Query("SELECT * FROM exam_session ORDER BY startedMillis, id")
    fun sessions(): Flow<List<ExamSessionEntity>>

    @Query("SELECT * FROM exam_session ORDER BY startedMillis, id")
    suspend fun allSessions(): List<ExamSessionEntity>

    @Query("DELETE FROM exam_session")
    suspend fun clearSessions()

    @Insert
    suspend fun insertSessions(sessions: List<ExamSessionEntity>)

    @Query("UPDATE exam_session SET state = :state, finishedMillis = :finishedMillis WHERE id = :id")
    suspend fun finishSessionRow(id: Long, state: String, finishedMillis: Long)

    /** Hand-in: the session is closed and every answer joins the question history in one transaction. */
    @Transaction
    suspend fun finishSession(id: Long, state: String, finishedMillis: Long, attempts: List<AttemptEntity>) {
        finishSessionRow(id, state, finishedMillis)
        insertAttempts(attempts)
    }

    @Query("DELETE FROM card")
    suspend fun clearCards()

    @Query("DELETE FROM review_log")
    suspend fun clearLogs()

    @Insert
    suspend fun insertCards(cards: List<CardEntity>)

    @Insert
    suspend fun insertLogs(logs: List<ReviewLogEntity>)

    @Transaction
    suspend fun replaceAll(cards: List<CardEntity>, logs: List<ReviewLogEntity>, attempts: List<AttemptEntity>, sessions: List<ExamSessionEntity>) {
        clearCards()
        clearLogs()
        clearAttempts()
        clearSessions()
        insertCards(cards)
        insertLogs(logs)
        insertAttempts(attempts)
        insertSessions(sessions)
    }

    @Transaction
    suspend fun recordReview(card: CardEntity, log: ReviewLogEntity) {
        upsert(card)
        insertLog(log)
    }
}

@Database(entities = [CardEntity::class, ReviewLogEntity::class, AttemptEntity::class, ExamSessionEntity::class], version = 3, exportSchema = true)
abstract class ProgressDatabase : RoomDatabase() {
    abstract fun dao(): ProgressDao

    companion object {
        /** v0.4.0: question answers. SQL as Room generates it for [AttemptEntity], so schema validation passes. */
        internal val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `question_attempt` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`packId` TEXT NOT NULL, `questionKey` TEXT NOT NULL, `picked` INTEGER NOT NULL, `correct` INTEGER NOT NULL, " +
                        "`answeredMillis` INTEGER NOT NULL, `durationMillis` INTEGER)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_question_attempt_packId_questionKey` ON `question_attempt` (`packId`, `questionKey`)")
            }
        }

        /** v0.5.0: mock exam sittings. */
        internal val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `exam_session` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `examId` TEXT NOT NULL, " +
                        "`startedMillis` INTEGER NOT NULL, `finishedMillis` INTEGER, `state` TEXT NOT NULL)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_exam_session_examId` ON `exam_session` (`examId`)")
            }
        }

        val MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3)
    }
}
