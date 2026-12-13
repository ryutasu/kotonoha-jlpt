package io.github.ryutasu.kotonoha.data

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A progress.db written by v0.1.0–v0.3.0 (schema 1) migrates through every version, keeps every record, and Room validates the result. */
@RunWith(RobolectricTestRunner::class)
class ProgressMigrationTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun version1KeepsCardsAndLogsAndGainsAttempts() = runTest {
        val file = context.getDatabasePath("migrate-test.db").apply { parentFile?.mkdirs(); delete() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            // Schema 1 exactly as Room created it.
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `card` (`itemType` TEXT NOT NULL, `key` TEXT NOT NULL, `state` INTEGER NOT NULL, `step` INTEGER, " +
                    "`stability` REAL, `difficulty` REAL, `dueMillis` INTEGER NOT NULL, `lastReviewMillis` INTEGER, `introducedMillis` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`itemType`, `key`))",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_card_dueMillis` ON `card` (`dueMillis`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `review_log` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `itemType` TEXT NOT NULL, " +
                    "`key` TEXT NOT NULL, `rating` INTEGER NOT NULL, `reviewedMillis` INTEGER NOT NULL, `durationMillis` INTEGER)",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_review_log_reviewedMillis` ON `review_log` (`reviewedMillis`)")
            db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
            db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'schema-1')")
            db.execSQL("INSERT INTO card VALUES ('vocab', '本|ほん', 2, NULL, 3.5, 5.0, 999, 100, 50)")
            db.execSQL("INSERT INTO review_log (itemType, `key`, rating, reviewedMillis, durationMillis) VALUES ('vocab', '本|ほん', 3, 100, 1200)")
            db.version = 1
        }

        val room = Room.databaseBuilder(context, ProgressDatabase::class.java, file.path)
            .addMigrations(*ProgressDatabase.MIGRATIONS).allowMainThreadQueries().build()
        try {
            val dao = room.dao()
            assertEquals(listOf(CardEntity("vocab", "本|ほん", 2, null, 3.5, 5.0, 999, 100, 50)), dao.allCards())
            assertEquals(1, dao.allLogs().size)
            dao.insertAttempt(AttemptEntity(packId = "p", questionKey = "q", picked = 1, correct = false, answeredMillis = 5, durationMillis = null))
            assertEquals(1, dao.allAttempts().size)
            dao.insertSession(ExamSessionEntity(examId = "book|mock|1", startedMillis = 1, finishedMillis = null, state = "{}"))
            assertEquals("book|mock|1", dao.openSession("book|mock|1")?.examId)
        } finally {
            room.close()
        }
    }
}
