@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package io.github.ryutasu.kotonoha.ui.review

import android.content.Intent
import android.speech.tts.TextToSpeech
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ryutasu.kotonoha.core.fsrs.Rating
import io.github.ryutasu.kotonoha.core.kanji.Kanji
import io.github.ryutasu.kotonoha.core.vocab.VocabCard
import io.github.ryutasu.kotonoha.core.vocab.VocabExample
import io.github.ryutasu.kotonoha.tts.TtsStatus
import io.github.ryutasu.kotonoha.ui.components.Icons
import io.github.ryutasu.kotonoha.ui.components.RubyText
import io.github.ryutasu.kotonoha.ui.theme.Kc
import io.github.ryutasu.kotonoha.ui.theme.SerifJp

@Composable
fun ReviewScreen(
    onClose: () -> Unit,
    onOpenKanji: (String) -> Unit,
    onOpenSynonym: (packId: String, key: String) -> Unit,
    vm: ReviewViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val tts by vm.ttsStatus.collectAsStateWithLifecycle()
    val canSpeak by vm.canSpeak.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().background(Kc.Paper).padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) { Icon(Icons.Close, contentDescription = "結束複習", tint = Kc.Ink) }
            Spacer(Modifier.width(8.dp))
            val done = (ui as? ReviewUi.Showing)?.done ?: (ui as? ReviewUi.Finished)?.done ?: 0
            Text("已完成 $done 張", fontSize = 13.sp, color = Kc.Muted)
        }
        Spacer(Modifier.height(12.dp))
        when (val s = ui) {
            ReviewUi.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Kc.Leaf) }
            is ReviewUi.Finished -> Finished(s.done, onClose)
            is ReviewUi.Showing -> {
                CardFace(s, tts, canSpeak, onSpeak = vm::speak, onSpeakExample = vm::speakExample, onOpenKanji = onOpenKanji, onOpenSynonym = onOpenSynonym, onReveal = vm::reveal, modifier = Modifier.weight(1f))
                Spacer(Modifier.height(16.dp))
                if (s.revealed) RatingButtons(s.intervals, onAnswer = vm::answer)
                else Button(
                    onClick = vm::reveal,
                    modifier = Modifier.fillMaxWidth().height(64.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Kc.Leaf),
                ) { Text("顯示答案", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun CardFace(
    s: ReviewUi.Showing,
    tts: TtsStatus,
    canSpeak: Boolean,
    onSpeak: () -> Unit,
    onSpeakExample: (String, VocabExample) -> Unit,
    onOpenKanji: (String) -> Unit,
    onOpenSynonym: (String, String) -> Unit,
    onReveal: () -> Unit,
    modifier: Modifier,
) {
    val card = s.card
    Column(
        modifier
            .fillMaxWidth()
            .background(Kc.Card, RoundedCornerShape(20.dp))
            .border(1.dp, Kc.Line, RoundedCornerShape(20.dp))
            .clickable(enabled = !s.revealed, role = Role.Button, onClickLabel = "顯示答案", onClick = onReveal)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (s.isNew) Chip("新單字", strong = true)
            card.level?.let { Chip("N$it", strong = !s.isNew) }
            card.sections.firstOrNull()?.senses?.firstOrNull()?.pos?.let { Chip(it) }
            card.tags.take(3).forEach { Chip(it) }
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (s.revealed) {
                Text(card.reading + pitchMark(card.pitch), fontSize = 16.sp, color = Kc.Muted)
            }
            Text(
                card.headword,
                fontFamily = SerifJp,
                fontWeight = FontWeight.Bold,
                fontSize = if (card.headword.length > 5) 44.sp else 64.sp,
                letterSpacing = 4.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            if (s.revealed) SpeakButton(tts, canSpeak, onSpeak)
            if (s.revealed) KanjiLinks(card.headword, onOpenKanji)
            if (s.revealed) s.synonyms.forEach { e ->
                Text(
                    "近義詞辨析：${e.note.title} ›", fontSize = 14.sp, color = Kc.LeafDark, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 10.dp).clip(RoundedCornerShape(10.dp)).background(Kc.LeafTint)
                        .clickable(role = Role.Button, onClickLabel = "查看近義詞辨析") { onOpenSynonym(e.note.packId, e.note.key) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
        AnimatedVisibility(s.revealed, enter = fadeIn()) { Answer(card, if (canSpeak) onSpeakExample else null) }
        if (!s.revealed) {
            Text("先在心裡想讀音和意思，再點一下卡片", fontSize = 13.sp, color = Kc.Muted, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun Answer(card: VocabCard, onSpeakExample: ((String, VocabExample) -> Unit)?) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        card.sections.forEachIndexed { i, section ->
            Column(
                Modifier.fillMaxWidth().padding(top = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (i > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Book, contentDescription = null, tint = Kc.Muted, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("也收錄於：${section.packTitle}", fontSize = 12.sp, color = Kc.Muted)
                    }
                }
                section.senses.forEachIndexed { j, sense ->
                    val number = if (section.senses.size > 1) "${j + 1}. " else ""
                    if (sense.meanings.isNotEmpty()) {
                        Text(number + sense.meanings.joinToString("、"), fontSize = if (i == 0) 20.sp else 16.sp, fontWeight = FontWeight.Bold)
                    } else {
                        sense.noteJa?.takeIf { it.isNotBlank() }?.let { RubyText(number + it, fontSize = 15.sp) }
                    }
                    val detail = listOfNotNull(sense.pos?.takeIf { section.senses.size > 1 }, sense.origin?.let { "源自 $it" })
                    if (detail.isNotEmpty()) Text(detail.joinToString("　"), fontSize = 13.sp, color = Kc.Muted)
                    sense.examples.filter { it.kind == "example" }.take(2).forEach { ex ->
                        val play = onSpeakExample?.let { f -> Modifier.clickable(role = Role.Button, onClickLabel = "播放例句") { f(sense.vocabKey, ex) } } ?: Modifier
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Kc.Paper).then(play)
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                RubyText(ex.ruby)
                                ex.zh?.let { Text(it, fontSize = 13.sp, color = Kc.Muted, modifier = Modifier.padding(top = 2.dp)) }
                            }
                            if (onSpeakExample != null) {
                                Icon(Icons.Speaker, contentDescription = null, tint = Kc.Muted, modifier = Modifier.padding(start = 8.dp, top = 4.dp).size(16.dp))
                            }
                        }
                    }
                    val related = sense.examples.filter { it.kind == "related" }.joinToString("・") { it.ja }
                    val antonyms = sense.examples.filter { it.kind == "antonym" }.joinToString("・") { it.ja }
                    if (related.isNotEmpty() || antonyms.isNotEmpty()) {
                        Text(
                            buildString {
                                if (related.isNotEmpty()) append("關聯　$related")
                                if (antonyms.isNotEmpty()) { if (isNotEmpty()) append("\n"); append("反義　$antonyms") }
                            },
                            fontSize = 13.sp, color = Kc.Subtle, lineHeight = 21.sp,
                        )
                    }
                }
            }
        }
    }
}

/** The kanji of the headword, each opening its kanji page. */
@Composable
private fun KanjiLinks(headword: String, onOpenKanji: (String) -> Unit) {
    val kanji = remember(headword) { Kanji.inText(headword) }
    if (kanji.isEmpty()) return
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        kanji.forEach { k ->
            Text(
                k,
                fontFamily = SerifJp,
                fontSize = 20.sp,
                color = Kc.LeafDark,
                textAlign = TextAlign.Center,
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(Kc.LeafTint)
                    .clickable(role = Role.Button, onClickLabel = "查看漢字「$k」") { onOpenKanji(k) }
                    .wrapContentHeight(),
            )
        }
    }
}

@Composable
private fun SpeakButton(tts: TtsStatus, canSpeak: Boolean, onSpeak: () -> Unit) {
    val context = LocalContext.current
    when {
        canSpeak -> OutlinedButton(
            onClick = onSpeak,
            modifier = Modifier.padding(top = 8.dp).size(48.dp),
            shape = CircleShape,
            border = BorderStroke(1.dp, Kc.Line),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            colors = ButtonDefaults.outlinedButtonColors(containerColor = Kc.Paper, contentColor = Kc.Leaf),
        ) { Icon(Icons.Speaker, contentDescription = "播放發音", modifier = Modifier.size(20.dp)) }
        tts == TtsStatus.MissingJapanese -> TextButton(onClick = {
            runCatching { context.startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)) }
        }) { Text("安裝日語語音以播放發音", color = Kc.Leaf, fontSize = 13.sp) }
        else -> Unit
    }
}

/** Four FSRS ratings with their next intervals; [suggested] is the filled button. */
@Composable
internal fun RatingButtons(intervals: Map<Rating, String>, suggested: Rating = Rating.Good, onAnswer: (Rating) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((rating, label) in listOf(Rating.Again to "忘記", Rating.Hard to "困難", Rating.Good to "記得", Rating.Easy to "簡單")) {
            val (bg, fg, line) = when {
                rating == suggested -> Triple(if (rating == Rating.Again) Kc.Forget else Kc.Leaf, Color.White, null)
                rating == Rating.Again -> Triple(Kc.ForgetBg, Kc.Forget, Kc.ForgetLine)
                else -> Triple(Kc.Card, Kc.Ink, Kc.Line)
            }
            RatingButton(label, intervals[rating], bg, fg, line, Modifier.weight(1f)) { onAnswer(rating) }
        }
    }
}

@Composable
private fun RatingButton(label: String, interval: String?, bg: Color, fg: Color, line: Color?, modifier: Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = modifier.height(64.dp),
        shape = RoundedCornerShape(14.dp),
        border = line?.let { BorderStroke(1.dp, it) },
        contentPadding = androidx.compose.foundation.layout.PaddingValues(4.dp),
        colors = ButtonDefaults.buttonColors(containerColor = bg, contentColor = fg),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            interval?.let { Text(it, fontSize = 12.sp) }
        }
    }
}

@Composable
private fun Chip(text: String, strong: Boolean = false) {
    Text(
        text,
        fontSize = 12.sp,
        fontWeight = if (strong) FontWeight.Medium else null,
        color = if (strong) Kc.LeafDark else Kc.Subtle,
        modifier = Modifier.background(if (strong) Kc.LeafTint else Kc.Chip, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
private fun Finished(done: Int, onClose: () -> Unit) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Leaf, contentDescription = null, tint = Kc.Leaf, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(16.dp))
        Text(if (done > 0) "今天的份完成了" else "現在沒有要複習的單字", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(if (done > 0) "這次複習了 $done 張，明天見。" else "新單字已達今日上限，或還沒有選擇學習級數。", fontSize = 14.sp, color = Kc.Muted, modifier = Modifier.padding(top = 6.dp), textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        Button(onClick = onClose, colors = ButtonDefaults.buttonColors(containerColor = Kc.Leaf), shape = RoundedCornerShape(12.dp), modifier = Modifier.height(48.dp)) {
            Text("回到今日")
        }
    }
}

/** Pitch accent nucleus shown as circled digits like the design (⓪①②…). */
private fun pitchMark(pitch: String?): String =
    pitch?.split(',')?.mapNotNull { it.trim().toIntOrNull() }?.takeIf { it.isNotEmpty() }
        ?.joinToString("", prefix = " ") { n -> if (n == 0) "⓪" else if (n in 1..20) (0x2460 + n - 1).toChar().toString() else "[$n]" }
        .orEmpty()
