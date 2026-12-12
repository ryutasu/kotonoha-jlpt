package io.github.ryutasu.kotonoha.core.vocab

import io.github.ryutasu.kotonoha.core.pack.PackKind

/** [ord] is the row's position within its vocab entry; audio packs key example clips by it (§4.7.1). */
data class VocabExample(val kind: String, val ja: String, val ruby: String, val zh: String?, val ord: Int = 0)

/** One `vocab` row of one pack, with its examples (docs/content-pack.md §4.3–4.4). */
data class VocabRow(
    val packId: String,
    val packTitle: String,
    val packKind: PackKind,
    val vocabKey: String,
    val mergeKey: String,
    val level: Int?,
    val sortKey: Double?,
    val headword: String,
    val reading: String,
    val pitch: String?,
    val pos: String?,
    val meaningZh: String,
    val tags: List<String>,
    val examples: List<VocabExample>,
    /** Loanword origin, e.g. "camera" (schema 1.1). */
    val origin: String? = null,
    /** Japanese notes; shown when a pack has no Chinese meaning (meaning_zh may be NULL in personal packs). */
    val noteJa: String? = null,
)

data class Sense(
    val vocabKey: String,
    val pos: String?,
    val origin: String?,
    val meanings: List<String>,
    val noteJa: String?,
    val examples: List<VocabExample>,
)

data class SourceSection(val packId: String, val packTitle: String, val senses: List<Sense>)

/** All rows sharing a merge_key shown as one card with senses grouped by pack (§4.3.1). */
data class VocabCard(
    val mergeKey: String,
    val headword: String,
    val reading: String,
    val pitch: String?,
    val level: Int?,
    val tags: List<String>,
    val sections: List<SourceSection>,
) {
    /** Titles of the non-primary packs, for「也收錄於」. */
    val alsoIn: List<String> get() = sections.drop(1).map { it.packTitle }

    companion object {
        fun assemble(rows: List<VocabRow>): VocabCard {
            require(rows.isNotEmpty()) { "no rows" }
            val sections = rows
                .groupBy { it.packId }
                .values
                .sortedWith(
                    compareBy(
                        { packRows -> packRows.none { it.meaningZh.isNotBlank() } },
                        { it.first().packKind != PackKind.Public },
                        { it.first().packId },
                    ),
                )
                .map { packRows ->
                    SourceSection(
                        packId = packRows.first().packId,
                        packTitle = packRows.first().packTitle,
                        senses = packRows
                            .sortedWith(compareBy(nullsLast()) { it.sortKey })
                            .map { r ->
                                Sense(r.vocabKey, r.pos, r.origin, r.meaningZh.split('；').map { it.trim() }.filter { it.isNotEmpty() }, r.noteJa, r.examples)
                            },
                    )
                }
            val primary = rows.first { it.packId == sections.first().packId }
            return VocabCard(
                mergeKey = primary.mergeKey,
                headword = primary.headword,
                reading = primary.reading,
                pitch = primary.pitch,
                level = rows.mapNotNull { it.level }.maxOrNull(),
                tags = rows.flatMap { it.tags }.distinct(),
                sections = sections,
            )
        }
    }
}
