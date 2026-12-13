package io.github.ryutasu.kotonoha.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.ryutasu.kotonoha.core.practice.LastAttempt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PracticeRepositoryTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, ProgressDatabase::class.java).allowMainThreadQueries().build()
    private val packs = PackStore(context)
    private val repo = PracticeRepository(db.dao(), packs)
    private val study = StudyRepository(db.dao(), packs, SettingsRepository(context))

    @After fun close() = db.close()

    @Test
    fun groupsPassagesAndLatestAnswerWins() = runTest {
        packs.import(TestPacks.build(context, "personal-books", "personal", emptyList(), questions = true).inputStream())
        val groups = repo.groups()
        assertEquals(listOf("personal-books|vocab|漢字読み", "personal-books|reading|", "personal-books|listening|課題理解"), groups.map { it.id })
        assertEquals(listOf("q-v1"), groups[0].questions.map { it.key }) // the mock exam question waits for M4
        val reading = groups[1].questions
        assertEquals("{今日|きょう}は<u>雨</u>だった。\n明日は晴れる。", repo.passage(reading[0])!!.ruby)
        assertEquals("01-02", repo.passage(groups[2].questions[0])!!.title)

        repo.answer(reading[0], picked = 2, durationMillis = 1000)
        repo.answer(reading[0], picked = 0, durationMillis = 800)
        repo.answer(reading[1], picked = 0, durationMillis = 800)
        val last = repo.lastAttempts.first()
        assertEquals(LastAttempt(true), last["personal-books" to "q-r1"])
        assertEquals(listOf("q-r2"), groups[1].wrong(last).map { it.key })
    }

    @Test
    fun backupCarriesAnswers() = runTest {
        packs.import(TestPacks.build(context, "personal-books", "personal", emptyList(), questions = true).inputStream())
        val q = repo.groups()[0].questions[0]
        repo.answer(q, picked = 1, durationMillis = 500)
        val before = db.dao().allAttempts().map { it.copy(id = 0) }
        val backup = study.exportBackup()
        repo.answer(q, picked = 0, durationMillis = 500)
        study.importBackup(backup)
        assertEquals(before, db.dao().allAttempts().map { it.copy(id = 0) })
    }
}
