package io.github.ryutasu.kotonoha.ui.practice

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.ryutasu.kotonoha.core.pack.Ruby
import io.github.ryutasu.kotonoha.core.practice.LastAttempt
import io.github.ryutasu.kotonoha.core.practice.Passage
import io.github.ryutasu.kotonoha.core.practice.Practice
import io.github.ryutasu.kotonoha.core.practice.PracticeGroup
import io.github.ryutasu.kotonoha.core.practice.Question
import io.github.ryutasu.kotonoha.core.exam.ExamProgress
import io.github.ryutasu.kotonoha.core.exam.Exams
import io.github.ryutasu.kotonoha.core.exam.MockExam
import io.github.ryutasu.kotonoha.data.ExamRepository
import io.github.ryutasu.kotonoha.data.PracticeRepository
import io.github.ryutasu.kotonoha.tts.Pronouncer
import io.github.ryutasu.kotonoha.tts.TtsStatus
import io.github.ryutasu.kotonoha.ui.components.ChoiceList
import io.github.ryutasu.kotonoha.ui.components.Icons
import io.github.ryutasu.kotonoha.ui.components.RubyText
import io.github.ryutasu.kotonoha.ui.components.TopBar
import io.github.ryutasu.kotonoha.ui.theme.Kc
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

data class PracticeRow(val group: PracticeGroup, val answered: Int, val correct: Int, val wrong: Int)

/** [status]: 作答中, 上次 total／max・date, or 未作答. */
data class ExamRow(val exam: MockExam, val status: String)

@HiltViewModel
class PracticeListViewModel @Inject constructor(repo: PracticeRepository, exams: ExamRepository) : ViewModel() {
    val rows: StateFlow<List<PracticeRow>?> = combine(repo.groups, repo.lastAttempts) { groups, last ->
        groups.map { PracticeRow(it, it.answered(last), it.correct(last), it.wrong(last).size) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val exams: StateFlow<List<ExamRow>> = combine(exams.exams, exams.sessions) { list, sessions ->
        list.map { exam ->
            val mine = sessions.filter { it.examId == exam.id }
            val last = mine.filter { it.finishedMillis != null }.maxByOrNull { it.finishedMillis!! }
            val status = when {
                mine.any { it.finishedMillis == null } -> "作答中"
                last != null -> {
                    val score = Exams.score(exam, ExamProgress.decode(last.state).answers)
                    val day = Instant.ofEpochMilli(last.finishedMillis!!).atZone(ZoneId.systemDefault()).toLocalDate()
                    "上次 ${score.total}／${score.maxTotal}・${day.monthValue}/${day.dayOfMonth}"
                }
                else -> "未作答"
            }
            ExamRow(exam, status)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

@Composable
fun PracticeListScreen(
    onBack: () -> Unit,
    onStart: (groupId: String, wrongOnly: Boolean) -> Unit,
    onOpenExam: (examId: String) -> Unit,
    vm: PracticeListViewModel = hiltViewModel(),
) {
    val rows by vm.rows.collectAsStateWithLifecycle()
    val exams by vm.exams.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp)) {
        TopBar("題目練習", onBack)
        if (exams.isNotEmpty()) {
            Text("模擬考", fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp).semantics { heading() })
            Column(Modifier.fillMaxWidth().background(Kc.Card, RoundedCornerShape(16.dp)).border(1.dp, Kc.Line, RoundedCornerShape(16.dp))) {
                exams.forEachIndexed { i, row ->
                    if (i > 0) HorizontalDivider(color = Kc.Divider)
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "開始模擬考") { onOpenExam(row.exam.id) }.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(row.exam.title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text("${row.exam.packTitle}・${row.exam.questions.size} 題・${row.status}", fontSize = 12.sp, color = Kc.Muted)
                        }
                        Text("›", fontSize = 20.sp, color = Kc.Muted)
                    }
                }
            }
        }
        val all = rows ?: return@Column
        if (all.isEmpty() && exams.isEmpty()) {
            Text("已安裝的內容包沒有練習題。匯入含題目的個人內容包後，就會出現在這裡。", fontSize = 14.sp, color = Kc.Muted, modifier = Modifier.padding(top = 16.dp))
        }
        for ((section, inSection) in all.groupBy { it.group.section }) {
            Text(
                Practice.SECTION_NAMES[section] ?: section, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 16.dp, bottom = 8.dp).semantics { heading() },
            )
            Column(Modifier.fillMaxWidth().background(Kc.Card, RoundedCornerShape(16.dp)).border(1.dp, Kc.Line, RoundedCornerShape(16.dp))) {
                inSection.forEachIndexed { i, row ->
                    if (i > 0) HorizontalDivider(color = Kc.Divider)
                    GroupRow(row, onStart)
                }
            }
        }
    }
}

@Composable
private fun GroupRow(row: PracticeRow, onStart: (String, Boolean) -> Unit) {
    val g = row.group
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "開始練習") { onStart(g.id, false) }.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(g.title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            val stats = if (row.answered == 0) "共 ${g.questions.size} 題" else "已做 ${row.answered}／${g.questions.size} 題・答對 ${row.correct} 題"
            Text("${g.packTitle}・$stats", fontSize = 12.sp, color = Kc.Muted)
        }
        if (row.wrong > 0) {
            TextButton(onClick = { onStart(g.id, true) }) { Text("只看答錯 ${row.wrong} 題", color = Kc.Forget, fontSize = 13.sp) }
        } else {
            Text("›", fontSize = 20.sp, color = Kc.Muted, modifier = Modifier.padding(horizontal = 8.dp))
        }
    }
}

sealed interface SessionUi {
    data object Loading : SessionUi
    data class Showing(
        val title: String,
        val question: Question,
        val index: Int,
        val total: Int,
        val passage: Passage?,
        val picked: Int? = null,
        /** Listening only: an audio pack has the recording. */
        val hasAudio: Boolean = false,
        val showScript: Boolean = false,
    ) : SessionUi {
        val isListening get() = question.section == "listening"
    }
    data class Finished(val title: String, val answered: Int, val correct: Int) : SessionUi
}

@HiltViewModel
class PracticeSessionViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val repo: PracticeRepository,
    private val exams: ExamRepository,
    private val pronouncer: Pronouncer,
) : ViewModel() {
    private val _ui = MutableStateFlow<SessionUi>(SessionUi.Loading)
    val ui: StateFlow<SessionUi> = _ui
    val ttsStatus: StateFlow<TtsStatus> = pronouncer.ttsStatus
    private var title = ""
    private var questions: List<Question> = emptyList()
    private val passages = HashMap<String, Passage?>()
    private var answered = 0
    private var correct = 0
    private var shownAt = 0L

    init {
        val groupId: String = checkNotNull(saved["group"])
        val mode = saved.get<String>("mode")
        val wrongOnly = mode == "wrong"
        viewModelScope.launch {
            // "exam": the questions missed in one finished mock-exam sitting, [groupId] being its session id.
            if (mode == "exam") {
                val (exam, wrong) = groupId.toLongOrNull()?.let { exams.wrong(it) } ?: run { _ui.value = SessionUi.Finished("", 0, 0); return@launch }
                title = "${exam.title}・答錯的題"
                questions = wrong
                show(0)
                return@launch
            }
            val group = repo.groups().firstOrNull { it.id == groupId }
            if (group == null) { _ui.value = SessionUi.Finished("", 0, 0); return@launch }
            title = group.title
            val last: Map<Pair<String, String>, LastAttempt> = repo.lastAttempts.first()
            questions = if (wrongOnly) group.wrong(last) else group.questions
            show(if (wrongOnly) 0 else group.resumeAt(last))
        }
    }

    private suspend fun show(index: Int) {
        val q = questions.getOrNull(index) ?: run { _ui.value = SessionUi.Finished(title, answered, correct); return }
        val passage = q.passageKey?.let { key -> passages.getOrPut(key) { repo.passage(q) } }
        val audio = q.section == "listening" && listOfNotNull(q.audioMediaKey, passage?.audioMediaKey).any { repo.hasMedia(it) }
        shownAt = System.currentTimeMillis()
        _ui.value = SessionUi.Showing(title, q, index, questions.size, passage, hasAudio = audio)
    }

    fun pick(i: Int) {
        val s = _ui.value as? SessionUi.Showing ?: return
        if (s.picked != null) return
        _ui.value = s.copy(picked = i)
        answered++
        if (i == s.question.answer) correct++
        viewModelScope.launch { repo.answer(s.question, i, System.currentTimeMillis() - shownAt) }
    }

    fun next() {
        val s = _ui.value as? SessionUi.Showing ?: return
        pronouncer.stop()
        viewModelScope.launch { show(s.index + 1) }
    }

    fun toggleScript() {
        val s = _ui.value as? SessionUi.Showing ?: return
        _ui.value = s.copy(showScript = !s.showScript)
    }

    fun play() {
        val s = _ui.value as? SessionUi.Showing ?: return
        val script = s.passage?.ruby.orEmpty()
        pronouncer.speakScript(listOfNotNull(s.question.audioMediaKey, s.passage?.audioMediaKey), Practice.turns(script))
    }

    override fun onCleared() = pronouncer.stop()
}

@Composable
fun PracticeSessionScreen(onClose: () -> Unit, vm: PracticeSessionViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val tts by vm.ttsStatus.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().background(Kc.Paper).padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp)) {
        when (val s = ui) {
            SessionUi.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Kc.Leaf) }
            is SessionUi.Finished -> {
                TopBar(s.title.ifEmpty { "題目練習" }, onClose, closeLabel = "結束練習")
                Finished(s, onClose)
            }
            is SessionUi.Showing -> {
                TopBar(s.title, onClose, closeLabel = "結束練習") { Text("第 ${s.index + 1}／${s.total} 題", fontSize = 13.sp, color = Kc.Muted) }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (s.isListening) Listening(s, tts, vm::play, vm::toggleScript)
                    else s.passage?.let { PassageCard(it, showZh = s.picked != null) }
                    QuestionCard(s, vm::pick)
                }
                if (s.picked != null) {
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = vm::next, colors = ButtonDefaults.buttonColors(containerColor = Kc.Leaf), shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) { Text(if (s.index + 1 < s.total) "下一題" else "看結果", fontSize = 16.sp) }
                }
            }
        }
    }
}

@Composable
internal fun PassageCard(p: Passage, showZh: Boolean) {
    Column(
        Modifier.fillMaxWidth().background(Kc.Card, RoundedCornerShape(16.dp)).border(1.dp, Kc.Line, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        p.title?.let { Text(it, fontSize = 13.sp, color = Kc.Muted) }
        RubyText(p.ruby, fontSize = 16.sp)
        if (showZh) p.zh?.let { HorizontalDivider(color = Kc.Divider); Text(it, fontSize = 13.sp, color = Kc.Muted, lineHeight = 21.sp) }
    }
}

@Composable
private fun Listening(s: SessionUi.Showing, tts: TtsStatus, onPlay: () -> Unit, onToggleScript: () -> Unit) {
    val passage = s.passage
    val canPlay = s.hasAudio || tts == TtsStatus.Ready
    Column(
        Modifier.fillMaxWidth().background(Kc.Card, RoundedCornerShape(16.dp)).border(1.dp, Kc.Line, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        passage?.title?.let { Text("音軌 $it", fontSize = 13.sp, color = Kc.Muted) }
        if (passage != null && canPlay) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onPlay, colors = ButtonDefaults.buttonColors(containerColor = Kc.Leaf), shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Play, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (s.hasAudio) "播放音檔" else "朗讀腳本")
                }
                if (!s.hasAudio) Text("手機語音朗讀，非原音檔", fontSize = 12.sp, color = Kc.Muted, modifier = Modifier.padding(start = 12.dp))
            }
        } else if (passage != null) {
            Text("沒有音檔，手機也沒有日語語音，請看腳本作答。", fontSize = 13.sp, color = Kc.Muted)
        }
        if (passage != null) {
            val visible = s.showScript || s.picked != null || !canPlay
            if (s.picked == null && canPlay) {
                OutlinedButton(onClick = onToggleScript, shape = RoundedCornerShape(12.dp)) {
                    Text(if (s.showScript) "隱藏腳本" else "顯示腳本", color = Kc.Leaf)
                }
            }
            if (visible) {
                HorizontalDivider(color = Kc.Divider)
                RubyText(passage.ruby, fontSize = 15.sp)
            }
        }
    }
}

@Composable
private fun QuestionCard(s: SessionUi.Showing, onPick: (Int) -> Unit) {
    val q = s.question
    Column(
        Modifier.fillMaxWidth().background(Kc.Card, RoundedCornerShape(16.dp)).border(1.dp, Kc.Line, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (q.stem.isNotBlank()) RubyText(q.stem, fontSize = 16.sp)
        ChoiceList(q.choices.map(Ruby::strip), q.answer, s.picked, onPick)
        if (s.picked != null) {
            listOfNotNull(q.explanationZh, q.explanationJa).filter { it.isNotBlank() }.forEach {
                Box(Modifier.fillMaxWidth().background(Kc.LeafTint, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 8.dp)) {
                    RubyText(it, fontSize = 14.sp)
                }
            }
            q.examRef?.let { Text("出處：${q.packTitle} $it", fontSize = 12.sp, color = Kc.Muted) }
        }
    }
}

@Composable
private fun Finished(s: SessionUi.Finished, onClose: () -> Unit) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Leaf, contentDescription = null, tint = Kc.Leaf, modifier = Modifier.size(56.dp))
        Text(if (s.answered > 0) "練習完成" else "沒有要練習的題目", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp))
        if (s.answered > 0) {
            Text("這次答對 ${s.correct}／${s.answered} 題。", fontSize = 14.sp, color = Kc.Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
        }
        Button(
            onClick = onClose, colors = ButtonDefaults.buttonColors(containerColor = Kc.Leaf), shape = RoundedCornerShape(12.dp),
            modifier = Modifier.padding(top = 24.dp).height(48.dp),
        ) { Text("回到練習清單") }
    }
}
