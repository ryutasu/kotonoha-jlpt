package io.github.ryutasu.kotonoha.core.synonym

/** A synonym note (近義詞辨析, docs/content-pack.md synonym_note); [members] are vocab merge_keys, "表記|" when the reading is unknown. */
data class SynonymNote(
    val packId: String,
    val packTitle: String,
    val key: String,
    val title: String,
    val members: List<String>,
    val explanationJa: String?,
    val explanationZh: String?,
    val examples: List<SynonymExample>,
)

data class SynonymExample(val ja: String, val ruby: String, val zh: String?)

/** One installed vocab entry a member can point to; [level] is its easiest level across packs. */
data class WordRef(val mergeKey: String, val headword: String, val reading: String, val meaningZh: String?, val level: Int?)

/** A member with the words it points to: several for "表記|" when one spelling has more than one reading. */
data class SynonymMember(val key: String, val words: List<WordRef>) {
    val headword: String get() = key.substringBefore("|")
    val reading: String get() = key.substringAfter("|", "")
}

data class SynonymEntry(val note: SynonymNote, val members: List<SynonymMember>) {
    /** The hardest level among the matched members (N1 = 1); null when no member matches an installed word. */
    val level: Int? get() = members.flatMap { it.words }.mapNotNull { it.level }.minOrNull()

    fun contains(mergeKey: String) = note.members.any { Synonyms.matches(it, mergeKey) }

    /** [query] against the title and every member's spelling and reading; katakana and hiragana count as the same. */
    fun matches(query: String): Boolean {
        val q = Synonyms.fold(query.trim())
        if (q.isEmpty()) return true
        val texts = listOf(note.title) + members.flatMap { m -> listOf(m.headword, m.reading) + m.words.flatMap { listOf(it.headword, it.reading) } }
        return texts.any { Synonyms.fold(it).contains(q) }
    }
}

object Synonyms {
    fun matches(member: String, mergeKey: String): Boolean =
        if (member.endsWith("|")) mergeKey.substringBefore("|") == member.dropLast(1) else member == mergeKey

    /** Links every member of [notes] to the installed [words], in note order. */
    fun resolve(notes: List<SynonymNote>, words: List<WordRef>): List<SynonymEntry> {
        val byKey = words.associateBy { it.mergeKey }
        val byHead = words.groupBy { it.mergeKey.substringBefore("|") }
        return notes.map { n ->
            SynonymEntry(n, n.members.map { m -> SynonymMember(m, if (m.endsWith("|")) byHead[m.dropLast(1)].orEmpty() else listOfNotNull(byKey[m])) })
        }
    }

    /** Katakana to hiragana, so a search typed in either finds the other. */
    fun fold(text: String): String = buildString(text.length) { text.forEach { append(if (it in 'ァ'..'ヶ') it - 0x60 else it) } }
}
