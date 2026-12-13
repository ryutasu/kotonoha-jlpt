@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package io.github.ryutasu.kotonoha.ui.exam

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.ryutasu.kotonoha.core.exam.ExamProgress
import io.github.ryutasu.kotonoha.core.exam.ExamScore
import io.github.ryutasu.kotonoha.core.exam.Exams
import io.github.ryutasu.kotonoha.core.exam.MockExam
import io.github.ryutasu.kotonoha.core.exam.SectionScore
import io.github.ryutasu.kotonoha.core.exam.Weakness
import io.github.ryutasu.kotonoha.core.pack.Ruby
import io.github.ryutasu.kotonoha.core.practice.Passage
import io.github.ryutasu.kotonoha.core.practice.Practice
import io.github.ryutasu.kotonoha.core.practice.Question
import io.github.ryutasu.kotonoha.data.ExamRepository
import io.github.ryutasu.kotonoha.data.PracticeRepository
import io.github.ryutasu.kotonoha.tts.Pronouncer
import io.github.ryutasu.kotonoha.tts.TtsStatus
import io.github.ryutasu.kotonoha.ui.components.ChoiceList
import io.github.ryutasu.kotonoha.ui.components.Icons
import io.github.ryutasu.kotonoha.ui.components.RubyText
import io.github.ryutasu.kotonoha.ui.components.TopBar
import io.github.ryutasu.kotonoha.ui.practice.PassageCard
import io.github.ryutasu.kotonoha.ui.theme.Kc
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface ExamUi {
    data object Loading : ExamUi
    data object Missing : ExamUi

    /** Before a sitting starts (or between sittings): the clock is stopped. */
    data class Intro(val exam: MockExam, val progress: ExamProgress, val lastResult: Long? = null) : ExamUi

    data class Running(
        val exam: MockExam,
        val progress: ExamProgress,
        val paused: Boolean = false,
        val showGrid: Boolean = false,
        val passage: Passage? = null,
        val hasAudio: Boolean = false,
        val timeUp: Boolean = false,
    ) : ExamUi {
        val questions: List<Question> get() = exam.sitting(progress.sitting)
        val question: Question get() = questions[progress.index.coerceIn(0, questions.lastIndex)]
        val limitMillis: Long get() = exam.spec.sittings[progress.sitting].minutes * 60_000L
        val elapsed: Long get() = progress.elapsed(progress.sitting)
    }

    data class Done(
        val exam: MockExam,
        val sessionId: Long,
        val answers: Map<String, Int>,
        val score: ExamScore,
        val previous: ExamScore?,
        val weaknesses: List<Weakness>,
        val overtime: List<Pair<String, Long>>,
    ) : ExamUi
}

@HiltViewModel
class ExamViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val repo: ExamRepository,
    private val practice: PracticeRepository,
    private val pronouncer: Pronouncer,
) : ViewModel() {
    private val examId: String = checkNotNull(saved["exam"])
    private val _ui = MutableStateFlow<ExamUi>(ExamUi.Loading)
    val ui: StateFlow<ExamUi> = _ui
    val ttsStatus: StateFlow<TtsStatus> = pronouncer.ttsStatus
    private var sessionId = 0L
    private var clock: Job? = null
    private val alerted = HashSet<Int>()

    init {
        viewModelScope.launch {
            val exam = repo.exam(examId) ?: run { _ui.value = ExamUi.Missing; return@launch }
            val open = repo.open(examId)
            sessionId = open?.first ?: 0L
            val progress = open?.second ?: ExamProgress()
            // A sitting interrupted by closing the app resumes paused, so no time passes unseen.
            if (progress.inSitting) show(exam, progress, paused = true)
            else _ui.value = ExamUi.Intro(exam, skipEmpty(exam, progress), lastResult = if (open == null) repo.finished(examId).firstOrNull()?.first else null)
        }
    }

    fun startSitting() {
        val s = _ui.value as? ExamUi.Intro ?: return
        val progress = s.progress.copy(inSitting = true, index = 0)
        viewModelScope.launch {
            if (sessionId == 0L) sessionId = repo.start(examId, progress)
            show(s.exam, progress, paused = false)
        }
    }

    fun showResult(id: Long) {
        val s = _ui.value as? ExamUi.Intro ?: return
        viewModelScope.launch {
            val progress = repo.finished(examId).firstOrNull { it.first == id }?.second ?: return@launch
            _ui.value = done(s.exam, id, progress)
        }
    }

    private fun show(exam: MockExam, progress: ExamProgress, paused: Boolean) {
        viewModelScope.launch {
            val base = ExamUi.Running(exam, progress, paused = paused)
            val q = base.question
            val passage = practice.passage(q)
            val audio = q.section == "listening" && listOfNotNull(q.audioMediaKey, passage?.audioMediaKey).any { practice.hasMedia(it) }
            _ui.value = base.copy(passage = passage, hasAudio = audio)
            save()
            if (!paused) runClock()
        }
    }

    private fun runClock() {
        clock?.cancel()
        clock = viewModelScope.launch {
            var last = System.currentTimeMillis()
            var sinceSave = 0L
            while (isActive) {
                delay(1_000)
                val now = System.currentTimeMillis()
                val s = _ui.value as? ExamUi.Running ?: break
                if (s.paused) break
                val elapsed = s.elapsed + (now - last)
                last = now
                val sitting = s.progress.sitting
                val timeUp = elapsed >= s.limitMillis && alerted.add(sitting)
                _ui.value = s.copy(progress = s.progress.withElapsed(sitting, elapsed), timeUp = s.timeUp || timeUp)
                sinceSave += 1_000
                if (sinceSave >= 10_000) { sinceSave = 0; save() }
            }
        }
    }

    private fun save() {
        if (sessionId == 0L) return
        val p = when (val s = _ui.value) { is ExamUi.Running -> s.progress; is ExamUi.Intro -> s.progress; else -> return }
        viewModelScope.launch { repo.save(sessionId, p) }
    }

    private fun update(block: (ExamUi.Running) -> ExamUi.Running) {
        val s = _ui.value as? ExamUi.Running ?: return
        _ui.value = block(s)
    }

    fun pick(i: Int) = update { s -> s.copy(progress = s.progress.copy(answers = s.progress.answers + (s.question.key to i))) }.also { save() }

    fun toggleMark() = update { s ->
        val k = s.question.key
        s.copy(progress = s.progress.copy(marked = if (k in s.progress.marked) s.progress.marked - k else s.progress.marked + k))
    }

    fun go(index: Int) {
        val s = _ui.value as? ExamUi.Running ?: return
        if (index !in s.questions.indices) return
        pronouncer.stop()
        viewModelScope.launch {
            val next = s.copy(progress = s.progress.copy(index = index), showGrid = false)
            val q = next.question
            val passage = practice.passage(q)
            val audio = q.section == "listening" && listOfNotNull(q.audioMediaKey, passage?.audioMediaKey).any { practice.hasMedia(it) }
            _ui.value = (_ui.value as? ExamUi.Running ?: return@launch).copy(progress = next.progress, showGrid = false, passage = passage, hasAudio = audio)
            save()
        }
    }

    fun toggleGrid() = update { it.copy(showGrid = !it.showGrid) }

    fun dismissTimeUp() = update { it.copy(timeUp = false) }

    fun pause() {
        val s = _ui.value as? ExamUi.Running ?: return
        if (s.paused) return
        clock?.cancel()
        pronouncer.stop()
        _ui.value = s.copy(paused = true)
        save()
    }

    fun resume() {
        val s = _ui.value as? ExamUi.Running ?: return
        if (!s.paused) return
        _ui.value = s.copy(paused = false)
        runClock()
    }

    /** Listening plays once per script, as in the real test (質問1/2 share one script). */
    fun play() {
        val s = _ui.value as? ExamUi.Running ?: return
        val key = s.passage?.key ?: s.question.key
        if (key in s.progress.played) return
        pronouncer.speakScript(listOfNotNull(s.question.audioMediaKey, s.passage?.audioMediaKey), Practice.turns(s.passage?.ruby.orEmpty()))
        _ui.value = s.copy(progress = s.progress.copy(played = s.progress.played + key))
        save()
    }

    fun submitSitting() {
        val s = _ui.value as? ExamUi.Running ?: return
        clock?.cancel()
        pronouncer.stop()
        val next = skipEmpty(s.exam, s.progress.copy(sitting = s.progress.sitting + 1, index = 0, inSitting = false))
        viewModelScope.launch {
            if (next.sitting < s.exam.spec.sittings.size) {
                _ui.value = ExamUi.Intro(s.exam, next)
                repo.save(sessionId, next)
            } else {
                repo.finish(sessionId, s.exam, next)
                _ui.value = done(s.exam, sessionId, next)
            }
        }
    }

    /** A book's mock test may leave out a whole sitting (e.g. no listening); those are passed over. */
    private fun skipEmpty(exam: MockExam, p: ExamProgress) =
        p.copy(sitting = (p.sitting until exam.spec.sittings.size).firstOrNull { exam.sitting(it).isNotEmpty() } ?: exam.spec.sittings.size)

    private suspend fun done(exam: MockExam, id: Long, p: ExamProgress) = ExamUi.Done(
        exam, id, p.answers, Exams.score(exam, p.answers),
        previous = repo.finished(exam.id).firstOrNull { it.first < id }?.let { Exams.score(exam, it.second.answers) },
        weaknesses = Exams.weaknesses(exam, p.answers),
        overtime = exam.spec.sittings.mapIndexedNotNull { i, sitting -> (p.elapsed(i) - sitting.minutes * 60_000L).takeIf { it > 0 }?.let { sitting.name to it } },
    )

    override fun onCleared() {
        pronouncer.stop()
    }
}

private fun clock(millis: Long): String {
    val total = millis / 1000
    return "%d:%02d".format(total / 60, total % 60)
}

@Composable
fun ExamScreen(onClose: () -> Unit, onPracticeWrong: (sessionId: Long) -> Unit, vm: ExamViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val tts by vm.ttsStatus.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.pause() }
    Column(Modifier.fillMaxSize().background(Kc.Paper).padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp)) {
        when (val s = ui) {
            ExamUi.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Kc.Leaf) }
            ExamUi.Missing -> {
                TopBar("模擬考", onClose)
                Text("找不到這回考題。可能是內容包已移除。", fontSize = 14.sp, color = Kc.Muted, modifier = Modifier.padding(top = 16.dp))
            }
            is ExamUi.Intro -> Intro(s, onClose, vm::startSitting, vm::showResult)
            is ExamUi.Running -> Running(s, tts, onClose, vm)
            is ExamUi.Done -> Done(s, onClose, onPracticeWrong)
        }
    }
}

@Composable
private fun ColumnScope.Intro(s: ExamUi.Intro, onClose: () -> Unit, onStart: () -> Unit, onShowResult: (Long) -> Unit) {
    val spec = s.exam.spec
    val current = s.progress.sitting
    TopBar(s.exam.title, onClose, closeLabel = "離開模擬考")
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            Modifier.fillMaxWidth().background(Kc.Card, RoundedCornerShape(16.dp)).border(1.dp, Kc.Line, RoundedCornerShape(16.dp)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            spec.sittings.forEachIndexed { i, sitting ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "第 ${i + 1} 節　${sitting.name}", fontSize = 15.sp, modifier = Modifier.weight(1f),
                        fontWeight = if (i == current) FontWeight.Bold else null, color = if (i < current) Kc.Muted else Kc.Ink,
                    )
                    val count = s.exam.sitting(i).size
                    Text(if (count == 0) "這回沒有題目" else if (i < current) "已交卷" else "${sitting.minutes} 分・$count 題", fontSize = 13.sp, color = Kc.Muted)
                }
            }
        }
        Text(
            "照正式考試分節計時。作答中不顯示對錯，可以跳題、標記「待確認」；可隨時暫停，暫停時間不計入。聽解每題只播放一次。" +
                "成績是依答對率換算的估計分數，非官方計分。",
            fontSize = 13.sp, color = Kc.Muted, lineHeight = 21.sp,
        )
    }
    s.lastResult?.let { id ->
        OutlinedButton(
            onClick = { onShowResult(id) }, shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp).height(52.dp),
        ) { Text("查看上次成績", color = Kc.Leaf, fontSize = 16.sp) }
    }
    Button(
        onClick = onStart, colors = ButtonDefaults.buttonColors(containerColor = Kc.Leaf), shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().height(52.dp),
    ) { Text("開始第 ${current + 1} 節", fontSize = 16.sp) }
}

@Composable
private fun ColumnScope.Running(s: ExamUi.Running, tts: TtsStatus, onClose: () -> Unit, vm: ExamViewModel) {
    var confirmSubmit by remember { mutableStateOf(false) }
    val sitting = s.exam.spec.sittings[s.progress.sitting]
    val remaining = s.limitMillis - s.elapsed
    TopBar(sitting.name, { vm.pause(); onClose() }, closeLabel = "離開（進度會保存）") {
        Text(
            if (remaining >= 0) "剩 ${clock(remaining)}" else "超時 ${clock(-remaining)}",
            fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (remaining >= 0) Kc.Ink else Kc.Forget,
            modifier = Modifier.semantics { contentDescription = if (remaining >= 0) "剩餘時間 ${clock(remaining)}" else "已超時 ${clock(-remaining)}" },
        )
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = if (s.paused) vm::resume else vm::pause, shape = RoundedCornerShape(12.dp)) { Text(if (s.paused) "繼續" else "暫停", color = Kc.Leaf) }
        OutlinedButton(onClick = vm::toggleGrid, shape = RoundedCornerShape(12.dp), enabled = !s.paused) { Text("題號 ${s.progress.index + 1}／${s.questions.size}", color = Kc.Leaf) }
        Spacer(Modifier.weight(1f))
        TextButton(onClick = { confirmSubmit = true }) { Text("交卷", color = Kc.Forget, fontWeight = FontWeight.Bold) }
    }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when {
            s.paused -> Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("已暫停", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("題目已隱藏，暫停時間不計入作答時間。", fontSize = 14.sp, color = Kc.Muted, modifier = Modifier.padding(top = 6.dp))
            }
            s.showGrid -> Grid(s, vm::go)
            else -> QuestionView(s, tts, vm)
        }
    }
    if (!s.paused && !s.showGrid) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = { vm.go(s.progress.index - 1) }, enabled = s.progress.index > 0,
                shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f).height(52.dp),
            ) { Text("上一題", color = Kc.Leaf) }
            Button(
                onClick = { if (s.progress.index < s.questions.lastIndex) vm.go(s.progress.index + 1) else confirmSubmit = true },
                colors = ButtonDefaults.buttonColors(containerColor = Kc.Leaf), shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f).height(52.dp),
            ) { Text(if (s.progress.index < s.questions.lastIndex) "下一題" else "交卷") }
        }
    }
    if (confirmSubmit) {
        val unanswered = s.questions.count { it.key !in s.progress.answers }
        val marked = s.questions.count { it.key in s.progress.marked }
        AlertDialog(
            onDismissRequest = { confirmSubmit = false },
            title = { Text("交出這一節？") },
            text = {
                Text(
                    listOfNotNull(
                        "還有 $unanswered 題未作答".takeIf { unanswered > 0 },
                        "$marked 題標記待確認".takeIf { marked > 0 },
                    ).joinToString("、").ifEmpty { "全部已作答" } + "。交卷後不能再修改這一節。",
                )
            },
            confirmButton = { TextButton(onClick = { confirmSubmit = false; vm.submitSitting() }) { Text("交卷", color = Kc.Forget) } },
            dismissButton = { TextButton(onClick = { confirmSubmit = false }) { Text("繼續作答", color = Kc.Leaf) } },
        )
    }
    if (s.timeUp) {
        AlertDialog(
            onDismissRequest = vm::dismissTimeUp,
            title = { Text("時間到") },
            text = { Text("這一節的時間已用完。可以繼續作答，超過的時間會記在成績上。") },
            confirmButton = { TextButton(onClick = { vm.dismissTimeUp(); confirmSubmit = true }) { Text("交卷", color = Kc.Forget) } },
            dismissButton = { TextButton(onClick = vm::dismissTimeUp) { Text("繼續作答", color = Kc.Leaf) } },
        )
    }
}

@Composable
private fun QuestionView(s: ExamUi.Running, tts: TtsStatus, vm: ExamViewModel) {
    val q = s.question
    val passage = s.passage
    if (q.section == "listening") {
        val key = passage?.key ?: q.key
        val played = key in s.progress.played
        val canPlay = s.hasAudio || tts == TtsStatus.Ready
        Column(
            Modifier.fillMaxWidth().background(Kc.Card, RoundedCornerShape(16.dp)).border(1.dp, Kc.Line, RoundedCornerShape(16.dp)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            passage?.title?.let { Text("音軌 $it", fontSize = 13.sp, color = Kc.Muted) }
            if (passage != null && canPlay) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = vm::play, enabled = !played, colors = ButtonDefaults.buttonColors(containerColor = Kc.Leaf), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Play, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (played) "已播放" else if (s.hasAudio) "播放音檔" else "朗讀腳本")
                    }
                    Text(
                        if (s.hasAudio) "只能播放一次" else "手機語音朗讀，非原音檔；只能播放一次",
                        fontSize = 12.sp, color = Kc.Muted, modifier = Modifier.padding(start = 12.dp),
                    )
                }
            } else if (passage != null) {
                Text("沒有音檔，手機也沒有日語語音，請看腳本作答。", fontSize = 13.sp, color = Kc.Muted)
                HorizontalDivider(color = Kc.Divider)
                RubyText(passage.ruby, fontSize = 15.sp)
            }
        }
    } else {
        passage?.let { PassageCard(it, showZh = false) }
    }
    Column(
        Modifier.fillMaxWidth().background(Kc.Card, RoundedCornerShape(16.dp)).border(1.dp, Kc.Line, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("第 ${s.progress.index + 1} 題", fontSize = 13.sp, color = Kc.Muted, modifier = Modifier.weight(1f))
            val marked = q.key in s.progress.marked
            TextButton(onClick = vm::toggleMark) { Text(if (marked) "已標記待確認" else "標記待確認", color = if (marked) Kc.Forget else Kc.Muted, fontSize = 13.sp) }
        }
        if (q.stem.isNotBlank()) RubyText(q.stem, fontSize = 16.sp)
        ChoiceList(q.choices.map(Ruby::strip), q.answer, s.progress.answers[q.key], vm::pick, reveal = false)
    }
}

@Composable
private fun Grid(s: ExamUi.Running, onGo: (Int) -> Unit) {
    Text("題號總覽", fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
    Text("綠底＝已作答，紅框＝待確認", fontSize = 12.sp, color = Kc.Muted)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        s.questions.forEachIndexed { i, q ->
            val answered = q.key in s.progress.answers
            val marked = q.key in s.progress.marked
            val label = "第 ${i + 1} 題" + (if (answered) "，已作答" else "，未作答") + (if (marked) "，待確認" else "")
            Box(
                Modifier.size(48.dp).background(if (answered) Kc.LeafTint else Kc.Card, RoundedCornerShape(10.dp))
                    .border(if (marked) 2.dp else if (i == s.progress.index) 2.dp else 1.dp, if (marked) Kc.Forget else if (i == s.progress.index) Kc.Leaf else Kc.Line, RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button) { onGo(i) }
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) { Text("${i + 1}", fontSize = 15.sp) }
        }
    }
}

@Composable
private fun ColumnScope.Done(s: ExamUi.Done, onClose: () -> Unit, onPracticeWrong: (Long) -> Unit) {
    val wrong = s.exam.questions.count { s.answers[it.key] != it.answer }
    TopBar(s.exam.title, onClose)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            Modifier.fillMaxWidth().background(Kc.Card, RoundedCornerShape(20.dp)).border(1.dp, Kc.Line, RoundedCornerShape(20.dp)).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(if (s.score.passed) "合格" else "不合格", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (s.score.passed) Kc.Leaf else Kc.Forget)
            Text("${s.score.total} / ${s.score.maxTotal}", fontSize = 40.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            Text("估計分數（非官方計分）・合格點 ${s.score.passMark}", fontSize = 13.sp, color = Kc.Muted, textAlign = TextAlign.Center)
            s.previous?.let {
                val diff = s.score.total - it.total
                Text(
                    "比上一回 ${if (diff > 0) "+$diff" else if (diff < 0) "$diff" else "±0"}", fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    color = if (diff >= 0) Kc.Leaf else Kc.Forget, modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        ResultCard {
            s.score.sections.forEach { sec -> SectionBar(sec) }
            s.overtime.forEach { (name, millis) -> Text("$name 超時 ${clock(millis)}", fontSize = 13.sp, color = Kc.Forget) }
        }
        if (s.weaknesses.isNotEmpty()) {
            Text("最需要加強", fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
            ResultCard {
                s.weaknesses.forEach { w ->
                    Row {
                        Text(w.name, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text("錯 ${w.wrong}／${w.total} 題", fontSize = 14.sp, color = Kc.Forget)
                    }
                }
            }
        }
        Text("逐題檢討", fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
        s.exam.spec.sittings.indices.forEach { i ->
            val qs = s.exam.sitting(i)
            if (qs.isEmpty()) return@forEach
            Text(s.exam.spec.sittings[i].name, fontSize = 13.sp, color = Kc.Muted)
            ResultCard {
                qs.forEachIndexed { n, q ->
                    if (n > 0) HorizontalDivider(color = Kc.Divider)
                    ReviewRow(n + 1, q, s.answers[q.key])
                }
            }
        }
    }
    if (wrong > 0) {
        OutlinedButton(
            onClick = { onPracticeWrong(s.sessionId) }, shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp).height(52.dp),
        ) { Text("練習這回答錯的 $wrong 題", color = Kc.Leaf, fontSize = 16.sp) }
    }
    Button(
        onClick = onClose, colors = ButtonDefaults.buttonColors(containerColor = Kc.Leaf), shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().height(52.dp),
    ) { Text("回到練習清單", fontSize = 16.sp) }
}

@Composable
private fun ResultCard(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().background(Kc.Card, RoundedCornerShape(16.dp)).border(1.dp, Kc.Line, RoundedCornerShape(16.dp)).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
    content = content,
)

/** Points as a bar with the sectional pass mark (基準點) as a tick. */
@Composable
private fun SectionBar(sec: SectionScore) {
    val max = sec.section.max.toFloat()
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Row {
            Text(sec.section.name, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text("${sec.points} / ${sec.section.max}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (sec.passed) Kc.Ink else Kc.Forget)
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 6.dp).height(10.dp)) {
            Box(Modifier.fillMaxSize().background(Kc.Divider, RoundedCornerShape(5.dp)))
            Box(Modifier.fillMaxWidth(sec.points / max).fillMaxHeight().background(if (sec.passed) Kc.Leaf else Kc.Forget, RoundedCornerShape(5.dp)))
            Box(Modifier.offset(x = maxWidth * (sec.section.base / max) - 1.dp).width(2.dp).fillMaxHeight().background(Kc.Ink))
        }
        Text("答對 ${sec.correct}／${sec.total} 題・基準點 ${sec.section.base}", fontSize = 12.sp, color = Kc.Muted, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun ReviewRow(number: Int, q: Question, picked: Int?) {
    val right = picked == q.answer
    Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$number", fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(32.dp))
            Text(
                if (right) "答對" else if (picked == null) "未作答" else "答錯", fontSize = 13.sp, fontWeight = FontWeight.Bold,
                color = if (right) Kc.Leaf else Kc.Forget, modifier = Modifier.weight(1f),
            )
            Text(q.subtype ?: Practice.SECTION_NAMES[q.section].orEmpty(), fontSize = 12.sp, color = Kc.Muted)
        }
        if (q.stem.isNotBlank()) RubyText(q.stem, fontSize = 15.sp)
        if (!right) {
            picked?.let { Text("你的答案：${it + 1}　${Ruby.strip(q.choices[it])}", fontSize = 13.sp, color = Kc.Forget) }
            Text("正解：${q.answer + 1}　${Ruby.strip(q.choices[q.answer])}", fontSize = 13.sp, color = Kc.LeafDark)
            q.explanationZh?.let { Text(it, fontSize = 13.sp, color = Kc.Muted, lineHeight = 20.sp) }
        }
    }
}
