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

    private fun pack(id: String, kind: String, rows: List<Array<Any?>>, schema: Int = 1, redistributable: Int = 1, withOrigin: Boolean = true) =
        TestPacks.build(context, id, kind, rows, schema, redistributable, withOrigin)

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

    @Test
    fun synonymNotesReadBothSchemaMinorsAndLinkToWords() = runTest {
        val store = PackStore(context)
        store.import(pack("kotonoha-public", "public", listOf(arrayOf("p1", "本|ほん", 5, 1.0, "本", "ほん", "書"), arrayOf("p2", "本|もと", 1, 2.0, "本", "もと", "根本"), arrayOf("p3", "犬|いぬ", 5, 3.0, "犬", "いぬ", "狗"))).inputStream())
        store.import(TestPacks.build(context, "personal-old", "personal", emptyList(), synonymMinor = 1).inputStream())
        store.import(TestPacks.build(context, "personal-new", "personal", emptyList(), synonymMinor = 2).inputStream())

        val notes = store.synonymNotes()
        assertEquals(3, notes.size)
        val old = notes.first { it.packId == "personal-old" }
        assertEquals(null, old.explanationJa)
        assertEquals("{本|ほん}を{読|よ}む。", old.examples.single().ruby)
        assertEquals("日本語の説明", notes.first { it.key == "n2" }.explanationJa)

        val entry = io.github.ryutasu.kotonoha.core.synonym.Synonyms.resolve(listOf(old), store.wordRefs()).single()
        assertEquals(listOf("本|ほん", "本|もと"), entry.members[0].words.map { it.mergeKey })
        assertEquals(1, entry.level)
    }

    @Test
    fun audioPackServesClipsByMediaKey() = runTest {
        val store = PackStore(context)
        store.import(pack("kotonoha-public", "public", listOf(arrayOf("p1", "本|ほん", 5, 1.0, "本", "ほん", "書"))).inputStream())
        val clips = mapOf("vocab:p1" to byteArrayOf(1, 2), "vocab_example:p1#1" to byteArrayOf(3))
        store.import(TestPacks.build(context, "kotonoha-audio-words", "public", emptyList(), media = clips).inputStream())

        assertEquals(mapOf("kotonoha-audio-words" to 2, "kotonoha-public" to 0), store.packs.value.associate { it.meta.packId to it.mediaCount })
        assertEquals(listOf("本|ほん"), store.vocabCandidates(setOf(5)).map { it.mergeKey })
        val example = VocabCard.assemble(store.vocabRows("本|ほん")).sections[0].senses[0].examples.single()
        assertEquals(1, example.ord)
        assertEquals(listOf<Byte>(1, 2), store.media("vocab:p1")?.toList())
        assertEquals(listOf<Byte>(3), store.media("vocab_example:p1#${example.ord}")?.toList())
        assertEquals(null, store.media("vocab:missing"))
    }

    @Test
    fun kanjiPageDataComesFromAllPacks() = runTest {
        val store = PackStore(context)
        val words = listOf(arrayOf<Any?>("p1", "本|ほん", 5, 1.0, "本", "ほん", "書"), arrayOf<Any?>("p2", "日本|にほん", 5, 2.0, "日本", "にほん", "日本"), arrayOf<Any?>("p3", "本質|ほんしつ", 2, 1.0, "本質", "ほんしつ", null))
        store.import(TestPacks.build(context, "kotonoha-public", "public", words, kanji = true).inputStream())
        store.import(TestPacks.build(context, "personal-books", "personal", listOf(arrayOf("b1", "本|ほん", 3, 1.0, "本", "ほん", null)), kanji = true).inputStream())

        val levels = store.kanjiLevels()
        assertEquals(5, levels["本"])
        assertEquals(listOf("本", "日", "質"), levels.keys.toList())
        assertEquals(2, levels["質"])

        val info = store.kanji("本")!!
        assertEquals(listOf("ホン"), info.onReadings)
        assertEquals(2, info.strokes.size)
        assertEquals("pack without meanings_zh (schema minor < 4)", emptyList<String>(), info.meaningsZh)
        assertEquals(null, store.kanji("謎"))

        assertEquals(listOf("本", "日本", "本質"), store.wordsWithKanji("本").map { it.headword })
        assertEquals("書", store.wordsWithKanji("本").first().meaningZh)
        assertEquals(1, store.wordsWithKanji("本", limit = 1).size)

        val m = store.kanjiMnemonics("本").single()
        assertEquals("包 personal-books", m.packTitle)
        assertEquals(listOf("木", "一"), m.components)
        assertEquals("{日本|にほん}", m.examples.single().ruby)
    }

    @Test
    fun kanjiChineseMeaningsWhenThePackHasThem() = runTest {
        val store = PackStore(context)
        store.import(TestPacks.build(context, "kotonoha-public", "public", listOf(arrayOf<Any?>("p1", "本|ほん", 5, 1.0, "本", "ほん", "書")), kanji = true, kanjiZh = true).inputStream())
        assertEquals(listOf("書", "根本"), store.kanji("本")!!.meaningsZh)
        val untranslated = store.kanji("日")!!
        assertEquals(emptyList<String>(), untranslated.meaningsZh)
        assertEquals(listOf("day", "sun"), untranslated.meaningsEn)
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
        suspend fun expectReject(f: File, contains: String) {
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
