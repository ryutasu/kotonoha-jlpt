package io.github.ryutasu.kotonoha.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File

object TestPacks {
    /** Builds a minimal pack following docs/content-pack.md v1. */
    fun build(
        context: Context,
        id: String,
        kind: String,
        rows: List<Array<Any?>>,
        schema: Int = 1,
        redistributable: Int = 1,
        withOrigin: Boolean = true,
        media: Map<String, ByteArray> = emptyMap(),
        kanji: Boolean = false,
        grammar: Boolean = false,
        questions: Boolean = false,
        kanjiZh: Boolean = false,
        /** synonym_note at this schema_minor: 0 none, 1 without explanation_ja, 2 with it. */
        synonymMinor: Int = 0,
    ): File {
        val f = File(context.cacheDir, "$id-${System.nanoTime()}.kpack")
        SQLiteDatabase.openOrCreateDatabase(f, null).use { db ->
            db.version = schema
            db.execSQL("CREATE TABLE pack_meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
            mapOf(
                "format" to "kotonoha-pack", "schema_version" to "$schema", "schema_minor" to "1", "pack_id" to id,
                "pack_version" to "$schema.0.0", "kind" to kind, "title" to "包 $id", "created_at" to "2026-12-12T00:00:00Z",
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
            if (kanji && kind == "public") {
                db.execSQL(
                    "CREATE TABLE kanji (literal TEXT PRIMARY KEY, source_id TEXT, grade INTEGER, stroke_count INTEGER, freq_rank INTEGER, " +
                        "jlpt_old INTEGER, radical INTEGER, on_readings TEXT, kun_readings TEXT, nanori TEXT, meanings_en TEXT)",
                )
                db.execSQL("INSERT INTO kanji VALUES ('本', 's', 1, 5, 10, 4, 75, '[\"ホン\"]', '[\"もと\"]', '[]', '[\"book\",\"origin\"]')")
                if (kanjiZh) {
                    db.execSQL("ALTER TABLE kanji ADD COLUMN meanings_zh TEXT")
                    db.execSQL("UPDATE kanji SET meanings_zh = '[\"書\",\"根本\"]' WHERE literal = '本'")
                    db.execSQL("INSERT INTO kanji VALUES ('日', 's', 1, 4, 1, 4, 72, '[\"ニチ\"]', '[\"ひ\"]', '[]', '[\"day\",\"sun\"]', NULL)")
                }
                db.execSQL("CREATE TABLE kanji_strokes (literal TEXT PRIMARY KEY, source_id TEXT, viewbox TEXT, strokes TEXT)")
                db.execSQL("INSERT INTO kanji_strokes VALUES ('本', 's', '0 0 109 109', '[{\"d\":\"M10,20L90,20\"},{\"d\":\"M54,5L54,100\"}]')")
            }
            if (kanji && kind == "personal") {
                db.execSQL(
                    "CREATE TABLE kanji_mnemonic (literal TEXT, source_id TEXT, level INTEGER, components TEXT, mnemonic_ja TEXT, " +
                        "on_readings TEXT, kun_readings TEXT, glosses_ja TEXT, family TEXT, sort_key REAL, PRIMARY KEY (literal, source_id))",
                )
                db.execSQL("INSERT INTO kanji_mnemonic VALUES ('本', 's', 5, '[\"木\",\"一\"]', '{木|き}の根もと', '[\"ホン\"]', '[\"もと\"]', '[\"書物\"]', NULL, 1)")
                db.execSQL("CREATE TABLE kanji_example (literal TEXT, source_id TEXT, ord INTEGER, ja TEXT, ruby TEXT, reading TEXT, PRIMARY KEY (literal, source_id, ord))")
                db.execSQL("INSERT INTO kanji_example VALUES ('本', 's', 1, '日本', '{日本|にほん}', 'にほん')")
            }
            if (grammar) {
                db.execSQL(
                    "CREATE TABLE grammar (grammar_key TEXT PRIMARY KEY, merge_key TEXT NOT NULL, source_id TEXT NOT NULL, level INTEGER, " +
                        "pattern TEXT NOT NULL, meaning_zh TEXT, connection TEXT, explanation_zh TEXT, note TEXT, sort_key REAL, " +
                        "meaning_ja TEXT, forms TEXT, chapter TEXT)",
                )
                db.execSQL("CREATE TABLE grammar_example (grammar_key TEXT, ord INTEGER, ja TEXT, ruby TEXT, zh TEXT, source_id TEXT, audio_media_key TEXT)")
                val g = listOf("にもかかわらず" to "儘管", "ばかりか" to "不僅", "に限って" to "偏偏", "をはじめ" to "以…為首")
                g.forEachIndexed { i, (p, m) ->
                    val meaning = if (kind == "public") m else null
                    db.execSQL(
                        "INSERT INTO grammar VALUES (?, ?, 's', 2, ?, ?, NULL, NULL, NULL, ?, '意味', NULL, NULL)",
                        arrayOf<Any?>("$id-g$i", p, "〜$p", meaning, i.toDouble()),
                    )
                }
                db.execSQL("INSERT INTO grammar_example VALUES ('$id-g0', 1, '雨にもかかわらず行われた。', '{雨|あめ}<b>にもかかわらず</b>{行|おこな}われた。', '儘管下雨仍舉行。', 's', NULL)")
            }
            if (questions) {
                db.execSQL("CREATE TABLE passage (passage_key TEXT PRIMARY KEY, source_id TEXT, level INTEGER, title TEXT, ruby TEXT, zh TEXT, audio_media_key TEXT)")
                db.execSQL(
                    "CREATE TABLE question (question_key TEXT PRIMARY KEY, source_id TEXT, level INTEGER, section TEXT, subtype TEXT, exam_ref TEXT, " +
                        "passage_key TEXT, ord INTEGER, stem TEXT, choices TEXT, answer INTEGER, explanation_zh TEXT, audio_media_key TEXT, explanation_ja TEXT)",
                )
                db.execSQL("INSERT INTO passage VALUES ('r1', 's', 2, NULL, '{今日|きょう}は<u>雨</u>だった。\n明日は晴れる。', '今天下雨。', NULL)")
                db.execSQL("INSERT INTO passage VALUES ('l1', 's', 2, '01-02', '男と女が話しています。\n男：行きます。\n女：待って。', NULL, NULL)")
                listOf(
                    arrayOf<Any?>("q-v1", "vocab", "漢字読み", "p.1", null, "<u>{雨|あめ}</u>の読み方", "[\"あめ\",\"かさ\",\"くも\"]", 0),
                    arrayOf<Any?>("q-r1", "reading", null, "p.2", "r1", "天気は？", "[\"雨\",\"晴れ\",\"雪\"]", 0),
                    arrayOf<Any?>("q-r2", "reading", null, "p.2", "r1", "明日は？", "[\"雨\",\"晴れ\",\"雪\"]", 1),
                    arrayOf<Any?>("q-l1", "listening", "課題理解", "音声 01-02", "l1", "男はどうしますか。", "[\"行く\",\"待つ\",\"帰る\"]", 1),
                    arrayOf<Any?>("q-m1", "vocab", "漢字読み", "模擬試験第1回 問1", null, "問", "[\"あ\",\"い\",\"う\"]", 2),
                ).forEach { db.execSQL("INSERT INTO question VALUES (?, 's', 2, ?, ?, ?, ?, 1, ?, ?, ?, NULL, NULL, '解説')", it) }
            }
            if (synonymMinor > 0) {
                val ja = if (synonymMinor >= 2) ", explanation_ja TEXT" else ""
                db.execSQL("CREATE TABLE synonym_note (note_key TEXT PRIMARY KEY, source_id TEXT, level INTEGER, title TEXT, members TEXT, explanation_zh TEXT, examples TEXT$ja)")
                db.execSQL(
                    "INSERT INTO synonym_note (note_key, source_id, title, members, explanation_zh, examples) VALUES " +
                        "('n1', 's', '本／書物', '[\"本|\",\"書物|しょもつ\"]', '中文說明', '[{\"ja\":\"本を読む。\",\"ruby\":\"{本|ほん}を{読|よ}む。\",\"zh\":null}]')",
                )
                if (synonymMinor >= 2) db.execSQL("INSERT INTO synonym_note (note_key, source_id, title, members, explanation_ja) VALUES ('n2', 's', '犬／狗', '[\"犬|いぬ\"]', '日本語の説明')")
            }
            if (media.isNotEmpty()) {
                db.execSQL("CREATE TABLE media (media_key TEXT PRIMARY KEY, source_id TEXT NOT NULL, mime TEXT NOT NULL, data BLOB NOT NULL)")
                media.forEach { (k, v) -> db.execSQL("INSERT INTO media VALUES (?, 's', 'audio/ogg', ?)", arrayOf(k, v)) }
            }
        }
        return f
    }

}
