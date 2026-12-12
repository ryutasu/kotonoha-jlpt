package io.github.ryutasu.kotonoha.core.backup

import org.junit.Assert.assertEquals
import org.junit.Test

class BackupTest {
    private val sample = Backup(
        exportedAt = 123L,
        cards = listOf(CardRecord("vocab", "本|ほん", 2, null, 3.2, 5.1, 999L, 100L, 50L)),
        logs = listOf(LogRecord("vocab", "本|ほん", 3, 100L, 4200L)),
        settings = mapOf("daily_new" to "20"),
    )

    @Test fun roundTrips() = assertEquals(sample, Backup.decode(Backup.encode(sample)))

    @Test(expected = IllegalArgumentException::class)
    fun rejectsForeignJson() { Backup.decode("""{"format":"anki","version":1,"exportedAt":0}""") }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNewerVersion() { Backup.decode(Backup.encode(sample).replace("\"version\":1", "\"version\":99")) }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsCorruptState() { Backup.decode(Backup.encode(sample.copy(cards = listOf(sample.cards[0].copy(state = 9))))) }

    @Test fun ignoresUnknownFields() =
        assertEquals(sample, Backup.decode(Backup.encode(sample).replaceFirst("{", "{\"extra\":true,")))
}
