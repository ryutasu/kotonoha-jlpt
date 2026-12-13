package io.github.ryutasu.kotonoha.core.backup

import org.junit.Assert.assertEquals
import org.junit.Test

class BackupTest {
    private val sample = Backup(
        exportedAt = 123L,
        cards = listOf(CardRecord("vocab", "本|ほん", 2, null, 3.2, 5.1, 999L, 100L, 50L)),
        logs = listOf(LogRecord("vocab", "本|ほん", 3, 100L, 4200L)),
        settings = mapOf("daily_new" to "20"),
        attempts = listOf(AttemptRecord("book", "q1", 2, false, 200L, 9000L)),
        exams = listOf(ExamRecord("book|mock|1", 100L, null, "{}")),
    )

    @Test fun roundTrips() = assertEquals(sample, Backup.decode(Backup.encode(sample)))

    @Test(expected = IllegalArgumentException::class)
    fun rejectsForeignJson() { Backup.decode("""{"format":"anki","version":1,"exportedAt":0}""") }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNewerVersion() { Backup.decode(Backup.encode(sample).replace("\"version\":3", "\"version\":99")) }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsCorruptState() { Backup.decode(Backup.encode(sample.copy(cards = listOf(sample.cards[0].copy(state = 9))))) }

    @Test fun readsVersion1BackupWithoutAttempts() {
        val v1 = """{"format":"kotonoha-backup","version":1,"exportedAt":5,"cards":[],"logs":[],"settings":{"daily_new":"10"}}"""
        assertEquals(Backup(exportedAt = 5, version = 1, settings = mapOf("daily_new" to "10")), Backup.decode(v1))
    }

    @Test fun ignoresUnknownFields() =
        assertEquals(sample, Backup.decode(Backup.encode(sample).replaceFirst("{", "{\"extra\":true,")))
}
