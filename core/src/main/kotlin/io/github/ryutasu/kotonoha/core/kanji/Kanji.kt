package io.github.ryutasu.kotonoha.core.kanji

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

object Kanji {
    /** CJK ideographs (incl. extension A and supplementary planes); not 々 or kana. */
    fun isKanji(codePoint: Int): Boolean =
        codePoint in 0x4E00..0x9FFF || codePoint in 0x3400..0x4DBF || codePoint in 0xF900..0xFAFF || codePoint in 0x20000..0x3FFFF

    /** Distinct kanji of [text] in order of appearance. */
    fun inText(text: String): List<String> =
        text.codePoints().toArray().filter(::isKanji).map { String(Character.toChars(it)) }.distinct()

    /**
     * New-style JLPT level of each kanji (docs/content-pack.md §7): the easiest level (largest number, N5 = 5)
     * among the words whose headword contains it. Iteration order is first appearance in [words].
     */
    fun levels(words: Sequence<Pair<String, Int?>>): Map<String, Int> {
        val out = LinkedHashMap<String, Int>()
        for ((headword, level) in words) {
            if (level == null) continue
            for (k in inText(headword)) out.merge(k, level, ::maxOf)
        }
        return out
    }

    /** SVG path data of each stroke, in stroke order, from a `kanji_strokes.strokes` JSON array. */
    fun strokes(json: String): List<String> =
        (Json.parseToJsonElement(json) as JsonArray).map { (it as JsonObject).getValue("d").jsonPrimitive.content }
}
