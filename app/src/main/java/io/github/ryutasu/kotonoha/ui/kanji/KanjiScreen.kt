package io.github.ryutasu.kotonoha.ui.kanji

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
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
import io.github.ryutasu.kotonoha.data.KanjiInfo
import io.github.ryutasu.kotonoha.data.KanjiMnemonic
import io.github.ryutasu.kotonoha.data.KanjiWord
import io.github.ryutasu.kotonoha.data.PackStore
import io.github.ryutasu.kotonoha.data.SettingsRepository
import io.github.ryutasu.kotonoha.ui.components.Icons
import io.github.ryutasu.kotonoha.ui.components.RubyText
import io.github.ryutasu.kotonoha.ui.theme.Kc
import io.github.ryutasu.kotonoha.ui.theme.SerifJp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class KanjiDetail(
    val literal: String,
    val info: KanjiInfo?,
    val level: Int?,
    /** 1-based position among the kanji of [level], in word-study order, and that level's total. */
    val position: Pair<Int, Int>?,
    val words: List<KanjiWord>,
    val mnemonics: List<KanjiMnemonic>,
)

@HiltViewModel
class KanjiViewModel @Inject constructor(saved: SavedStateHandle, store: PackStore) : ViewModel() {
    private val literal: String = checkNotNull(saved["literal"])
    private val _detail = MutableStateFlow<KanjiDetail?>(null)
    val detail: StateFlow<KanjiDetail?> = _detail

    init {
        viewModelScope.launch {
            val levels = store.kanjiLevels()
            val level = levels[literal]
            val sameLevel = level?.let { l -> levels.filterValues { it == l }.keys.toList() }
            _detail.value = KanjiDetail(
                literal = literal,
                info = store.kanji(literal),
                level = level,
                position = sameLevel?.let { (it.indexOf(literal) + 1) to it.size },
                words = store.wordsWithKanji(literal),
                mnemonics = store.kanjiMnemonics(literal),
            )
        }
    }
}

@HiltViewModel
class KanjiListViewModel @Inject constructor(store: PackStore, settings: SettingsRepository) : ViewModel() {
    private val _byLevel = MutableStateFlow<List<Pair<Int, List<String>>>?>(null)
    val byLevel: StateFlow<List<Pair<Int, List<String>>>?> = _byLevel

    init {
        viewModelScope.launch {
            val chosen = settings.current().levels
            val levels = store.kanjiLevels()
            _byLevel.value = chosen.sortedDescending().map { l -> l to levels.filterValues { it == l }.keys.toList() }
        }
    }
}

@Composable
fun KanjiListScreen(onBack: () -> Unit, onOpenKanji: (String) -> Unit, vm: KanjiListViewModel = hiltViewModel()) {
    val byLevel by vm.byLevel.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp)) {
        TopBar("漢字一覽", onBack)
        val groups = byLevel ?: return@Column Loading()
        if (groups.all { it.second.isEmpty() }) {
            Text("目前的學習級數沒有漢字資料。請先在書庫下載公開內容包。", fontSize = 14.sp, color = Kc.Muted, modifier = Modifier.padding(top = 16.dp))
        }
        for ((level, kanji) in groups) {
            if (kanji.isEmpty()) continue
            Text(
                "N$level · ${kanji.size} 字", fontSize = 15.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 16.dp, bottom = 10.dp).semantics { heading() },
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (k in kanji) {
                    Box(
                        Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(Kc.Card).border(1.dp, Kc.Line, RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button, onClickLabel = "查看漢字") { onOpenKanji(k) },
                        contentAlignment = Alignment.Center,
                    ) { Text(k, fontFamily = SerifJp, fontWeight = FontWeight.Medium, fontSize = 26.sp) }
                }
            }
        }
    }
}

@Composable
fun KanjiScreen(onBack: () -> Unit, vm: KanjiViewModel = hiltViewModel()) {
    val d by vm.detail.collectAsStateWithLifecycle()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val detail = d
        TopBar(detail?.level?.let { "漢字 · N$it" } ?: "漢字", onBack) {
            detail?.position?.let { (i, n) ->
                Text(
                    "第 $i / $n 字", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Kc.LeafDark,
                    modifier = Modifier.background(Kc.LeafTint, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
        if (detail == null) return@Column Loading()
        Head(detail)
        if (detail.words.isNotEmpty()) Words(detail.words)
        detail.mnemonics.forEach { Mnemonic(it) }
    }
}

@Composable
private fun Head(d: KanjiDetail) {
    val info = d.info
    val strokes = remember(info) { info?.strokes.orEmpty().map { PathParser().parsePathString(it).toPath() } }
    val progress = remember(d.literal) { Animatable(strokes.size.toFloat()) }
    val scope = rememberCoroutineScope()
    var played by remember(d.literal) { mutableStateOf(false) }

    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(
            Modifier.size(168.dp).background(Kc.Card, RoundedCornerShape(16.dp)).border(1.dp, Kc.Line, RoundedCornerShape(16.dp))
                .clearAndSetSemantics { contentDescription = d.literal; heading() }, // read the kanji once, not box + glyph
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                drawLine(Kc.Grid, Offset(size.width / 2, 12.dp.toPx()), Offset(size.width / 2, size.height - 12.dp.toPx()), 1.dp.toPx(), pathEffect = dash)
                drawLine(Kc.Grid, Offset(12.dp.toPx(), size.height / 2), Offset(size.width - 12.dp.toPx(), size.height / 2), 1.dp.toPx(), pathEffect = dash)
            }
            if (played && strokes.isNotEmpty()) {
                StrokeCanvas(strokes, progress.value)
            } else {
                Text(d.literal, fontFamily = SerifJp, fontWeight = FontWeight.Medium, fontSize = 112.sp)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Field("音讀", info?.onReadings?.joinToString("、"), big = true)
            Field("訓讀", info?.kunReadings?.joinToString("、"), big = true)
            Field("筆畫", info?.strokeCount?.let { "$it 畫" })
            // KANJIDIC2 has no Chinese meanings; English is shown only until packs carry Traditional Chinese ones.
            Field("英文字義", info?.meaningsEn?.take(4)?.joinToString(", "))
        }
    }
    if (strokes.isNotEmpty()) {
        OutlinedButton(
            onClick = {
                played = true
                scope.launch {
                    progress.snapTo(0f)
                    progress.animateTo(strokes.size.toFloat(), tween(strokes.size * 600, easing = LinearEasing))
                }
            },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(Icons.Play, contentDescription = null, tint = Kc.Leaf, modifier = Modifier.size(18.dp))
            Text("　筆順動畫（${strokes.size} 畫）", color = Kc.Ink, fontSize = 15.sp)
        }
    }
    if (info == null) Text("已安裝的內容包沒有這個字的字典資料。", fontSize = 13.sp, color = Kc.Muted)
}

/** KanjiVG strokes (viewBox 109×109): finished strokes in ink, the current one drawn up to [progress]. */
@Composable
private fun StrokeCanvas(strokes: List<Path>, progress: Float) {
    val measure = remember { PathMeasure() }
    Canvas(Modifier.fillMaxSize().padding(12.dp)) {
        val s = size.minDimension / 109f
        scale(s, s, pivot = Offset.Zero) {
            val style = Stroke(width = 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            strokes.forEachIndexed { i, path ->
                when {
                    progress >= i + 1 -> drawPath(path, Kc.Ink, style = style)
                    progress > i -> {
                        measure.setPath(path, false)
                        val part = Path()
                        measure.getSegment(0f, measure.length * (progress - i), part, true)
                        drawPath(part, Kc.Vermilion, style = style)
                    }
                }
            }
        }
    }
}

@Composable
private fun Field(label: String, value: String?, big: Boolean = false) {
    if (value.isNullOrBlank()) return
    Column {
        Text(label, fontSize = 12.sp, color = Kc.Muted)
        Text(value, fontSize = if (big) 17.sp else 14.sp, fontWeight = if (big) FontWeight.Bold else null)
    }
}

@Composable
private fun Words(words: List<KanjiWord>) {
    Column(Modifier.fillMaxWidth().background(Kc.Card, RoundedCornerShape(16.dp)).border(1.dp, Kc.Line, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 4.dp)) {
        words.forEachIndexed { i, w ->
            if (i > 0) HorizontalDivider(color = Kc.Divider)
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(w.headword, fontFamily = SerifJp, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        if (w.reading != w.headword) Text("  ${w.reading}", fontSize = 13.sp, color = Kc.Muted)
                    }
                    w.meaningZh?.let { Text(it, fontSize = 14.sp, maxLines = 2) }
                }
                w.level?.let { Text("N$it", fontSize = 12.sp, color = Kc.Muted, textAlign = TextAlign.End, modifier = Modifier.padding(start = 8.dp)) }
            }
        }
    }
}

@Composable
private fun Mnemonic(m: KanjiMnemonic) {
    Card {
        Text("記憶法", fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
        if (m.components.isNotEmpty()) Field("部件", m.components.joinToString(" ＋ "))
        m.mnemonicJa?.takeIf { it.isNotBlank() }?.let { RubyText(it, fontSize = 15.sp) }
        Field("音讀", m.onReadings.joinToString("、"))
        Field("訓讀", m.kunReadings.joinToString("、"))
        Field("字義", m.glossesJa.joinToString("、"))
        if (m.examples.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                m.examples.forEach { RubyText(it.ruby, fontSize = 16.sp) }
            }
        }
        Text("出自：${m.packTitle}", fontSize = 12.sp, color = Kc.Muted)
    }
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Kc.Card, RoundedCornerShape(16.dp)).border(1.dp, Kc.Line, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
private fun TopBar(title: String, onBack: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) { Icon(Icons.Back, contentDescription = "返回", tint = Kc.Ink) }
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        trailing()
    }
}

@Composable
private fun Loading() {
    Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Kc.Leaf) }
}
