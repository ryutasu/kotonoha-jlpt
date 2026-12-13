package io.github.ryutasu.kotonoha.ui.grammar

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import io.github.ryutasu.kotonoha.core.fsrs.Rating
import io.github.ryutasu.kotonoha.core.grammar.Cloze
import io.github.ryutasu.kotonoha.core.grammar.ClozeMaker
import io.github.ryutasu.kotonoha.core.grammar.GrammarCard
import io.github.ryutasu.kotonoha.core.grammar.GrammarRow
import io.github.ryutasu.kotonoha.data.GRAMMAR
import io.github.ryutasu.kotonoha.data.PackStore
import io.github.ryutasu.kotonoha.data.SettingsRepository
import io.github.ryutasu.kotonoha.data.StudyRepository
import io.github.ryutasu.kotonoha.ui.components.Icons
import io.github.ryutasu.kotonoha.ui.components.RubyText
import io.github.ryutasu.kotonoha.ui.review.RatingButtons
import io.github.ryutasu.kotonoha.ui.review.ReviewViewModel
import io.github.ryutasu.kotonoha.ui.theme.Kc
import io.github.ryutasu.kotonoha.ui.theme.SerifJp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.random.Random

sealed interface GrammarUi {
    data object Loading : GrammarUi
    data class Showing(
        val card: GrammarCard,
        val isNew: Boolean,
        val quiz: Cloze?,
        /** New patterns are only read (no question); reviews start with the question, or the bare pattern, and show the card after it. */
        val showCard: Boolean,
        val picked: Int? = null,
        val intervals: Map<Rating, String>,
        val done: Int,
    ) : GrammarUi {
        /** Rating buttons appear once the question is answered, or right away when there is no question to answer. */
        val canRate: Boolean get() = picked != null || (quiz == null && showCard)
        val suggested: Rating get() = if (quiz != null && picked != null && picked != quiz.answer) Rating.Again else Rating.Good
    }
    data class Finished(val done: Int) : GrammarUi
}

@HiltViewModel
class GrammarStudyViewModel @Inject constructor(private val repo: StudyRepository, private val store: PackStore) : ViewModel() {
    private val _ui = MutableStateFlow<GrammarUi>(GrammarUi.Loading)
    val ui: StateFlow<GrammarUi> = _ui
    private var done = 0
    private var shownAt = 0L
    private var busy = false

    init { loadNext() }

    fun pick(i: Int) {
        val s = _ui.value as? GrammarUi.Showing ?: return
        if (s.picked == null) _ui.value = s.copy(picked = i, showCard = true)
    }

    fun reveal() {
        val s = _ui.value as? GrammarUi.Showing ?: return
        _ui.value = s.copy(showCard = true)
    }

    fun answer(rating: Rating) {
        val s = _ui.value as? GrammarUi.Showing ?: return
        if (!s.canRate || busy) return
        busy = true
        viewModelScope.launch {
            repo.answer(s.card.mergeKey, rating, System.currentTimeMillis() - shownAt, GRAMMAR)
            done++
            loadNext()
        }
    }

    private fun loadNext() {
        viewModelScope.launch {
            val skipped = HashSet<String>()
            while (true) {
                val next = repo.next(skipped, GRAMMAR)
                if (next == null) { _ui.value = GrammarUi.Finished(done); break }
                val card = repo.grammarCard(next.key)
                if (card == null) { skipped += next.key; continue }
                // A new pattern's card shows the very example the question would blank, so it gets no question.
                val pool = if (next.isNew) emptyList() else card.level?.let { store.grammarOptions(it) }.orEmpty()
                val now = System.currentTimeMillis()
                val preview = repo.scheduler.preview(repo.fsrsCard(next.key, GRAMMAR), now)
                shownAt = now
                _ui.value = GrammarUi.Showing(
                    card = card,
                    isNew = next.isNew,
                    quiz = if (next.isNew) null else ClozeMaker.make(card, pool, Random(now)),
                    showCard = next.isNew,
                    intervals = preview.mapValues { (_, c) -> ReviewViewModel.formatInterval(c.dueMillis - now) },
                    done = done,
                )
                break
            }
            busy = false
        }
    }
}

@Composable
fun GrammarStudyScreen(onClose: () -> Unit, vm: GrammarStudyViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().background(Kc.Paper).padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp)) {
        val s = ui
        val title = (s as? GrammarUi.Showing)?.card?.level?.let { "文法 · N$it" } ?: "文法"
        val done = (s as? GrammarUi.Showing)?.done ?: (s as? GrammarUi.Finished)?.done ?: 0
        TopBar(title, onClose, closeLabel = "結束文法學習") { Text("已完成 $done 條", fontSize = 13.sp, color = Kc.Muted) }
        when (s) {
            GrammarUi.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Kc.Leaf) }
            is GrammarUi.Finished -> Finished(s.done, onClose)
            is GrammarUi.Showing -> {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (s.showCard) {
                        GrammarCardView(s.card)
                    } else {
                        Box(Modifier.semantics { heading() }) { RubyText(s.card.primary.pattern, fontSize = 22.sp) }
                    }
                    s.quiz?.let { Quiz(it, s.picked, vm::pick) }
                    if (s.quiz == null && !s.showCard) {
                        OutlinedButton(onClick = vm::reveal, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp)) {
                            Text("顯示說明", color = Kc.Leaf, fontSize = 15.sp)
                        }
                    }
                }
                if (s.canRate) {
                    Spacer(Modifier.height(12.dp))
                    RatingButtons(s.intervals, s.suggested, vm::answer)
                }
            }
        }
    }
}

@Composable
private fun Quiz(q: Cloze, picked: Int?, onPick: (Int) -> Unit) {
    Text("練習　選出最適合的選項", fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
    Column(
        Modifier.fillMaxWidth().background(Kc.Card, RoundedCornerShape(16.dp)).border(1.dp, Kc.Line, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        RubyText(q.stem, fontSize = 16.sp)
        q.choices.forEachIndexed { i, choice ->
            val correct = picked != null && i == q.answer
            val wrong = picked == i && i != q.answer
            val border = when { correct -> BorderStroke(2.dp, Kc.Leaf); wrong -> BorderStroke(2.dp, Kc.Forget); else -> BorderStroke(1.dp, Kc.Line) }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
                    .background(when { correct -> Kc.LeafTint; wrong -> Kc.ForgetBg; else -> Kc.Card })
                    .border(border, RoundedCornerShape(10.dp))
                    .clickable(enabled = picked == null, role = Role.Button) { onPick(i) }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${i + 1}　$choice", fontFamily = SerifJp, fontSize = 15.sp, modifier = Modifier.weight(1f))
                if (correct) Text("正確", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Kc.LeafDark)
                if (wrong) Text("不對", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Kc.Forget)
            }
        }
        if (picked != null) {
            // Always show the full original sentence, so a question with more than one fitting answer still teaches the right one.
            HorizontalDivider(color = Kc.Divider)
            RubyText(q.example.ruby, fontSize = 15.sp)
            q.example.zh?.let { Text(it, fontSize = 13.sp, color = Kc.Muted) }
        }
    }
}

/** A grammar pattern as on the design canvas: pattern, meaning, connection, examples, explanation; other packs below. */
@Composable
fun GrammarCardView(card: GrammarCard) {
    Column(
        Modifier.fillMaxWidth().background(Kc.Card, RoundedCornerShape(16.dp)).border(1.dp, Kc.Line, RoundedCornerShape(16.dp)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        card.sections.forEachIndexed { i, row ->
            if (i > 0) {
                HorizontalDivider(color = Kc.Divider, modifier = Modifier.padding(vertical = 4.dp))
                Text("也收錄於：${row.packTitle}", fontSize = 12.sp, color = Kc.Muted)
            }
            Section(row, primary = i == 0)
        }
    }
}

@Composable
private fun Section(row: GrammarRow, primary: Boolean) {
    if (primary) {
        Box(Modifier.semantics { heading() }) { RubyText(row.pattern, fontSize = 26.sp) }
    }
    (row.meaningZh?.takeIf { it.isNotBlank() } ?: row.meaningJa)?.let {
        Text(it, fontSize = if (primary) 15.sp else 14.sp, fontWeight = FontWeight.Medium)
    }
    row.connection?.takeIf { it.isNotBlank() }?.let {
        Text(it, fontFamily = SerifJp, fontSize = 13.sp, modifier = Modifier.fillMaxWidth().background(Kc.Chip, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 8.dp))
    }
    if (row.forms.isNotEmpty()) Text("變化形：${row.forms.joinToString("、")}", fontSize = 13.sp, color = Kc.Subtle)
    row.examples.take(if (primary) 3 else 1).forEach { ex ->
        Column(Modifier.padding(top = 4.dp)) {
            RubyText(ex.ruby, fontSize = 15.sp)
            ex.zh?.let { Text(it, fontSize = 13.sp, color = Kc.Muted) }
        }
    }
    listOfNotNull(row.explanationZh, row.note).filter { it.isNotBlank() }.forEach {
        Text(
            it, fontSize = 13.sp, color = Kc.Subtle, lineHeight = 21.sp,
            modifier = Modifier.fillMaxWidth().background(Kc.LeafTint, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
}

@HiltViewModel
class GrammarListViewModel @Inject constructor(store: PackStore, settings: SettingsRepository) : ViewModel() {
    /** Per level: (merge_key, display pattern) in study order. */
    private val _byLevel = MutableStateFlow<List<Pair<Int, List<Pair<String, String>>>>?>(null)
    val byLevel: StateFlow<List<Pair<Int, List<Pair<String, String>>>>?> = _byLevel

    init {
        viewModelScope.launch {
            val levels = settings.current().levels
            val all = store.grammarCandidates(levels)
            val patterns = store.grammarPatterns()
            _byLevel.value = levels.sortedDescending().map { l ->
                l to all.filter { it.level == l }.map { it.mergeKey to (patterns[it.mergeKey] ?: it.mergeKey) }
            }
        }
    }
}

@Composable
fun GrammarListScreen(onBack: () -> Unit, onOpen: (String) -> Unit, vm: GrammarListViewModel = hiltViewModel()) {
    val byLevel by vm.byLevel.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp)) {
        TopBar("文法一覽", onBack)
        val groups = byLevel ?: return@Column
        if (groups.all { it.second.isEmpty() }) {
            Text("目前的學習級數沒有文法資料。公開內容包加入文法後，或匯入含文法的個人內容包後，就會出現在這裡。", fontSize = 14.sp, color = Kc.Muted, modifier = Modifier.padding(top = 16.dp))
        }
        for ((level, keys) in groups) {
            if (keys.isEmpty()) continue
            Text("N$level · ${keys.size} 條", fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp).semantics { heading() })
            Column(Modifier.fillMaxWidth().background(Kc.Card, RoundedCornerShape(16.dp)).border(1.dp, Kc.Line, RoundedCornerShape(16.dp))) {
                keys.forEachIndexed { i, (key, pattern) ->
                    if (i > 0) HorizontalDivider(color = Kc.Divider)
                    Box(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "查看文法") { onOpen(key) }.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        RubyText(pattern, fontSize = 16.sp)
                    }
                }
            }
        }
    }
}

@HiltViewModel
class GrammarDetailViewModel @Inject constructor(saved: SavedStateHandle, repo: StudyRepository) : ViewModel() {
    private val _card = MutableStateFlow<GrammarCard?>(null)
    val card: StateFlow<GrammarCard?> = _card

    init {
        val key: String = checkNotNull(saved["key"])
        viewModelScope.launch { _card.value = repo.grammarCard(key) }
    }
}

@Composable
fun GrammarDetailScreen(onBack: () -> Unit, vm: GrammarDetailViewModel = hiltViewModel()) {
    val card by vm.card.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TopBar(card?.level?.let { "文法 · N$it" } ?: "文法", onBack)
        card?.let { GrammarCardView(it) }
    }
}

@Composable
private fun TopBar(title: String, onBack: () -> Unit, closeLabel: String = "返回", trailing: @Composable () -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) { Icon(Icons.Back, contentDescription = closeLabel, tint = Kc.Ink) }
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        trailing()
    }
}

@Composable
private fun Finished(done: Int, onClose: () -> Unit) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Leaf, contentDescription = null, tint = Kc.Leaf, modifier = Modifier.size(56.dp))
        Text(
            if (done > 0) "今天的文法完成了" else "現在沒有要學的文法", fontSize = 20.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 16.dp),
        )
        Text(
            if (done > 0) "這次學了 $done 條，明天見。" else "新文法已達今日上限，或學習級數還沒有文法資料。",
            fontSize = 14.sp, color = Kc.Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp),
        )
        Button(
            onClick = onClose, colors = ButtonDefaults.buttonColors(containerColor = Kc.Leaf), shape = RoundedCornerShape(12.dp),
            modifier = Modifier.padding(top = 24.dp).height(48.dp),
        ) { Text("回到今日") }
    }
}
