package io.github.ryutasu.kotonoha

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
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
            // Two OpenJLPT entries exactly as the public pipeline writes them (no <b> in examples, sense suffix on に),
            // so new patterns are read and reviews go straight to remember/forget without a question.
            db.execSQL(
                "INSERT INTO source VALUES ('openjlpt-grammar', 'OpenJLPT 文法（繁體中文翻譯）', 'OpenJLPT contributors', " +
                    "'https://github.com/evanclan/OpenJLPT', NULL, 'CC-BY-SA-4.0', NULL, '文法條目、解說與例句來自 OpenJLPT', 1)",
            )
            db.execSQL(
                "INSERT INTO grammar VALUES ('ni-time', 'に#ni-time', 'openjlpt-grammar', 5, '〜に（時間）', '在（某個時間點）', '名詞＋に', " +
                    "'用於鐘點、日期、星期和月份。今日、明日、毎日、来週 等相對時間詞不加 に。', NULL, 0, NULL, NULL, NULL)",
            )
            db.execSQL(
                "INSERT INTO grammar VALUES ('de-wa-arimasen-ja-nai', 'ではありません', 'openjlpt-grammar', 5, '〜ではありません / 〜じゃない', " +
                    "'不是', '名詞＋ではありません／名詞＋じゃない', NULL, NULL, 1, NULL, '[\"じゃない\"]', NULL)",
            )
            listOf(
                arrayOf<Any>("ni-time", 1, "毎朝7時に起きます。", "{毎朝|まいあさ}7{時|じ}に{起|お}きます。", "我每天早上七點起床。"),
                arrayOf<Any>("ni-time", 2, "日曜日に友達と会います。", "{日曜日|にちようび}に{友達|ともだち}と{会|あ}います。", "我星期天要和朋友見面。"),
                arrayOf<Any>("de-wa-arimasen-ja-nai", 1, "私は先生ではありません。学生です。", "{私|わたし}は{先生|せんせい}ではありません。{学生|がくせい}です。", "我不是老師，是學生。"),
                arrayOf<Any>("de-wa-arimasen-ja-nai", 2, "今日は休みじゃない。", "{今日|きょう}は{休|やす}みじゃない。", "今天不是休假日。"),
            ).forEach { db.execSQL("INSERT INTO grammar_example VALUES (?, ?, ?, ?, ?, 'openjlpt-grammar', NULL)", it) }
            db.execSQL("INSERT INTO grammar VALUES ('g2', 'ばかりか', 's', 5, '〜ばかりか', '不僅⋯⋯而且', NULL, NULL, NULL, 2, NULL, NULL, NULL)")
            // Furigana wider than its kanji (行/おこな) must not open a gap inside the word.
            db.execSQL(
                "INSERT INTO grammar_example VALUES ('g2', 1, '試合が行われたばかりか、観客も多かった。', " +
                    "'{試合|しあい}が{行|おこな}われた<b>ばかりか</b>、{観客|かんきゃく}も{多|おお}かった。', '比賽不僅照常舉行，觀眾也很多。', 's', NULL)",
            )
            db.execSQL("INSERT INTO grammar VALUES ('g3', 'に限って', 's', 5, '〜に{限|かぎ}って', '偏偏', NULL, NULL, NULL, 3, NULL, NULL, NULL)")
            db.execSQL("CREATE TABLE kanji_strokes (literal TEXT PRIMARY KEY, source_id TEXT, viewbox TEXT, strokes TEXT)")
            db.execSQL(
                "INSERT INTO kanji_strokes VALUES ('天', 's', '0 0 109 109', '[{\"d\":\"M25,30L84,30\"},{\"d\":\"M15,55L94,55\"}," +
                    "{\"d\":\"M54,12C54,60 40,88 15,100\"},{\"d\":\"M57,60C66,80 80,94 96,100\"}]')",
            )
        }
        // A personal pack with made-up practice questions (no book content): reading, listening and vocabulary.
        SQLiteDatabase.openOrCreateDatabase(File(packs, "personal-practice.kpack"), null).use { db ->
            db.version = 1
            db.execSQL("CREATE TABLE pack_meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
            mapOf(
                "format" to "kotonoha-pack", "schema_version" to "1", "schema_minor" to "1", "pack_id" to "personal-practice",
                "pack_version" to "1.0.0", "kind" to "personal", "title" to "我的練習題", "created_at" to "2026-12-13T00:00:00Z", "generator" to "smoke-test",
            ).forEach { (k, v) -> db.execSQL("INSERT INTO pack_meta VALUES (?, ?)", arrayOf(k, v)) }
            db.execSQL(
                "CREATE TABLE source (source_id TEXT PRIMARY KEY, title TEXT, author TEXT, url TEXT, version TEXT, license TEXT, " +
                    "license_url TEXT, attribution TEXT, redistributable INTEGER)",
            )
            db.execSQL("INSERT INTO source VALUES ('b', '練習題（測試）', '測試', NULL, NULL, 'personal', NULL, '冒煙測試用題目', 0)")
            db.execSQL(
                "CREATE TABLE vocab (vocab_key TEXT PRIMARY KEY, merge_key TEXT NOT NULL, source_id TEXT NOT NULL, level INTEGER, " +
                    "freq_band TEXT, sort_key REAL, headword TEXT, reading TEXT, origin TEXT, pitch TEXT, pos TEXT, meaning_zh TEXT, " +
                    "note_ja TEXT, tags TEXT, audio_media_key TEXT)",
            )
            db.execSQL("CREATE TABLE passage (passage_key TEXT PRIMARY KEY, source_id TEXT, level INTEGER, title TEXT, ruby TEXT, zh TEXT, audio_media_key TEXT)")
            db.execSQL(
                "CREATE TABLE question (question_key TEXT PRIMARY KEY, source_id TEXT, level INTEGER, section TEXT, subtype TEXT, exam_ref TEXT, " +
                    "passage_key TEXT, ord INTEGER, stem TEXT, choices TEXT, answer INTEGER, explanation_zh TEXT, audio_media_key TEXT, explanation_ja TEXT)",
            )
            db.execSQL(
                "INSERT INTO passage VALUES ('r1', 'b', 5, NULL, '{駅|えき}の{前|まえ}に<u>{新|あたら}しい{店|みせ}</u>ができた。" +
                    "{毎朝|まいあさ}パンを{買|か}いに{行|い}く。\n{日曜日|にちようび}は{休|やす}みだ。', '車站前開了一家新店。', NULL)",
            )
            db.execSQL("INSERT INTO passage VALUES ('l1', 'b', 5, '01-02', '男の人と女の人が話しています。\n男：じゃ、{先|さき}に{行|い}くね。\n女：うん、あとで。', NULL, NULL)")
            listOf(
                arrayOf<Any>("v1", "vocab", "漢字読み", "p.3", "", "<u>{店|みせ}</u>に{行|い}く", "[\"みせ\",\"てん\",\"たな\"]", 0, "「店」單獨使用時讀作みせ。"),
                arrayOf<Any>("r1", "reading", "", "p.10", "r1", "<u>新しい店</u>とは何の店か。", "[\"パン屋\",\"本屋\",\"花屋\"]", 0, "毎朝パンを買いに行く，所以是麵包店。"),
                arrayOf<Any>("r2", "reading", "", "p.10", "r1", "店が休みなのはいつか。", "[\"月曜日\",\"土曜日\",\"日曜日\"]", 2, ""),
                arrayOf<Any>("l1", "listening", "課題理解", "音声 01-02", "l1", "男の人はこのあとどうしますか。", "[\"先に行く\",\"待つ\",\"帰る\"]", 0, ""),
                // A made-up mock test: one question per sitting of N5.
                arrayOf<Any>("m1", "vocab", "漢字読み", "模擬試験第1回 問1", "", "<u>{駅|えき}</u>で{待|ま}つ", "[\"えき\",\"みせ\",\"いえ\"]", 0, ""),
                arrayOf<Any>("m2", "grammar", "文法形式の判断", "模擬試験第1回 問2", "", "{毎朝|まいあさ}パン（　）{食|た}べます。", "[\"を\",\"に\",\"へ\"]", 0, ""),
                arrayOf<Any>("m3", "listening", "課題理解", "模擬試験第1回 聴解 問題1 1番", "l1", "男の人はこのあとどうしますか。", "[\"先に行く\",\"待つ\",\"帰る\"]", 0, ""),
            ).forEach {
                db.execSQL(
                    "INSERT INTO question VALUES (?, 'b', 5, ?, NULLIF(?, ''), ?, NULLIF(?, ''), 1, ?, ?, ?, NULLIF(?, ''), NULL, NULL)", it,
                )
            }
        }
        // A made-up synonym note (no book content) in the same personal pack: links from the 天気 card.
        SQLiteDatabase.openDatabase(File(packs, "personal-practice.kpack").path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            db.execSQL(
                "CREATE TABLE synonym_note (note_key TEXT PRIMARY KEY, source_id TEXT, level INTEGER, title TEXT, members TEXT, " +
                    "explanation_zh TEXT, examples TEXT, explanation_ja TEXT)",
            )
            db.execSQL(
                "INSERT INTO synonym_note VALUES ('s1', 'b', NULL, '天気／天候', '[\"天気|てんき\",\"天候|\"]', NULL, " +
                    "'[{\"ja\":\"今日は天気がいい。\",\"ruby\":\"{今日|きょう}は<b>{天気|てんき}</b>がいい。\",\"zh\":\"今天天氣很好。\"}]', " +
                    "'{天気|てんき}は<b>毎日</b>の{話|はなし}で{使|つか}う。{天候|てんこう}はもう{少|すこ}し{長|なが}い{期間|きかん}。')",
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
            compose.onNodeWithText("近義詞辨析：天気／天候 ›").performScrollTo().performClick()
            compose.waitUntilAtLeastOneExists(hasText("天気（てんき）"), 5_000)
            shot("3d-synonym")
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
            compose.waitUntilAtLeastOneExists(hasText("在（某個時間點）"), 5_000)
            shot("4c-grammar-new")
            compose.onNodeWithText("忘記").performClick()
            compose.waitUntilAtLeastOneExists(hasText("已完成 1 條"), 5_000)
            compose.waitUntilAtLeastOneExists(hasText("不是"), 5_000)
            compose.onNodeWithText("記得").performClick()
            compose.waitUntilAtLeastOneExists(hasText("已完成 2 條"), 5_000)
            // The forgotten pattern comes back within the session as a review; public examples have no blank, so no question.
            compose.waitUntilAtLeastOneExists(hasText("顯示說明"), 5_000)
            shot("4e-grammar-review")
            compose.onNodeWithText("顯示說明").performClick()
            compose.waitUntilAtLeastOneExists(hasText("記得"), 5_000)
            compose.onNodeWithText("記得").performClick()
            compose.onNodeWithContentDescription("結束文法學習").performClick()
            compose.waitUntilAtLeastOneExists(hasText("今日任務"), 5_000)

            compose.onNodeWithText("文法一覽").performScrollTo().performClick()
            compose.waitUntilAtLeastOneExists(hasText("N5 · 4 條"), 5_000)
            shot("4f-grammar-list")
            compose.onNodeWithContentDescription("〜ばかりか", useUnmergedTree = true).performClick()
            compose.waitUntilAtLeastOneExists(hasText("不僅⋯⋯而且"), 5_000)
            shot("4g-grammar-detail")
            compose.onNodeWithContentDescription("返回").performClick()
            compose.onNodeWithContentDescription("返回").performClick()
            compose.waitUntilAtLeastOneExists(hasText("今日任務"), 5_000)

            compose.onNodeWithText("題目練習").performScrollTo().performClick()
            compose.waitUntilAtLeastOneExists(hasText("讀解"), 5_000)
            shot("4h-practice-list")
            compose.onAllNodesWithText("讀解").onLast().performClick()
            compose.waitUntilAtLeastOneExists(hasText("第 1／2 題"), 5_000)
            shot("4i-practice-reading")
            compose.onNodeWithText("2　本屋").performScrollTo().performClick()
            compose.waitUntilAtLeastOneExists(hasText("下一題"), 5_000)
            shot("4j-practice-answered")
            compose.onNodeWithText("下一題").performClick()
            compose.waitUntilAtLeastOneExists(hasText("第 2／2 題"), 5_000)
            compose.onNodeWithText("3　日曜日").performScrollTo().performClick()
            compose.onNodeWithText("看結果").performClick()
            compose.waitUntilAtLeastOneExists(hasText("這次答對 1／2 題。"), 5_000)
            compose.onNodeWithText("回到練習清單").performClick()
            compose.waitUntilAtLeastOneExists(hasText("只看答錯 1 題"), 5_000)
            compose.onNodeWithText("課題理解").performClick()
            compose.waitUntilAtLeastOneExists(hasText("音軌 01-02"), 5_000)
            shot("4k-practice-listening")
            compose.onNodeWithContentDescription("結束練習").performClick()

            compose.onNodeWithText("N5 模擬考 · 第 1 回").performScrollTo().performClick()
            compose.waitUntilAtLeastOneExists(hasText("開始第 1 節"), 5_000)
            shot("4l-exam-intro")
            for ((n, choice) in listOf(1 to "1　えき", 2 to "2　に", 3 to "1　先に行く")) {
                if (n > 1) compose.waitUntilAtLeastOneExists(hasText("開始第 $n 節"), 5_000)
                compose.onNodeWithText("開始第 $n 節").performClick()
                compose.waitUntilAtLeastOneExists(hasText(choice), 5_000)
                compose.onNodeWithText(choice).performScrollTo().performClick()
                if (n == 1) {
                    shot("4m-exam-running")
                    compose.onNodeWithText("暫停").performClick()
                    compose.waitUntilAtLeastOneExists(hasText("已暫停"), 5_000)
                    shot("4n-exam-paused")
                    compose.onNodeWithText("繼續").performClick()
                }
                if (n == 3) shot("4o-exam-listening")
                compose.onAllNodesWithText("交卷").onFirst().performClick()
                compose.onNode(hasText("交卷") and hasAnyAncestor(isDialog())).performClick()
            }
            compose.waitUntilAtLeastOneExists(hasText("估計分數", substring = true), 5_000)
            shot("4p-exam-done")
            compose.onNodeWithText("逐題檢討").performScrollTo()
            shot("4q-exam-review")
            compose.onNodeWithText("練習這回答錯的 1 題").performClick()
            compose.waitUntilAtLeastOneExists(hasText("第 1／1 題"), 5_000)
            compose.onNodeWithContentDescription("結束練習").performClick()
            compose.waitUntilAtLeastOneExists(hasText("回到練習清單"), 5_000)
            compose.onNodeWithText("回到練習清單").performClick()
            compose.waitUntilAtLeastOneExists(hasText("上次", substring = true), 5_000)
            compose.onNodeWithContentDescription("返回").performClick()
            compose.waitUntilAtLeastOneExists(hasText("今日任務"), 5_000)

            compose.onNodeWithText("近義詞辨析").performScrollTo().performClick()
            compose.waitUntilAtLeastOneExists(hasText("N5 · 1 條"), 5_000)
            shot("4r-synonym-list")
            compose.onNodeWithContentDescription("返回").performClick()
            compose.waitUntilAtLeastOneExists(hasText("今日任務"), 5_000)

            compose.onAllNodesWithText("書庫").onFirst().performClick()
            compose.waitUntilAtLeastOneExists(hasText("言の葉 公開內容包"), 5_000)
            shot("5-library")
            // Reads the real audio-manifest.json from the audio-latest release; nothing is downloaded.
            compose.onNodeWithText("下載音檔包").performScrollTo().performClick()
            compose.waitUntilAtLeastOneExists(hasText("例句 N5"), 30_000)
            shot("5b-audio-download")
            compose.onNodeWithText("取消").performClick()

            compose.onNodeWithText("我的").performClick()
            compose.waitUntilAtLeastOneExists(hasText("備份"), 5_000)
            shot("6-settings")

            compose.onNodeWithText("關於與授權").performScrollTo().performClick()
            compose.waitUntilAtLeastOneExists(hasText("VOICEVOX:四国めたん（語音合成）"), 5_000)
            shot("7-about")
        }
    }
}
