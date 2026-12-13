package io.github.ryutasu.kotonoha.core.pack

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Content pack metadata (docs/content-pack.md §4.1). */
enum class PackKind { Public, Personal }

data class PackMeta(
    val packId: String,
    val packVersion: String,
    val kind: PackKind,
    val title: String,
    val schemaVersion: Int,
    val schemaMinor: Int,
) {
    companion object {
        const val SUPPORTED_SCHEMA = 1
        private val PACK_ID = Regex("[a-z0-9-]+")

        /** [meta] is the pack_meta table; [userVersion] is PRAGMA user_version. */
        fun check(meta: Map<String, String>, userVersion: Int): PackCheck {
            if (meta["format"] != "kotonoha-pack") return PackCheck.Invalid("不是言の葉內容包")
            val major = meta["schema_version"]?.toIntOrNull() ?: return PackCheck.Invalid("缺少 schema_version")
            if (major != userVersion) return PackCheck.Invalid("schema_version 與檔案版本不符")
            if (major > SUPPORTED_SCHEMA) return PackCheck.NeedsNewerApp
            if (major < SUPPORTED_SCHEMA) return PackCheck.TooOld
            val id = meta["pack_id"]?.takeIf { PACK_ID.matches(it) } ?: return PackCheck.Invalid("pack_id 無效")
            val kind = when (meta["kind"]) {
                "public" -> PackKind.Public
                "personal" -> PackKind.Personal
                else -> return PackCheck.Invalid("kind 無效")
            }
            val title = meta["title"] ?: return PackCheck.Invalid("缺少 title")
            val version = meta["pack_version"]?.takeIf { SemVer.parse(it)?.major == major }
                ?: return PackCheck.Invalid("pack_version 必須是 $major.x.y 格式")
            return PackCheck.Ok(PackMeta(id, version, kind, title, major, meta["schema_minor"]?.toIntOrNull() ?: 0))
        }
    }
}

sealed interface PackCheck {
    data class Ok(val meta: PackMeta) : PackCheck
    data object NeedsNewerApp : PackCheck
    data object TooOld : PackCheck
    data class Invalid(val reason: String) : PackCheck
}

/** Release asset next to the pack (docs/content-pack.md §6). */
@Serializable
data class PackManifest(
    val format: String,
    @SerialName("schema_version") val schemaVersion: Int,
    @SerialName("schema_minor") val schemaMinor: Int = 0,
    @SerialName("pack_id") val packId: String,
    @SerialName("pack_version") val packVersion: String,
    val file: String,
    val size: Long,
    val sha256: String,
)

/** audio-manifest.json on the audio release: one entry per audio pack, all sharing [version]. */
@Serializable
data class AudioManifest(val version: String, val files: List<AudioFile>) {
    /** The vocabulary pack plus the example packs of the levels being studied (5 = N5). */
    fun defaults(levels: Set<Int>): List<AudioFile> =
        files.filter { it.level == null || it.level in levels }
}

@Serializable
data class AudioFile(val file: String, val title: String, val media: Int = 0, val size: Long, val sha256: String) {
    /** The pack_id inside the file, which is its file name without the extension. */
    val packId: String get() = file.removeSuffix(".kpack")

    /** JLPT level of an example pack (…-examples-n3 → 3); null for the vocabulary pack. */
    val level: Int? get() = Regex("""-n(\d)$""").find(packId)?.groupValues?.get(1)?.toInt()
}
