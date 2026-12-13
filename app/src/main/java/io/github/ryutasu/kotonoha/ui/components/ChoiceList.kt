package io.github.ryutasu.kotonoha.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.ryutasu.kotonoha.ui.theme.Kc
import io.github.ryutasu.kotonoha.ui.theme.SerifJp

/**
 * Numbered answer choices. With [reveal], once [picked] the answer is marked 正確 and a wrong pick 不對 and nothing more can be picked;
 * without it (exams) the pick is only highlighted and can be changed.
 */
@Composable
fun ChoiceList(choices: List<String>, answer: Int, picked: Int?, onPick: (Int) -> Unit, reveal: Boolean = true) {
    choices.forEachIndexed { i, choice ->
        val correct = reveal && picked != null && i == answer || !reveal && picked == i
        val wrong = reveal && picked == i && i != answer
        val border = when { correct -> BorderStroke(2.dp, Kc.Leaf); wrong -> BorderStroke(2.dp, Kc.Forget); else -> BorderStroke(1.dp, Kc.Line) }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
                .background(when { correct -> Kc.LeafTint; wrong -> Kc.ForgetBg; else -> Kc.Card })
                .border(border, RoundedCornerShape(10.dp))
                .selectable(selected = picked == i, enabled = !reveal || picked == null, role = Role.RadioButton) { onPick(i) }
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("${i + 1}　$choice", fontFamily = SerifJp, fontSize = 15.sp, modifier = Modifier.weight(1f))
            if (correct && reveal) Text("正確", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Kc.LeafDark)
            if (wrong) Text("不對", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Kc.Forget)
        }
    }
}
