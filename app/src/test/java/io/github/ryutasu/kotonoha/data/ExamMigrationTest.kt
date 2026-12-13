package io.github.ryutasu.kotonoha.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Schema 2 (v0.4.0) to 3 against Room's exported schemas: tables validated, answers and cards kept. */
@RunWith(RobolectricTestRunner::class)
class ExamMigrationTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), ProgressDatabase::class.java)

    @Test
    fun version2KeepsEverythingAndGainsExamSessions() {
        helper.createDatabase("exam-migration.db", 2).use { db ->
            db.execSQL("INSERT INTO card VALUES ('vocab', '本|ほん', 2, NULL, 3.5, 5.0, 999, 100, 50)")
            db.execSQL("INSERT INTO question_attempt (packId, questionKey, picked, correct, answeredMillis, durationMillis) VALUES ('p', 'q', 1, 0, 5, NULL)")
        }
        helper.runMigrationsAndValidate("exam-migration.db", 3, true, ProgressDatabase.MIGRATION_2_3).use { db ->
            db.query("SELECT COUNT(*) FROM card").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
            db.query("SELECT COUNT(*) FROM question_attempt").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
            db.execSQL("INSERT INTO exam_session (examId, startedMillis, finishedMillis, state) VALUES ('book|mock|1', 1, NULL, '{}')")
        }
    }
}
