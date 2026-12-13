package io.github.ryutasu.kotonoha.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.ryutasu.kotonoha.core.fsrs.Rating
import io.github.ryutasu.kotonoha.core.fsrs.State
import io.github.ryutasu.kotonoha.core.study.NextCard
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Answer → progress written → next card, plus backup round trip: the paths that must never lose data. */
@RunWith(RobolectricTestRunner::class)
class StudyRepositoryTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, ProgressDatabase::class.java).allowMainThreadQueries().build()
    private val dao = db.dao()
    private val packs = PackStore(context)
    private val settings = SettingsRepository(context)
    private val repo = StudyRepository(dao, packs, settings)

    @After fun close() = db.close()

    private suspend fun setUp(dailyNew: Int) {
        packs.import(
            TestPacks.build(
                context, "kotonoha-public", "public",
                listOf(
                    arrayOf("p1", "一|いち", 5, 1.0, "一", "いち", "一"),
                    arrayOf("p2", "二|に", 5, 2.0, "二", "に", "二"),
                    arrayOf("p3", "懸念|けねん", 2, 1.0, "懸念", "けねん", "擔憂"),
                ),
            ).inputStream(),
        )
        settings.update { it.copy(dailyNew = dailyNew, levels = setOf(5)) }
    }

    @Test
    fun answeringWritesProgressAndMovesThroughTheQueue() = runTest {
        setUp(dailyNew = 2)
        assertEquals(NextCard("一|いち", isNew = true), repo.next())

        repo.answer("一|いち", Rating.Good, 1500)
        val first = dao.card(VOCAB, "一|いち")!!
        assertEquals(State.Learning.value, first.state)
        assertEquals(1, first.step)
        assertEquals(1, dao.allLogs().size)

        // New cards come before learning cards that are only due in 10 minutes.
        assertEquals(NextCard("二|に", isNew = true), repo.next())
        repo.answer("二|に", Rating.Again, 900)

        // Daily limit reached: learn ahead on the cards in their learning steps, earliest due first.
        assertEquals(NextCard("二|に", isNew = false), repo.next())
        repo.answer("二|に", Rating.Easy, 500)
        assertEquals(NextCard("一|いち", isNew = false), repo.next())
        repo.answer("一|いち", Rating.Good, 500)

        val graduated = dao.card(VOCAB, "一|いち")!!
        assertEquals(State.Review.value, graduated.state)
        assertTrue(graduated.dueMillis - System.currentTimeMillis() >= 86_400_000L - 60_000)
        assertEquals(first.introducedMillis, graduated.introducedMillis)
        assertEquals(4, dao.allLogs().size)
        assertNull("N2 word is outside the chosen levels", repo.next())
    }

    @Test
    fun backupRestoresExactProgressAndReplacesCurrent() = runTest {
        setUp(dailyNew = 5)
        repo.answer("一|いち", Rating.Good, 1000)
        repo.answer("二|に", Rating.Hard, 2000)
        val cards = dao.allCards().sortedBy { it.key }
        val logs = dao.allLogs().map { it.copy(id = 0) }
        val backup = repo.exportBackup()

        repo.answer("懸念|けねん", Rating.Again, 10)
        assertEquals(2, repo.importBackup(backup))

        assertEquals(cards, dao.allCards().sortedBy { it.key })
        assertEquals(logs, dao.allLogs().map { it.copy(id = 0) })
        assertEquals(5, settings.current().dailyNew)
    }

    @Test(expected = IllegalArgumentException::class)
    fun corruptBackupLeavesProgressUntouched() = runTest {
        setUp(dailyNew = 5)
        repo.answer("一|いち", Rating.Good, 1000)
        try {
            repo.importBackup("{\"format\":\"kotonoha-backup\",\"version\":1,\"exportedAt\":0,\"cards\":[{\"oops\":1}]}")
        } finally {
            assertEquals(1, dao.allCards().size)
        }
    }

    @Test
    fun grammarStudiesSeparatelyFromWordsAndMergesPacks() = runTest {
        packs.import(TestPacks.build(context, "kotonoha-public", "public", listOf(arrayOf("p1", "一|いち", 5, 1.0, "一", "いち", "一")), grammar = true).inputStream())
        packs.import(TestPacks.build(context, "personal-books", "personal", emptyList(), grammar = true).inputStream())
        settings.update { it.copy(levels = setOf(2), dailyNewGrammar = 1) }

        val next = repo.next(itemType = GRAMMAR)!!
        assertEquals(NextCard("にもかかわらず", isNew = true), next)
        val card = repo.grammarCard(next.key)!!
        assertEquals(listOf("kotonoha-public", "personal-books"), card.sections.map { it.packId })
        assertEquals("儘管", card.primary.meaningZh)
        assertEquals(null, card.sections[1].meaningZh)
        assertEquals(4, packs.grammarOptions(2).distinctBy { it.mergeKey }.size)
        assertEquals("〜にもかかわらず", packs.grammarPatterns()["にもかかわらず"])

        repo.answer(next.key, Rating.Easy, 1000, GRAMMAR)
        assertNull("daily new grammar is 1", repo.next(itemType = GRAMMAR))
        assertTrue(dao.keys(VOCAB).isEmpty())

        settings.update { it.copy(dailyNewGrammar = 0) }
        assertNull(repo.next(itemType = GRAMMAR))
    }
}
