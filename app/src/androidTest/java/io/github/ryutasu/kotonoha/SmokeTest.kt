package io.github.ryutasu.kotonoha

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Launches the real app with a small test pack, reviews one card and saves a screenshot of each screen
 * to files/screens (CI pulls them as an artifact for comparison with the design canvas).
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class SmokeTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val screens = File(context.filesDir, "screens").apply { mkdirs() }

    private fun installTestPack() {
        val packs = File(context.filesDir, "packs").apply { mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(File(packs, "kotonoha-public.kpack"), null).use { db ->
            db.version = 1
            db.execSQL("CREATE TABLE pack_meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
            mapOf(
                "format" to "kotonoha-pack", "schema_version" to "1", "schema_minor" to "1", "pack_id" to "kotonoha-public",
                "pack_version" to "1.1.0", "kind" to "public", "title" to "言の葉 公開內容包", "created_at" to "2026-12-12T00:00:00Z",
                "generator" to "smoke-test",
            ).forEach { (k, v) -> db.execSQL("INSERT INTO pack_meta VALUES (?, ?)", arrayOf(k, v)) }
            db.execSQL(
                "CREATE TABLE source (source_id TEXT PRIMARY KEY, title TEXT, author TEXT, url TEXT, version TEXT, license TEXT, " +
                    "license_url TEXT, attribution TEXT, redistributable INTEGER)",
            )
            db.execSQL("INSERT INTO source VALUES ('s', '測試來源', '測試', NULL, NULL, 'CC-BY-NC-4.0', NULL, '冒煙測試用資料', 1)")
            db.execSQL(
                "CREATE TABLE vocab (vocab_key TEXT PRIMARY KEY, merge_key TEXT NOT NULL, source_id TEXT NOT NULL, level INTEGER, " +
                    "freq_band TEXT, sort_key REAL, headword TEXT, reading TEXT, origin TEXT, pitch TEXT, pos TEXT, meaning_zh TEXT, " +
                    "note_ja TEXT, tags TEXT, audio_media_key TEXT)",
            )
            db.execSQL("CREATE TABLE vocab_example (vocab_key TEXT, ord INTEGER, kind TEXT, ja TEXT, ruby TEXT, zh TEXT, source_id TEXT, audio_media_key TEXT)")
            db.execSQL("INSERT INTO vocab VALUES ('v1', '天気|てんき', 's', 5, NULL, 1, '天気', 'てんき', NULL, '1', '名', '天氣；好天氣', NULL, '[]', NULL)")
            db.execSQL("INSERT INTO vocab VALUES ('v2', 'カメラ|カメラ', 's', 5, NULL, 2, 'カメラ', 'カメラ', 'camera', '1', '名', '照相機', NULL, '[\"カタカナ語\"]', NULL)")
            db.execSQL("INSERT INTO vocab_example VALUES ('v1', 1, 'example', '明日の天気はどうですか', '{明日|あした}の<b>{天気|てんき}</b>はどうですか', '明天天氣如何？', 's', NULL)")
            db.execSQL("INSERT INTO vocab_example VALUES ('v1', 2, 'related', '晴れ', '{晴|は}れ', NULL, 's', NULL)")
            db.execSQL(
                "CREATE TABLE kanji (literal TEXT PRIMARY KEY, source_id TEXT, grade INTEGER, stroke_count INTEGER, freq_rank INTEGER, " +
                    "jlpt_old INTEGER, radical INTEGER, on_readings TEXT, kun_readings TEXT, nanori TEXT, meanings_en TEXT)",
            )
            db.execSQL("INSERT INTO kanji VALUES ('天', 's', 1, 4, 512, 4, 37, '[\"テン\"]', '[\"あまつ\",\"あめ\",\"あま-\"]', '[]', '[\"heavens\",\"sky\",\"imperial\"]')")
            db.execSQL(
                "CREATE TABLE grammar (grammar_key TEXT PRIMARY KEY, merge_key TEXT NOT NULL, source_id TEXT NOT NULL, level INTEGER, " +
                    "pattern TEXT NOT NULL, meaning_zh TEXT, connection TEXT, explanation_zh TEXT, note TEXT, sort_key REAL, " +
                    "meaning_ja TEXT, forms TEXT, chapter TEXT)",
            )
            db.execSQL("CREATE TABLE grammar_example (grammar_key TEXT, ord INTEGER, ja TEXT, ruby TEXT, zh TEXT, source_id TEXT, audio_media_key TEXT)")
            db.execSQL(
                "INSERT INTO grammar VALUES ('g1', 'にもかかわらず', 's', 5, '〜にもかかわらず', '儘管⋯⋯卻⋯⋯；不顧⋯⋯', " +
                    "'名詞／普通形 ＋ にもかかわらず', '語氣客觀，常見於書面與新聞；「のに」帶不滿或遺憾。', NULL, 1, NULL, '[\"にもかかわらず\"]', NULL)",
            )
            db.execSQL("INSERT INTO grammar VALUES ('g2', 'ばかりか', 's', 5, '〜ばかりか', '不僅⋯⋯而且', NULL, NULL, NULL, 2, NULL, NULL, NULL)")
            db.execSQL("INSERT INTO grammar VALUES ('g3', 'に限って', 's', 5, '〜に{限|かぎ}って', '偏偏', NULL, NULL, NULL, 3, NULL, NULL, NULL)")
            db.execSQL("INSERT INTO grammar VALUES ('g4', 'をはじめ', 's', 5, '〜をはじめ', '以⋯⋯為首', NULL, NULL, NULL, 4, NULL, NULL, NULL)")
            db.execSQL(
                "INSERT INTO grammar_example VALUES ('g1', 1, '雨にもかかわらず、試合は行われた。', " +
                    "'{雨|あめ}<b>にもかかわらず</b>、{試合|しあい}は{行|おこな}われた。', '儘管下雨，比賽仍照常舉行。', 's', NULL)",
            )
            db.execSQL("CREATE TABLE kanji_strokes (literal TEXT PRIMARY KEY, source_id TEXT, viewbox TEXT, strokes TEXT)")
            db.execSQL(
                "INSERT INTO kanji_strokes VALUES ('天', 's', '0 0 109 109', '[{\"d\":\"M25,30L84,30\"},{\"d\":\"M15,55L94,55\"}," +
                    "{\"d\":\"M54,12C54,60 40,88 15,100\"},{\"d\":\"M57,60C66,80 80,94 96,100\"}]')",
            )
        }
        // An audio pack whose clip is not playable: the speaker button must fall back to TTS without crashing.
        SQLiteDatabase.openOrCreateDatabase(File(packs, "kotonoha-audio-words.kpack"), null).use { db ->
            db.version = 1
            db.execSQL("CREATE TABLE pack_meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
            mapOf(
                "format" to "kotonoha-pack", "schema_version" to "1", "schema_minor" to "1", "pack_id" to "kotonoha-audio-words",
                "pack_version" to "1.0.0", "kind" to "public", "title" to "言の葉 音檔包：單字（VOICEVOX:四国めたん）",
                "created_at" to "2026-12-12T00:00:00Z", "generator" to "smoke-test",
            ).forEach { (k, v) -> db.execSQL("INSERT INTO pack_meta VALUES (?, ?)", arrayOf(k, v)) }
            db.execSQL(
                "CREATE TABLE source (source_id TEXT PRIMARY KEY, title TEXT, author TEXT, url TEXT, version TEXT, license TEXT, " +
                    "license_url TEXT, attribution TEXT, redistributable INTEGER)",
            )
            db.execSQL(
                "INSERT INTO source VALUES ('voicevox-shikoku-metan', 'VOICEVOX:四国めたん（語音合成）', 'VOICEVOX；四国めたん', " +
                    "'https://voicevox.hiroshiba.jp/product/shikoku_metan/', NULL, 'LicenseRef-VOICEVOX-Shikoku-Metan', NULL, 'VOICEVOX:四国めたん', 1)",
            )
            db.execSQL(
                "CREATE TABLE vocab (vocab_key TEXT PRIMARY KEY, merge_key TEXT NOT NULL, source_id TEXT NOT NULL, level INTEGER, " +
                    "freq_band TEXT, sort_key REAL, headword TEXT, reading TEXT, origin TEXT, pitch TEXT, pos TEXT, meaning_zh TEXT, " +
                    "note_ja TEXT, tags TEXT, audio_media_key TEXT)",
            )
            db.execSQL("CREATE TABLE media (media_key TEXT PRIMARY KEY, source_id TEXT NOT NULL, mime TEXT NOT NULL, data BLOB NOT NULL)")
            db.execSQL("INSERT INTO media VALUES ('vocab:v1', 'voicevox-shikoku-metan', 'audio/ogg', ?)", arrayOf(byteArrayOf(0, 1, 2, 3)))
        }
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        val bitmap = compose.onAllNodes(isRoot()).onFirst().captureToImage().asAndroidBitmap()
        File(screens, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun launchReviewOneCardAndVisitEveryTab() {
        installTestPack()
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitUntilAtLeastOneExists(hasText("開始今天的學習"), 15_000)
            shot("1-today")

            compose.onNodeWithText("開始今天的學習").performClick()
            compose.waitUntilAtLeastOneExists(hasText("顯示答案"), 10_000)
            shot("2-review-front")

            compose.onNodeWithText("顯示答案").performClick()
            compose.waitUntilAtLeastOneExists(hasText("記得"), 5_000)
            shot("3-review-answer")
            compose.onNodeWithContentDescription("播放發音").performClick()
            compose.onNodeWithContentDescription("明日の天気はどうですか", useUnmergedTree = true).performClick()

            compose.onNodeWithText("天").performClick()
            compose.waitUntilAtLeastOneExists(hasText("テン"), 5_000)
            shot("3b-kanji")
            compose.onNodeWithText("筆順動畫", substring = true).performClick()
            compose.mainClock.advanceTimeBy(1_500)
            shot("3c-kanji-strokes")
            compose.onNodeWithContentDescription("返回").performClick()
            compose.waitUntilAtLeastOneExists(hasText("記得"), 5_000)

            compose.onNodeWithText("記得").performClick()
            compose.waitUntilAtLeastOneExists(hasText("已完成 1 張"), 5_000)

            compose.onNodeWithContentDescription("結束複習").performClick()
            compose.waitUntilAtLeastOneExists(hasText("今日任務"), 5_000)
            shot("4-today-after")

            compose.onNodeWithText("漢字一覽").performScrollTo().performClick()
            compose.waitUntilAtLeastOneExists(hasText("N5 · 2 字"), 5_000)
            shot("4b-kanji-list")
            compose.onNodeWithContentDescription("返回").performClick()
            compose.waitUntilAtLeastOneExists(hasText("今日任務"), 5_000)

            compose.onAllNodesWithText("開始").onLast().performScrollTo().performClick()
            compose.waitUntilAtLeastOneExists(hasText("練習　選出最適合的選項"), 5_000)
            shot("4c-grammar-card")
            compose.onNodeWithText("1　", substring = true).performScrollTo().performClick()
            compose.waitUntilAtLeastOneExists(hasText("忘記"), 5_000)
            shot("4d-grammar-answered")
            compose.onNodeWithContentDescription("結束文法學習").performClick()
            compose.waitUntilAtLeastOneExists(hasText("今日任務"), 5_000)

            compose.onNodeWithText("文法一覽").performScrollTo().performClick()
            compose.waitUntilAtLeastOneExists(hasText("N5 · 4 條"), 5_000)
            shot("4e-grammar-list")
            compose.onNodeWithContentDescription("〜ばかりか", useUnmergedTree = true).performClick()
            compose.waitUntilAtLeastOneExists(hasText("不僅⋯⋯而且"), 5_000)
            compose.onNodeWithContentDescription("返回").performClick()
            compose.onNodeWithContentDescription("返回").performClick()
            compose.waitUntilAtLeastOneExists(hasText("今日任務"), 5_000)

            compose.onAllNodesWithText("書庫").onFirst().performClick()
            compose.waitUntilAtLeastOneExists(hasText("言の葉 公開內容包"), 5_000)
            shot("5-library")

            compose.onNodeWithText("我的").performClick()
            compose.waitUntilAtLeastOneExists(hasText("備份"), 5_000)
            shot("6-settings")

            compose.onNodeWithText("關於與授權").performScrollTo().performClick()
            compose.waitUntilAtLeastOneExists(hasText("VOICEVOX:四国めたん（語音合成）"), 5_000)
            shot("7-about")
        }
    }
}
