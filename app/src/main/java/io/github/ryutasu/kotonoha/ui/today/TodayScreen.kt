package io.github.ryutasu.kotonoha.ui.today

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.ryutasu.kotonoha.data.ExamRepository
import io.github.ryutasu.kotonoha.data.PracticeRepository
import io.github.ryutasu.kotonoha.data.StudyRepository
import io.github.ryutasu.kotonoha.data.SynonymRepository
import io.github.ryutasu.kotonoha.data.TodaySummary
import io.github.ryutasu.kotonoha.ui.components.Icons
import io.github.ryutasu.kotonoha.ui.theme.Kc
import io.github.ryutasu.kotonoha.ui.theme.SerifJp
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt

@HiltViewModel
class TodayViewModel @Inject constructor(repo: StudyRepository, practice: PracticeRepository, exams: ExamRepository, synonyms: SynonymRepository) : ViewModel() {
    val summary: StateFlow<TodaySummary?> = repo.today().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val hasPractice: StateFlow<Boolean> = combine(practice.groups, exams.exams) { g, e -> g.isNotEmpty() || e.isNotEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    val hasSynonyms: StateFlow<Boolean> = synonyms.entries.map { it.isNotEmpty() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
}

@Composable
fun TodayScreen(
    onStartReview: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenKanjiList: () -> Unit,
    onStartGrammar: () -> Unit,
    onOpenGrammarList: () -> Unit,
    onOpenPractice: () -> Unit,
    onOpenSynonyms: () -> Unit,
    vm: TodayViewModel = hiltViewModel(),
) {
    val s by vm.summary.collectAsStateWithLifecycle()
    val hasPractice by vm.hasPractice.collectAsStateWithLifecycle()
    val hasSynonyms by vm.hasSynonyms.collectAsStateWithLifecycle()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        val summary = s ?: return@Column
        Header(summary)
        ExamBanner(summary)
        if (!summary.hasPacks) {
            EmptyState(onOpenLibrary)
            return@Column
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
            Text("今日任務", style = androidx.compose.material3.MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            // Rough seconds per item: a word review 8, a new word 20, a grammar review 20, a new pattern 60 (reading its card).
            val seconds = summary.dueToday * 8 + summary.newToday * 20 + summary.grammarDue * 20 + summary.grammarNew * 60
            val minutes = (seconds / 60.0).roundToInt()
            Text("約 $minutes 分鐘", fontSize = 13.sp, color = Kc.Muted)
        }
        TaskList(summary, onStartReview, onStartGrammar)
        Stats(summary)
        LinkRow("漢", "漢字一覽", "學習級數的漢字：讀音、筆順與例詞", onOpenKanjiList)
        LinkRow("文", "文法一覽", "學習級數的句型：意思、接續與例句", onOpenGrammarList)
        if (hasPractice) LinkRow("題", "題目練習", "文字語彙、文法、讀解、聽解的練習題", onOpenPractice)
        if (hasSynonyms) LinkRow("辨", "近義詞辨析", "意思相近的字詞怎麼分", onOpenSynonyms)
    }
}

@Composable
private fun Header(s: TodaySummary) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column {
            val dow = s.today.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.TRADITIONAL_CHINESE).removePrefix("週")
            Text("${s.today.format(DateTimeFormatter.ofPattern("M月d日"))}（$dow）", fontSize = 13.sp, color = Kc.Muted)
            Text("言の葉", fontFamily = SerifJp, fontWeight = FontWeight.Bold, fontSize = 26.sp, modifier = Modifier.semantics { heading() })
        }
        Surface(shape = RoundedCornerShape(999.dp), color = Kc.Card, border = BorderStroke(1.dp, Kc.Line)) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Leaf, contentDescription = null, tint = Kc.Leaf, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (s.streak > 0) "連續 ${s.streak} 天" else "今天開始", fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun ExamBanner(s: TodaySummary) {
    Row(
        Modifier.fillMaxWidth().background(Kc.Leaf, RoundedCornerShape(16.dp)).padding(horizontal = 20.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "目標 JLPT N${s.targetLevel}，${s.examDate.format(DateTimeFormatter.ofPattern("yyyy年M月d日"))}",
                fontSize = 13.sp, color = Kc.Paper.copy(alpha = 0.85f),
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Text("已學單字 ", fontSize = 15.sp, color = Kc.Paper)
                Text("${s.learned}", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Kc.Paper)
                Text(" / ${s.available}", fontSize = 15.sp, color = Kc.Paper)
            }
            Text(
                s.retention30d?.let { "近 30 天記憶保持率 ${(it * 100).roundToInt()}%" } ?: "複習 20 次後顯示記憶保持率",
                fontSize = 12.sp, color = Kc.Paper.copy(alpha = 0.85f),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${s.daysToExam}", fontFamily = SerifJp, fontWeight = FontWeight.Bold, fontSize = 40.sp, color = Kc.Paper, lineHeight = 40.sp)
            Text("天後考試", fontSize = 12.sp, color = Kc.Paper.copy(alpha = 0.85f))
        }
    }
}

@Composable
private fun TaskList(s: TodaySummary, onStartReview: () -> Unit, onStartGrammar: () -> Unit) {
    val reviewDone = s.dueToday == 0 && s.reviewsToday > 0
    val newDone = s.newToday == 0 && s.newIntroducedToday > 0
    Column(Modifier.fillMaxWidth().background(Kc.Card, RoundedCornerShape(16.dp)).border(1.dp, Kc.Line, RoundedCornerShape(16.dp))) {
        TaskRow(
            done = reviewDone,
            title = if (reviewDone) "複習完成" else "複習單字 ${s.dueToday} 張",
            subtitle = "FSRS 依記憶狀態排程",
            action = if (s.dueToday > 0) onStartReview else null,
        )
        HorizontalDivider(color = Kc.Divider)
        TaskRow(
            done = newDone,
            title = if (newDone) "新單字完成（${s.newIntroducedToday} 個）" else "新單字 ${s.newToday} 個",
            subtitle = if (s.newToday == 0 && !newDone) "目前級數的單字都學過了，可在「我的」加選級數" else "今天已學 ${s.newIntroducedToday} 個",
            action = if (s.newToday > 0) onStartReview else null,
        )
        if (s.grammarDue + s.grammarNew + s.grammarIntroducedToday > 0) {
            HorizontalDivider(color = Kc.Divider)
            val grammarDone = s.grammarDue + s.grammarNew == 0
            TaskRow(
                done = grammarDone,
                title = if (grammarDone) "文法完成（${s.grammarIntroducedToday} 條新句型）" else "文法 ${s.grammarDue + s.grammarNew} 條",
                subtitle = "新句型 ${s.grammarNew} 條・複習 ${s.grammarDue} 條",
                action = if (!grammarDone) onStartGrammar else null,
            )
        }
    }
    if (s.dueToday + s.newToday > 0) {
        Button(
            onClick = onStartReview,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Kc.Leaf),
        ) { Text("開始今天的學習", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun LinkRow(mark: String, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Kc.Card).border(1.dp, Kc.Line, RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(mark, fontFamily = SerifJp, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = Kc.Leaf)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, fontSize = 12.sp, color = Kc.Muted)
        }
        Text("›", fontSize = 20.sp, color = Kc.Muted)
    }
}

@Composable
private fun TaskRow(done: Boolean, title: String, subtitle: String, action: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(28.dp).then(
                if (done) Modifier.background(Kc.Leaf, CircleShape) else Modifier.border(2.dp, Kc.Leaf, CircleShape),
            ),
            contentAlignment = Alignment.Center,
        ) {
            if (done) Icon(Icons.Check, contentDescription = "已完成", tint = Color.White, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = if (done) Kc.Muted else Kc.Ink,
                textDecoration = if (done) TextDecoration.LineThrough else null,
            )
            Text(subtitle, fontSize = 12.sp, color = Kc.Muted)
        }
        if (action != null) TextButton(onClick = action) { Text("開始", color = Kc.Leaf, fontWeight = FontWeight.Medium) }
    }
}

@Composable
private fun Stats(s: TodaySummary) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatTile("${s.reviewsToday}", "今日複習", Modifier.weight(1f))
        StatTile("${s.learned}", "已學單字", Modifier.weight(1f))
        StatTile(if (s.available > 0) "${(s.learned * 100 / s.available)}%" else "–", "級數進度", Modifier.weight(1f))
    }
}

@Composable
private fun StatTile(value: String, label: String, modifier: Modifier) {
    Column(
        modifier.background(Kc.Card, RoundedCornerShape(12.dp)).border(1.dp, Kc.Line, RoundedCornerShape(12.dp)).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(label, fontSize = 12.sp, color = Kc.Muted)
    }
}

@Composable
private fun EmptyState(onOpenLibrary: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Kc.Card, RoundedCornerShape(16.dp)).border(1.dp, Kc.Line, RoundedCornerShape(16.dp)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("還沒有單字可以學", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("先到書庫下載公開內容包，或匯入你自己的內容包（.kpack）。", fontSize = 14.sp, color = Kc.Subtle)
        Button(
            onClick = onOpenLibrary,
            modifier = Modifier.heightIn(min = 48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Kc.Leaf),
            shape = RoundedCornerShape(12.dp),
        ) { Text("前往書庫") }
    }
}
