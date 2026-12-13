package io.github.ryutasu.kotonoha.ui.synonym

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.ryutasu.kotonoha.core.synonym.SynonymEntry
import io.github.ryutasu.kotonoha.data.SynonymRepository
import io.github.ryutasu.kotonoha.tts.Pronouncer
import io.github.ryutasu.kotonoha.ui.components.Icons
import io.github.ryutasu.kotonoha.ui.components.RubyText
import io.github.ryutasu.kotonoha.ui.components.TopBar
import io.github.ryutasu.kotonoha.ui.theme.Kc
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SynonymListViewModel @Inject constructor(repo: SynonymRepository) : ViewModel() {
    val entries: StateFlow<List<SynonymEntry>?> = repo.entries.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun SynonymListScreen(onBack: () -> Unit, onOpen: (packId: String, key: String) -> Unit, vm: SynonymListViewModel = hiltViewModel()) {
    val entries by vm.entries.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
        TopBar("近義詞辨析", onBack)
        val all = entries ?: return@Column
        OutlinedTextField(
            value = query, onValueChange = { query = it }, singleLine = true, label = { Text("輸入字詞或讀音篩選") },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        // Hardest level first is unhelpful for browsing; N5 first like the other lists, unmatched notes last.
        val groups = all.filter { it.matches(query) }.groupBy { it.level }.toSortedMap(compareBy<Int?> { it == null }.thenByDescending { it ?: 0 })
        if (groups.isEmpty()) Text(if (all.isEmpty()) "已安裝的內容包沒有近義詞辨析。" else "沒有符合的條目。", fontSize = 14.sp, color = Kc.Muted, modifier = Modifier.padding(top = 16.dp))
        LazyColumn(Modifier.fillMaxSize()) {
            groups.forEach { (level, list) ->
                item(key = "h$level") {
                    Text(
                        "${level?.let { "N$it" } ?: "其他"} · ${list.size} 條", fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp).semantics { heading() },
                    )
                }
                items(list, key = { "${it.note.packId}/${it.note.key}" }) { e ->
                    Column(
                        Modifier.fillMaxWidth().background(Kc.Card).border(0.5.dp, Kc.Line)
                            .clickable(role = Role.Button, onClickLabel = "查看辨析") { onOpen(e.note.packId, e.note.key) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Text(e.note.title, fontSize = 16.sp)
                        Text(e.note.packTitle, fontSize = 12.sp, color = Kc.Muted)
                    }
                }
            }
        }
    }
}

@HiltViewModel
class SynonymDetailViewModel @Inject constructor(saved: SavedStateHandle, repo: SynonymRepository, private val pronouncer: Pronouncer) : ViewModel() {
    private val _entry = MutableStateFlow<SynonymEntry?>(null)
    val entry: StateFlow<SynonymEntry?> = _entry
    val canSpeak: StateFlow<Boolean> = pronouncer.canSpeak

    init {
        viewModelScope.launch { _entry.value = repo.entry(checkNotNull(saved["pack"]), checkNotNull(saved["key"])) }
    }

    fun speak(text: String) = pronouncer.speak(text)

    override fun onCleared() = pronouncer.stop()
}

@Composable
fun SynonymDetailScreen(onBack: () -> Unit, vm: SynonymDetailViewModel = hiltViewModel()) {
    val entry by vm.entry.collectAsStateWithLifecycle()
    val canSpeak by vm.canSpeak.collectAsStateWithLifecycle()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TopBar("近義詞辨析", onBack)
        val e = entry ?: return@Column
        Text(e.note.title, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
        Card {
            e.members.forEachIndexed { i, m ->
                if (i > 0) HorizontalDivider(color = Kc.Divider)
                if (m.words.isEmpty()) {
                    Text(listOf(m.headword, m.reading).filter { it.isNotEmpty() }.distinct().joinToString("・"), fontSize = 16.sp)
                } else {
                    m.words.forEach { w ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (w.reading == w.headword) w.headword else "${w.headword}（${w.reading}）", fontSize = 16.sp, modifier = Modifier.weight(1f))
                            w.level?.let { Text("N$it", fontSize = 12.sp, color = Kc.Muted, modifier = Modifier.padding(start = 8.dp)) }
                        }
                        w.meaningZh?.let { Text(it, fontSize = 13.sp, color = Kc.Muted) }
                    }
                }
            }
        }
        e.note.explanationZh?.let { Card { RubyText(it, fontSize = 15.sp) } }
        e.note.explanationJa?.let { Card { RubyText(it, fontSize = 15.sp) } }
        if (e.note.examples.isNotEmpty()) {
            Text("例句", fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
            e.note.examples.forEach { ex ->
                val play = if (canSpeak) Modifier.clickable(role = Role.Button, onClickLabel = "播放例句") { vm.speak(ex.ja) } else Modifier
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Kc.Card).then(play).padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Column(Modifier.weight(1f)) {
                        RubyText(ex.ruby)
                        ex.zh?.let { Text(it, fontSize = 13.sp, color = Kc.Muted, modifier = Modifier.padding(top = 2.dp)) }
                    }
                    if (canSpeak) Icon(Icons.Speaker, contentDescription = null, tint = Kc.Muted, modifier = Modifier.padding(start = 8.dp, top = 4.dp).size(16.dp))
                }
            }
        }
        Text("出處：${e.note.packTitle}", fontSize = 12.sp, color = Kc.Muted)
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) = Column(
    Modifier.fillMaxWidth().background(Kc.Card, RoundedCornerShape(16.dp)).border(1.dp, Kc.Line, RoundedCornerShape(16.dp)).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) { content() }
