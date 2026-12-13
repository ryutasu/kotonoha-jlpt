package io.github.ryutasu.kotonoha.core.pack

import kotlinx.serialization.json.Json
import org.junit.Test
import org.junit.Assert.assertEquals

class AudioManifestTest {
    private val text = """
        {"version": "1.0.0", "base_pack_version": "1.1.0", "files": [
          {"file": "kotonoha-audio-examples-n1.kpack", "title": "例句 N1", "media": 5828, "size": 34304000, "sha256": "a1"},
          {"file": "kotonoha-audio-examples-n5.kpack", "title": "例句 N5", "media": 1202, "size": 6901760, "sha256": "17"},
          {"file": "kotonoha-audio-words.kpack", "title": "單字", "media": 10654, "size": 38133760, "sha256": "56"}
        ]}
    """

    @Test
    fun parsesAndPicksWordsPlusStudiedLevels() {
        val m = Json { ignoreUnknownKeys = true }.decodeFromString<AudioManifest>(text)
        assertEquals("kotonoha-audio-words", m.files[2].packId)
        assertEquals(listOf(1, 5, null), m.files.map { it.level })
        assertEquals(listOf("kotonoha-audio-examples-n5", "kotonoha-audio-words"), m.defaults(setOf(5, 4)).map { it.packId })
    }
}
