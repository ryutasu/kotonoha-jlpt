@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package io.github.ryutasu.kotonoha.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.ryutasu.kotonoha.core.pack.Ruby
import io.github.ryutasu.kotonoha.ui.theme.Kc
import io.github.ryutasu.kotonoha.ui.theme.SerifJp

/** Renders `{漢字|かな}` furigana above the base text and `<b>` as a highlighter mark. */
@Composable
fun RubyText(markup: String, modifier: Modifier = Modifier, fontSize: TextUnit = 16.sp) {
    val segments = remember(markup) { Ruby.parse(markup) }
    val plain = remember(markup) { Ruby.strip(markup) }
    FlowRow(
        modifier = modifier.clearAndSetSemantics { contentDescription = plain },
        verticalArrangement = Arrangement.Bottom,
    ) {
        for (seg in segments) {
            val mark = if (seg.bold) Modifier.background(Kc.Highlight) else Modifier
            if (seg.ruby != null) {
                Column(mark, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(seg.ruby!!, fontFamily = SerifJp, fontSize = fontSize * 0.5f, color = Kc.Muted)
                    Text(seg.text, fontFamily = SerifJp, fontSize = fontSize, fontWeight = if (seg.bold) FontWeight.Bold else null)
                }
            } else {
                // One item per character so long sentences wrap anywhere, as Japanese text should.
                for (ch in seg.text) {
                    Text(
                        ch.toString(),
                        modifier = mark.padding(top = 0.dp),
                        fontFamily = SerifJp,
                        fontSize = fontSize,
                        fontWeight = if (seg.bold) FontWeight.Bold else null,
                    )
                }
            }
        }
    }
}
