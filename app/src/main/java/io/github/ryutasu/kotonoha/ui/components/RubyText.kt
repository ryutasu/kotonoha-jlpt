@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package io.github.ryutasu.kotonoha.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.min
import kotlin.math.roundToInt
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.ryutasu.kotonoha.core.pack.Ruby
import io.github.ryutasu.kotonoha.ui.theme.Kc
import io.github.ryutasu.kotonoha.ui.theme.SerifJp

@Composable
private fun RubyCell(
    ruby: String, text: String, fontSize: TextUnit, bold: Boolean, underline: Boolean, modifier: Modifier, overhangStart: Boolean, overhangEnd: Boolean,
) {
    Layout(
        content = {
            Text(ruby, fontFamily = SerifJp, fontSize = fontSize * 0.5f, color = Kc.Muted, maxLines = 1, softWrap = false)
            Text(
                text, fontFamily = SerifJp, fontSize = fontSize, fontWeight = if (bold) FontWeight.Bold else null, maxLines = 1, softWrap = false,
                textDecoration = if (underline) TextDecoration.Underline else null,
            )
        },
        modifier = modifier,
    ) { (rubyM, baseM), _ ->
        val r = rubyM.measure(Constraints())
        val b = baseM.measure(Constraints())
        val extra = (r.width - b.width).coerceAtLeast(0)
        val half = (fontSize.toPx() / 2).roundToInt() // at most half a base character over each neighbour
        val left = extra / 2
        val right = extra - left
        val padLeft = left - if (overhangStart) min(left, half) else 0
        val padRight = right - if (overhangEnd) min(right, half) else 0
        layout(b.width + padLeft + padRight, r.height + b.height) {
            b.place(padLeft, r.height)
            r.place(padLeft - left, 0)
        }
    }
}

/** Renders `{漢字|かな}` furigana above the base text, `<b>` as a highlighter mark and `<u>` underlined. */
@Composable
fun RubyText(markup: String, modifier: Modifier = Modifier, fontSize: TextUnit = 16.sp) {
    val segments = remember(markup) { Ruby.parse(markup) }
    val plain = remember(markup) { Ruby.strip(markup) }
    FlowRow(
        modifier = modifier.clearAndSetSemantics { contentDescription = plain },
        // Every item ends with base text of the same size, so bottom-aligning puts them on one baseline.
        itemVerticalAlignment = Alignment.Bottom,
    ) {
        segments.forEachIndexed { i, seg ->
            val mark = if (seg.bold) Modifier.background(Kc.Highlight) else Modifier
            if (seg.ruby != null) {
                // Ruby may hang over a neighbour that has no ruby of its own, so long readings don't space out the sentence.
                val bare = { j: Int -> segments.getOrNull(j)?.let { it.ruby == null && it.text.isNotEmpty() } == true }
                RubyCell(seg.ruby!!, seg.text, fontSize, seg.bold, seg.underline, mark, overhangStart = bare(i - 1), overhangEnd = bare(i + 1))
            } else {
                // One item per character so long sentences wrap anywhere, as Japanese text should.
                for (ch in seg.text) {
                    // A full-width item can't share a row, so it ends the line (passages and scripts have line breaks).
                    if (ch == '\n') { Spacer(Modifier.fillMaxWidth().height(4.dp)); continue }
                    Text(
                        ch.toString(),
                        modifier = mark,
                        fontFamily = SerifJp,
                        fontSize = fontSize,
                        fontWeight = if (seg.bold) FontWeight.Bold else null,
                        textDecoration = if (seg.underline) TextDecoration.Underline else null,
                    )
                }
            }
        }
    }
}
