package io.github.ryutasu.kotonoha.data

import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import io.github.ryutasu.kotonoha.core.vocab.VocabCard
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class PackStoreTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    /** Builds a minimal pack following docs/content-pack.md v1. */
    private fun pack(
        id: String,
        kind: String,
        rows: List<Array<Any?>>,
        schema: Int = 1,
        redistributable: Int = 1,
        withOrigin: Boolean = true,
    ): File {
        val f = File(context.cacheDir, "$id-${System.nanoTime()}.kpack")
        SQLiteDatabase.openOrCreateDatabase(f, null).use { db ->
            db.version = schema
            db.execSQL("CREATE TABLE pack_meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
            mapOf(
                "format" to "kotonoha-pack", "schema_version" to "$schema", "schema_minor" to "1", "pack_id" to id,
                "pack_version" to "20261212-abc", "kind" to kind, "title" to "包 $id", "created_at" to "2026-12-12T00:00:00Z",
                "generator" to "test",
            ).forEach { (k, v) -> db.execSQL("INSERT INTO pack_meta VALUES (?, ?)", arrayOf(k, v)) }
            db.execSQL(
                "CREATE TABLE source (source_id TEXT PRIMARY KEY, title TEXT, author TEXT, url TEXT, version TEXT, " +
                    "license TEXT, license_url TEXT, attribution TEXT, redistributable INTEGER)",
            )
            db.execSQL("INSERT INTO source VALUES ('s', '來源', '作者', NULL, NULL, 'CC-BY-NC-4.0', NULL, '署名', ?)", arrayOf(redistributable))
            val origin = if (withOrigin) ", origin TEXT" else ""
            db.execSQL(
                "CREATE TABLE vocab (vocab_key TEXT PRIMARY KEY, merge_key TEXT NOT NULL, source_id TEXT NOT NULL, level INTEGER, " +
                    "freq_band TEXT, sort_key REAL, headword TEXT, reading TEXT, pitch TEXT, pos TEXT, meaning_zh TEXT, note_ja TEXT, " +
                    "tags TEXT, audio_media_key TEXT$origin)",
            )
            db.execSQL("CREATE TABLE vocab_example (vocab_key TEXT, ord INTEGER, kind TEXT, ja TEXT, ruby TEXT, zh TEXT, source_id TEXT, audio_media_key TEXT)")
            for (r in rows) {
                db.execSQL(
                    "INSERT INTO vocab (vocab_key, merge_key, source_id, level, sort_key, headword, reading, pitch, pos, meaning_zh, tags) " +
                        "VALUES (?, ?, 's', ?, ?, ?, ?, '0', '名', ?, '[\"t\"]')",
                    r,
                )
            }
            db.execSQL("INSERT INTO vocab_example VALUES ('p1', 1, 'example', '本を読む', '<b>{本|ほん}</b>を{読|よ}む', '讀書', 's', NULL)")
        }
        return f
    }

    @Test
    fun importsPublicAndPersonalAndMergesByMergeKey() = runTest {
        val store = PackStore(context)
        store.import(pack("kotonoha-public", "public", listOf(arrayOf("p1", "本|ほん", 5, 1.0, "本", "ほん", "書本；書籍"), arrayOf("p2", "犬|いぬ", 5, 2.0, "犬", "いぬ", "狗"), arrayOf("p3", "懸念|けねん", 2, 1.0, "懸念", "けねん", "擔憂"))).inputStream())
        store.import(pack("personal-books", "personal", listOf(arrayOf("b1", "本|ほん", 2, 1.0, "本", "ほん", "書"))).inputStream())

        assertEquals(2, store.packs.value.size)
        assertEquals(listOf("本|ほん", "犬|いぬ"), store.vocabCandidates(setOf(5)).map { it.mergeKey })
        val card = VocabCard.assemble(store.vocabRows("本|ほん"))
        assertEquals(5, card.level)
        assertEquals(listOf("包 personal-books"), card.alsoIn)
        assertEquals("<b>{本|ほん}</b>を{読|よ}む", card.sections[0].senses[0].examples.single().ruby)
        assertEquals(listOf("t"), card.tags)
        assertEquals(listOf("來源"), store.sources().map { it.title })

        store.delete("personal-books")
        assertEquals(listOf("kotonoha-public"), store.packs.value.map { it.meta.packId })
    }

    @Test
    fun reimportReplacesSamePackAndOldSchemaWithoutOriginStillReads() = runTest {
        val store = PackStore(context)
        store.import(pack("kotonoha-public", "public", listOf(arrayOf("p1", "本|ほん", 5, 1.0, "本", "ほん", "書")), withOrigin = false).inputStream())
        store.import(pack("kotonoha-public", "public", listOf(arrayOf("p1", "本|ほん", 5, 1.0, "本", "ほん", "書本")), withOrigin = false).inputStream())
        assertEquals(1, store.packs.value.size)
        assertEquals("書本", store.vocabRows("本|ほん").single().meaningZh)
    }

    /** Runs against the real public pack when CI downloads it (KOTONOHA_TEST_PACK). */
    @Test
    fun importsRealPublicPack() = runTest {
        val path = System.getenv("KOTONOHA_TEST_PACK")
        org.junit.Assume.assumeTrue("KOTONOHA_TEST_PACK not set", path != null && File(path).exists())
        val store = PackStore(context)
        store.import(File(path!!).inputStream())
        val pack = store.packs.value.single()
        assertEquals("kotonoha-public", pack.meta.packId)
        assertTrue(pack.vocabCount > 10_000)
        val n5 = store.vocabCandidates(setOf(5))
        assertTrue(n5.size > 500)
        val home = VocabCard.assemble(store.vocabRows("ホーム|ホーム"))
        assertTrue("homographs become senses of one card", home.sections.single().senses.size >= 2)
        val first = VocabCard.assemble(store.vocabRows(n5.first().mergeKey))
        assertTrue(first.sections.single().senses.any { s -> s.examples.isNotEmpty() })
    }

    @Test
    fun rejectsBadPacks() = runTest {
        val store = PackStore(context)
        fun expectReject(f: File, contains: String) = runTest {
            try {
                store.import(f.inputStream())
                fail("should reject")
            } catch (e: PackImportException) {
                assertTrue(e.message!!, e.message!!.contains(contains))
            }
        }
        expectReject(pack("x", "public", emptyList(), schema = 2), "較新版")
        expectReject(pack("x", "public", emptyList(), redistributable = 0), "個人使用")
        expectReject(File(context.cacheDir, "junk").apply { writeText("not sqlite") }, "內容包")
        assertTrue(store.packs.value.isEmpty())
    }
}
