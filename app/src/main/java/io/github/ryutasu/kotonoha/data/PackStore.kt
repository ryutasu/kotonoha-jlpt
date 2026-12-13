package io.github.ryutasu.kotonoha.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.ryutasu.kotonoha.core.grammar.GrammarExample
import io.github.ryutasu.kotonoha.core.grammar.GrammarOption
import io.github.ryutasu.kotonoha.core.grammar.GrammarRow
import io.github.ryutasu.kotonoha.core.kanji.Kanji
import io.github.ryutasu.kotonoha.core.pack.PackCheck
import io.github.ryutasu.kotonoha.core.pack.PackKind
import io.github.ryutasu.kotonoha.core.pack.PackMeta
import io.github.ryutasu.kotonoha.core.practice.Passage
import io.github.ryutasu.kotonoha.core.practice.Question
import io.github.ryutasu.kotonoha.core.vocab.VocabExample
import io.github.ryutasu.kotonoha.core.vocab.VocabRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import io.github.ryutasu.kotonoha.core.synonym.SynonymExample
import io.github.ryutasu.kotonoha.core.synonym.SynonymNote
import io.github.ryutasu.kotonoha.core.synonym.WordRef
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

data class InstalledPack(val meta: PackMeta, val vocabCount: Int, val file: File, val mediaCount: Int = 0)

data class SourceInfo(val title: String, val author: String, val license: String, val attribution: String, val url: String?)

/** A candidate study item: merge_key with its easiest level and suggested order. */
data class Candidate(val mergeKey: String, val level: Int?, val sortKey: Double?, val fromPublic: Boolean)

data class KanjiInfo(
    val literal: String,
    val strokeCount: Int?,
    val onReadings: List<String>,
    val kunReadings: List<String>,
    val meaningsEn: List<String>,
    /** SVG path data per stroke (KanjiVG, viewBox 0 0 109 109); empty when no pack has strokes for it. */
    val strokes: List<String>,
    /** Traditional Chinese meanings (schema minor 4); empty when the pack has none yet. */
    val meaningsZh: List<String> = emptyList(),
)

data class KanjiExample(val ruby: String, val reading: String?)

/** One personal pack's memory aid for a kanji (docs/content-pack.md §4.9). */
data class KanjiMnemonic(
    val packTitle: String,
    val components: List<String>,
    val mnemonicJa: String?,
    val onReadings: List<String>,
    val kunReadings: List<String>,
    val glossesJa: List<String>,
    val examples: List<KanjiExample>,
)

data class KanjiWord(val headword: String, val reading: String, val meaningZh: String?, val level: Int?)

class PackImportException(message: String) : Exception(message)

/**
 * Installed content packs (read-only SQLite files in filesDir/packs, docs/content-pack.md).
 * Packs are attached to one in-memory connection so all queries see public and personal packs together.
 */
@Singleton
class PackStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val dir = File(context.filesDir, "packs").apply { mkdirs() }
    private val lock = Any()
    private var db: SQLiteDatabase? = null
    private var attached: List<Pair<String, InstalledPack>> = emptyList()
    private val candidateCache = HashMap<Pair<String, Set<Int>>, List<Candidate>>()
    private var kanjiLevelCache: Map<String, Int>? = null

    private val _packs = MutableStateFlow<List<InstalledPack>>(emptyList())
    val packs: StateFlow<List<InstalledPack>> = _packs

    init {
        dir.listFiles { f -> f.name.endsWith(".part") }?.forEach { it.delete() }
        reopen()
    }

    /** Validates [input] as a .kpack and installs it, replacing any pack with the same pack_id. */
    suspend fun import(input: InputStream): PackMeta = withContext(Dispatchers.IO) {
        // Staged in the packs folder itself so the final rename is atomic: a failed import never touches the old pack.
        val tmp = File(dir, "import-${System.nanoTime()}.part")
        try {
            input.use { src -> tmp.outputStream().use { src.copyTo(it) } }
            val meta = validate(tmp)
            synchronized(lock) {
                closeLocked()
                try {
                    val target = File(dir, "${meta.packId}.kpack")
                    if (!tmp.renameTo(target)) throw PackImportException("無法寫入內容包，請確認手機儲存空間")
                } finally {
                    reopenLocked()
                }
            }
            meta
        } finally {
            tmp.delete()
        }
    }

    suspend fun importUri(uri: Uri): PackMeta =
        import(context.contentResolver.openInputStream(uri) ?: throw PackImportException("無法開啟檔案"))

    suspend fun delete(packId: String) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            closeLocked()
            try {
                File(dir, "$packId.kpack").delete()
            } finally {
                reopenLocked()
            }
        }
    }

    private fun validate(file: File): PackMeta {
        val pack = try {
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)
        } catch (e: Exception) {
            throw PackImportException("這不是內容包檔案（.kpack）")
        }
        pack.use { p ->
            val meta = try {
                p.rawQuery("SELECT key, value FROM pack_meta", null).use { c ->
                    buildMap<String, String> { while (c.moveToNext()) put(c.getString(0), c.getString(1)) }
                }
            } catch (e: Exception) {
                throw PackImportException("這不是內容包檔案（缺少 pack_meta）")
            }
            val m = when (val r = PackMeta.check(meta, p.version)) {
                is PackCheck.Ok -> r.meta
                PackCheck.NeedsNewerApp -> throw PackImportException("此內容包需要較新版的言の葉，請更新 APP")
                PackCheck.TooOld -> throw PackImportException("內容包太舊，請重新產生或下載")
                is PackCheck.Invalid -> throw PackImportException("內容包格式錯誤：${r.reason}")
            }
            try {
                p.rawQuery("SELECT COUNT(*) FROM vocab", null).use { it.moveToFirst() }
                val notRedistributable = p.rawQuery("SELECT COUNT(*) FROM source WHERE redistributable = 0", null)
                    .use { it.moveToFirst(); it.getInt(0) }
                if (m.kind == PackKind.Public && notRedistributable > 0) {
                    throw PackImportException("公開包不可含有僅限個人使用的來源")
                }
            } catch (e: PackImportException) {
                throw e
            } catch (e: Exception) {
                throw PackImportException("內容包缺少必要的資料表")
            }
            return m
        }
    }

    private fun reopen() = synchronized(lock) { reopenLocked() }

    private fun closeLocked() {
        candidateCache.clear()
        kanjiLevelCache = null
        db?.close()
        db = null
        attached = emptyList()
    }

    private fun reopenLocked() {
        closeLocked()
        val installed = dir.listFiles { f -> f.name.endsWith(".kpack") }.orEmpty().sortedBy { it.name }.mapNotNull { f ->
            runCatching { readInstalled(f) }.getOrNull()
        }
        // SQLite allows 10 attached databases by default.
        val usable = installed.take(10)
        val conn = SQLiteDatabase.create(null)
        attached = usable.mapIndexed { i, pack ->
            conn.execSQL("ATTACH DATABASE ? AS p$i", arrayOf(pack.file.path))
            "p$i" to pack
        }
        db = conn
        _packs.value = usable
    }

    private fun readInstalled(f: File): InstalledPack =
        SQLiteDatabase.openDatabase(f.path, null, SQLiteDatabase.OPEN_READONLY).use { p ->
            val meta = p.rawQuery("SELECT key, value FROM pack_meta", null).use { c ->
                buildMap<String, String> { while (c.moveToNext()) put(c.getString(0), c.getString(1)) }
            }
            val m = (PackMeta.check(meta, p.version) as PackCheck.Ok).meta
            fun count(table: String) =
                runCatching { p.rawQuery("SELECT COUNT(*) FROM $table", null).use { it.moveToFirst(); it.getInt(0) } }.getOrDefault(0)
            InstalledPack(m, count("vocab"), f, count("media"))
        }

    private fun <T> query(block: (SQLiteDatabase, List<Pair<String, InstalledPack>>) -> T): T =
        synchronized(lock) { block(checkNotNull(db), attached) }

    /** Every vocab merge_key whose easiest level is in [levels]; public-pack order first. */
    suspend fun vocabCandidates(levels: Set<Int>): List<Candidate> = candidates("vocab", levels)

    /** Same as [vocabCandidates] for grammar patterns; packs without a grammar table are skipped. */
    suspend fun grammarCandidates(levels: Set<Int>): List<Candidate> = candidates("grammar", levels)

    private suspend fun candidates(table: String, levels: Set<Int>): List<Candidate> = withContext(Dispatchers.IO) {
        query { conn, packs ->
            candidateCache[table to levels]?.let { return@query it }
            val byKey = HashMap<String, Candidate>()
            for ((alias, pack) in packs) {
                val isPublic = pack.meta.kind == PackKind.Public
                if (!hasTable(conn, alias, table)) continue
                conn.rawQuery("SELECT merge_key, level, sort_key FROM $alias.$table", null).use { c ->
                    while (c.moveToNext()) {
                        val key = c.getString(0)
                        val level = if (c.isNull(1)) null else c.getInt(1)
                        val sort = if (c.isNull(2)) null else c.getDouble(2)
                        val old = byKey[key]
                        byKey[key] = if (old == null) {
                            Candidate(key, level, sort, isPublic)
                        } else {
                            Candidate(
                                key,
                                listOfNotNull(old.level, level).maxOrNull(),
                                if (old.fromPublic || !isPublic) old.sortKey ?: sort else sort ?: old.sortKey,
                                old.fromPublic || isPublic,
                            )
                        }
                    }
                }
            }
            byKey.values
                .filter { it.level in levels }
                .sortedWith(
                    compareByDescending<Candidate> { it.level }
                        .thenBy { !it.fromPublic }
                        .thenBy(nullsLast()) { it.sortKey }
                        .thenBy { it.mergeKey },
                ).also { candidateCache[table to levels] = it }
        }
    }

    /** All rows of every pack sharing [mergeKey], with their examples. */
    suspend fun vocabRows(mergeKey: String): List<VocabRow> = withContext(Dispatchers.IO) {
        query { conn, packs ->
            packs.flatMap { (alias, pack) ->
                val origin = if (hasColumn(conn, alias, "vocab", "origin")) "origin" else "NULL"
                val rows = conn.rawQuery(
                    "SELECT vocab_key, level, sort_key, headword, reading, pitch, pos, meaning_zh, tags, $origin, note_ja " +
                        "FROM $alias.vocab WHERE merge_key = ?",
                    arrayOf(mergeKey),
                ).use { c ->
                    buildList {
                        while (c.moveToNext()) {
                            add(
                                VocabRow(
                                    packId = pack.meta.packId,
                                    packTitle = pack.meta.title,
                                    packKind = pack.meta.kind,
                                    vocabKey = c.getString(0),
                                    mergeKey = mergeKey,
                                    level = if (c.isNull(1)) null else c.getInt(1),
                                    sortKey = if (c.isNull(2)) null else c.getDouble(2),
                                    headword = c.getString(3),
                                    reading = c.getString(4),
                                    pitch = c.getString(5),
                                    pos = c.getString(6),
                                    meaningZh = c.getString(7) ?: "",
                                    tags = parseTags(c.getString(8)),
                                    examples = emptyList(),
                                    origin = c.getString(9),
                                    noteJa = c.getString(10),
                                ),
                            )
                        }
                    }
                }
                rows.map { r -> r.copy(examples = examples(conn, alias, r.vocabKey)) }
            }
        }
    }

    private fun hasTable(conn: SQLiteDatabase, alias: String, table: String): Boolean =
        conn.rawQuery("SELECT 1 FROM $alias.sqlite_master WHERE type = 'table' AND name = ?", arrayOf(table)).use { it.moveToFirst() }

    private fun hasColumn(conn: SQLiteDatabase, alias: String, table: String, column: String): Boolean =
        conn.rawQuery("PRAGMA $alias.table_info($table)", null).use { c ->
            generateSequence { if (c.moveToNext()) c.getString(1) else null }.any { it == column }
        }

    private fun examples(conn: SQLiteDatabase, alias: String, vocabKey: String): List<VocabExample> =
        runCatching {
            conn.rawQuery("SELECT kind, ja, ruby, zh, ord FROM $alias.vocab_example WHERE vocab_key = ? ORDER BY ord", arrayOf(vocabKey)).use { c ->
                buildList { while (c.moveToNext()) add(VocabExample(c.getString(0), c.getString(1), c.getString(2) ?: c.getString(1), c.getString(3), c.getInt(4))) }
            }
        }.getOrDefault(emptyList())

    /** Audio clip for [mediaKey] (`vocab:<vocab_key>` or `vocab_example:<vocab_key>#<ord>`, §4.7.1) from any installed pack. */
    suspend fun media(mediaKey: String): ByteArray? = withContext(Dispatchers.IO) {
        query { conn, packs ->
            packs.filter { it.second.mediaCount > 0 }.firstNotNullOfOrNull { (alias, _) ->
                conn.rawQuery("SELECT data FROM $alias.media WHERE media_key = ?", arrayOf(mediaKey)).use { c ->
                    if (c.moveToFirst()) c.getBlob(0) else null
                }
            }
        }
    }

    suspend fun sources(): List<SourceInfo> = withContext(Dispatchers.IO) {
        query { conn, packs ->
            packs.flatMap { (alias, _) ->
                conn.rawQuery("SELECT title, author, license, attribution, url FROM $alias.source", null).use { c ->
                    buildList { while (c.moveToNext()) add(SourceInfo(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4))) }
                }
            }.distinct()
        }
    }

    /** JLPT level of every kanji used in an installed word list (easiest word wins, §7). */
    suspend fun kanjiLevels(): Map<String, Int> = withContext(Dispatchers.IO) {
        query { conn, packs ->
            kanjiLevelCache ?: Kanji.levels(
                packs.asSequence().flatMap { (alias, _) ->
                    conn.rawQuery("SELECT headword, level FROM $alias.vocab ORDER BY level DESC, sort_key", null).use { c ->
                        buildList { while (c.moveToNext()) add(c.getString(0) to (if (c.isNull(1)) null else c.getInt(1))) }
                    }
                },
            ).also { kanjiLevelCache = it }
        }
    }

    /** Dictionary data and strokes for [literal] from the first pack that has them; null when no pack knows it. */
    suspend fun kanji(literal: String): KanjiInfo? = withContext(Dispatchers.IO) {
        query { conn, packs ->
            val strokes = packs.firstNotNullOfOrNull { (alias, _) ->
                runCatching {
                    conn.rawQuery("SELECT strokes FROM $alias.kanji_strokes WHERE literal = ?", arrayOf(literal)).use { c ->
                        if (c.moveToFirst()) Kanji.strokes(c.getString(0)) else null
                    }
                }.getOrNull()
            }.orEmpty()
            packs.firstNotNullOfOrNull { (alias, _) ->
                runCatching {
                    val zh = if (hasColumn(conn, alias, "kanji", "meanings_zh")) "meanings_zh" else "NULL"
                    conn.rawQuery(
                        "SELECT stroke_count, on_readings, kun_readings, meanings_en, $zh FROM $alias.kanji WHERE literal = ?", arrayOf(literal),
                    ).use { c ->
                        if (!c.moveToFirst()) null
                        else KanjiInfo(
                            literal, if (c.isNull(0)) null else c.getInt(0),
                            parseTags(c.getString(1)), parseTags(c.getString(2)), parseTags(c.getString(3)), strokes, parseTags(c.getString(4)),
                        )
                    }
                }.getOrNull()
            } ?: strokes.takeIf { it.isNotEmpty() }?.let { KanjiInfo(literal, it.size, emptyList(), emptyList(), emptyList(), it) }
        }
    }

    suspend fun kanjiMnemonics(literal: String): List<KanjiMnemonic> = withContext(Dispatchers.IO) {
        query { conn, packs ->
            packs.flatMap { (alias, pack) ->
                runCatching {
                    conn.rawQuery(
                        "SELECT source_id, components, mnemonic_ja, on_readings, kun_readings, glosses_ja " +
                            "FROM $alias.kanji_mnemonic WHERE literal = ?",
                        arrayOf(literal),
                    ).use { c ->
                        buildList {
                            while (c.moveToNext()) {
                                val examples = conn.rawQuery(
                                    "SELECT ruby, reading FROM $alias.kanji_example WHERE literal = ? AND source_id = ? ORDER BY ord",
                                    arrayOf(literal, c.getString(0)),
                                ).use { e -> buildList { while (e.moveToNext()) add(KanjiExample(e.getString(0), e.getString(1))) } }
                                add(
                                    KanjiMnemonic(
                                        pack.meta.title, parseTags(c.getString(1)), c.getString(2), parseTags(c.getString(3)),
                                        parseTags(c.getString(4)), parseTags(c.getString(5)), examples,
                                    ),
                                )
                            }
                        }
                    }
                }.getOrDefault(emptyList())
            }
        }
    }

    /** Up to [limit] words whose headword contains [literal], easiest level first, one per headword and reading. */
    suspend fun wordsWithKanji(literal: String, limit: Int = 30): List<KanjiWord> = withContext(Dispatchers.IO) {
        query { conn, packs ->
            val byKey = LinkedHashMap<String, KanjiWord>()
            for ((alias, _) in packs) {
                // instr() scans ~10k short strings in a few ms; LIMIT keeps the result small.
                conn.rawQuery(
                    "SELECT headword, reading, meaning_zh, level FROM $alias.vocab WHERE instr(headword, ?) > 0 " +
                        "ORDER BY level DESC, sort_key LIMIT ?",
                    arrayOf(literal, limit.toString()),
                ).use { c ->
                    while (c.moveToNext()) {
                        val w = KanjiWord(c.getString(0), c.getString(1), c.getString(2), if (c.isNull(3)) null else c.getInt(3))
                        val key = "${w.headword}|${w.reading}"
                        val old = byKey[key]
                        if (old == null) byKey[key] = w
                        else byKey[key] = old.copy(meaningZh = old.meaningZh ?: w.meaningZh, level = listOfNotNull(old.level, w.level).maxOrNull())
                    }
                }
            }
            byKey.values.sortedByDescending { it.level ?: 0 }.take(limit)
        }
    }

    /** All grammar rows sharing [mergeKey] across packs, with examples. */
    suspend fun grammarRows(mergeKey: String): List<GrammarRow> = withContext(Dispatchers.IO) {
        query { conn, packs ->
            packs.filter { (alias, _) -> hasTable(conn, alias, "grammar") }.flatMap { (alias, pack) ->
                val minor1 = hasColumn(conn, alias, "grammar", "meaning_ja")
                val extra = if (minor1) "meaning_ja, forms" else "NULL, NULL"
                conn.rawQuery(
                    "SELECT grammar_key, level, sort_key, pattern, meaning_zh, $extra, connection, explanation_zh, note " +
                        "FROM $alias.grammar WHERE merge_key = ?",
                    arrayOf(mergeKey),
                ).use { c ->
                    buildList {
                        while (c.moveToNext()) {
                            val key = c.getString(0)
                            add(
                                GrammarRow(
                                    packId = pack.meta.packId, packTitle = pack.meta.title, packKind = pack.meta.kind,
                                    grammarKey = key, mergeKey = mergeKey,
                                    level = if (c.isNull(1)) null else c.getInt(1), sortKey = if (c.isNull(2)) null else c.getDouble(2),
                                    pattern = c.getString(3), meaningZh = c.getString(4), meaningJa = c.getString(5),
                                    forms = parseTags(c.getString(6)), connection = c.getString(7),
                                    explanationZh = c.getString(8), note = c.getString(9),
                                    examples = grammarExamples(conn, alias, key),
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    private fun grammarExamples(conn: SQLiteDatabase, alias: String, key: String): List<GrammarExample> = runCatching {
        conn.rawQuery("SELECT ja, ruby, zh FROM $alias.grammar_example WHERE grammar_key = ? ORDER BY ord", arrayOf(key)).use { c ->
            buildList { while (c.moveToNext()) add(GrammarExample(c.getString(0), c.getString(1) ?: c.getString(0), c.getString(2))) }
        }
    }.getOrDefault(emptyList())

    /** Display pattern of every grammar merge_key (public pack wins), for lists; merge_key itself is never shown. */
    suspend fun grammarPatterns(): Map<String, String> = withContext(Dispatchers.IO) {
        query { conn, packs ->
            val out = HashMap<String, String>()
            for ((alias, pack) in packs.sortedBy { it.second.meta.kind != PackKind.Public }) {
                if (!hasTable(conn, alias, "grammar")) continue
                conn.rawQuery("SELECT merge_key, pattern FROM $alias.grammar", null).use { c ->
                    while (c.moveToNext()) out.putIfAbsent(c.getString(0), c.getString(1))
                }
            }
            out
        }
    }

    /** Patterns of [level] from every pack, as distractor candidates for cloze questions. */
    suspend fun grammarOptions(level: Int): List<GrammarOption> = withContext(Dispatchers.IO) {
        query { conn, packs ->
            packs.filter { (alias, _) -> hasTable(conn, alias, "grammar") }.flatMap { (alias, _) ->
                val forms = if (hasColumn(conn, alias, "grammar", "forms")) "forms" else "NULL"
                conn.rawQuery("SELECT merge_key, pattern, $forms, connection FROM $alias.grammar WHERE level = ?", arrayOf(level.toString())).use { c ->
                    buildList { while (c.moveToNext()) add(GrammarOption(c.getString(0), c.getString(1), parseTags(c.getString(2)), c.getString(3))) }
                }
            }
        }
    }

    /** Every question of every pack, in each pack's own (book) order. */
    suspend fun questions(): List<Question> = withContext(Dispatchers.IO) {
        query { conn, packs ->
            packs.filter { (alias, _) -> hasTable(conn, alias, "question") }.flatMap { (alias, pack) ->
                val ja = if (hasColumn(conn, alias, "question", "explanation_ja")) "explanation_ja" else "NULL"
                conn.rawQuery(
                    "SELECT question_key, level, section, subtype, exam_ref, passage_key, stem, choices, answer, explanation_zh, $ja, audio_media_key " +
                        "FROM $alias.question ORDER BY rowid",
                    null,
                ).use { c ->
                    buildList {
                        while (c.moveToNext()) {
                            add(
                                Question(
                                    packId = pack.meta.packId, packTitle = pack.meta.title, key = c.getString(0),
                                    level = if (c.isNull(1)) null else c.getInt(1), section = c.getString(2), subtype = c.getString(3),
                                    examRef = c.getString(4), passageKey = c.getString(5), stem = c.getString(6) ?: "",
                                    choices = parseTags(c.getString(7)), answer = c.getInt(8), explanationZh = c.getString(9),
                                    explanationJa = c.getString(10), audioMediaKey = c.getString(11),
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    /** Every synonym note of every pack; explanation_ja only exists from schema_minor 2. */
    suspend fun synonymNotes(): List<SynonymNote> = withContext(Dispatchers.IO) {
        query { conn, packs ->
            packs.filter { (alias, _) -> hasTable(conn, alias, "synonym_note") }.flatMap { (alias, pack) ->
                val ja = if (hasColumn(conn, alias, "synonym_note", "explanation_ja")) "explanation_ja" else "NULL"
                conn.rawQuery("SELECT note_key, title, members, explanation_zh, $ja, examples FROM $alias.synonym_note ORDER BY rowid", null).use { c ->
                    buildList {
                        while (c.moveToNext()) {
                            add(
                                SynonymNote(
                                    pack.meta.packId, pack.meta.title, c.getString(0), c.getString(1), parseTags(c.getString(2)),
                                    explanationJa = c.getString(4), explanationZh = c.getString(3), examples = parseExamples(c.getString(5)),
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    /** One entry per vocab merge_key: the public pack's spelling and meaning first, the easiest level across packs. */
    suspend fun wordRefs(): List<WordRef> = withContext(Dispatchers.IO) {
        query { conn, packs ->
            val out = LinkedHashMap<String, WordRef>()
            for ((alias, _) in packs.sortedBy { it.second.meta.kind != PackKind.Public }) {
                if (!hasTable(conn, alias, "vocab")) continue
                conn.rawQuery("SELECT merge_key, headword, reading, meaning_zh, level FROM $alias.vocab", null).use { c ->
                    while (c.moveToNext()) {
                        val level = if (c.isNull(4)) null else c.getInt(4)
                        val old = out[c.getString(0)]
                        out[c.getString(0)] = old?.copy(
                            meaningZh = old.meaningZh ?: c.getString(3),
                            level = listOfNotNull(old.level, level).maxOrNull(),
                        ) ?: WordRef(c.getString(0), c.getString(1), c.getString(2), c.getString(3), level)
                    }
                }
            }
            out.values.toList()
        }
    }

    private fun parseExamples(json: String?): List<SynonymExample> = json?.let { text ->
        runCatching {
            Json.parseToJsonElement(text).jsonArray.map { e ->
                val o = e.jsonObject
                val ja = o["ja"]?.jsonPrimitive?.contentOrNull.orEmpty()
                SynonymExample(ja, o["ruby"]?.jsonPrimitive?.contentOrNull ?: ja, o["zh"]?.jsonPrimitive?.contentOrNull)
            }
        }.getOrNull()
    }.orEmpty()

    /** The reading text or listening script [key] of pack [packId]. */
    suspend fun passage(packId: String, key: String): Passage? = withContext(Dispatchers.IO) {
        query { conn, packs ->
            val alias = packs.firstOrNull { it.second.meta.packId == packId }?.first ?: return@query null
            if (!hasTable(conn, alias, "passage")) return@query null
            conn.rawQuery("SELECT title, ruby, zh, audio_media_key FROM $alias.passage WHERE passage_key = ?", arrayOf(key)).use { c ->
                if (c.moveToFirst()) Passage(key, c.getString(0), c.getString(1) ?: "", c.getString(2), c.getString(3)) else null
            }
        }
    }

    private fun parseTags(json: String?): List<String> =
        json?.let { runCatching { Json.decodeFromString<List<String>>(it) }.getOrNull() }.orEmpty()
}
