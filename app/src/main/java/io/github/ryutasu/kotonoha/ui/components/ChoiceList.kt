package io.github.ryutasu.kotonoha.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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

/** Numbered answer choices; once [picked], the answer is marked 正確 and a wrong pick 不對, and nothing more can be picked. */
@Composable
fun ChoiceList(choices: List<String>, answer: Int, picked: Int?, onPick: (Int) -> Unit) {
    choices.forEachIndexed { i, choice ->
        val correct = picked != null && i == answer
        val wrong = picked == i && i != answer
        val border = when { correct -> BorderStroke(2.dp, Kc.Leaf); wrong -> BorderStroke(2.dp, Kc.Forget); else -> BorderStroke(1.dp, Kc.Line) }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
                .background(when { correct -> Kc.LeafTint; wrong -> Kc.ForgetBg; else -> Kc.Card })
                .border(border, RoundedCornerShape(10.dp))
                .clickable(enabled = picked == null, role = Role.Button) { onPick(i) }
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("${i + 1}　$choice", fontFamily = SerifJp, fontSize = 15.sp, modifier = Modifier.weight(1f))
            if (correct) Text("正確", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Kc.LeafDark)
            if (wrong) Text("不對", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Kc.Forget)
        }
    }
}
