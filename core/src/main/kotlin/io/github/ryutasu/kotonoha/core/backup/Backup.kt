package io.github.ryutasu.kotonoha.core.backup

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Learning progress backup. Contains only progress keyed by merge_key, never pack content. */
@Serializable
data class Backup(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val exportedAt: Long,
    val cards: List<CardRecord> = emptyList(),
    val logs: List<LogRecord> = emptyList(),
    val settings: Map<String, String> = emptyMap(),
    /** Question answers (version 2); version 1 backups have none. */
    val attempts: List<AttemptRecord> = emptyList(),
    /** Mock exam sittings (version 3). */
    val exams: List<ExamRecord> = emptyList(),
) {
    companion object {
        const val FORMAT = "kotonoha-backup"
        const val VERSION = 3
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        fun encode(backup: Backup): String = json.encodeToString(serializer(), backup)

        fun decode(text: String): Backup {
            val b = try {
                json.decodeFromString(serializer(), text)
            } catch (e: SerializationException) {
                throw IllegalArgumentException("不是有效的言の葉備份檔", e)
            }
            require(b.format == FORMAT) { "不是言の葉備份檔" }
            require(b.version <= VERSION) { "備份檔來自較新版的言の葉，請先更新 APP" }
            require(b.cards.all { it.state in 1..3 } && b.logs.all { it.rating in 1..4 }) { "備份檔內容損毀" }
            return b
        }
    }
}

@Serializable
data class CardRecord(
    val itemType: String,
    val key: String,
    val state: Int,
    val step: Int?,
    val stability: Double?,
    val difficulty: Double?,
    val dueMillis: Long,
    val lastReviewMillis: Long?,
    val introducedMillis: Long,
)

@Serializable
data class LogRecord(
    val itemType: String,
    val key: String,
    val rating: Int,
    val reviewedMillis: Long,
    val durationMillis: Long?,
)

@Serializable
data class AttemptRecord(
    val packId: String,
    val questionKey: String,
    val picked: Int,
    val correct: Boolean,
    val answeredMillis: Long,
    val durationMillis: Long?,
)

@Serializable
data class ExamRecord(val examId: String, val startedMillis: Long, val finishedMillis: Long?, val state: String)
