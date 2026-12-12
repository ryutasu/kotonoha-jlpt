package io.github.ryutasu.kotonoha.ui.about

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.ryutasu.kotonoha.BuildConfig
import io.github.ryutasu.kotonoha.data.PackStore
import io.github.ryutasu.kotonoha.data.SourceInfo
import io.github.ryutasu.kotonoha.ui.components.Icons
import io.github.ryutasu.kotonoha.ui.theme.Kc
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class AboutViewModel @Inject constructor(store: PackStore) : ViewModel() {
    /** Sources of every installed pack (text, and voices such as VOICEVOX:四国めたん); refreshed when packs change. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val sources: StateFlow<List<SourceInfo>> = store.packs
        .mapLatest { runCatching { store.sources() }.getOrDefault(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
}

private data class Component(val name: String, val license: String, val url: String)

private val components = listOf(
    Component("FSRS 間隔重複演算法（移植自 py-fsrs，Open Spaced Repetition）", "MIT", "https://github.com/open-spaced-repetition/py-fsrs"),
    Component("Noto Serif JP 字型（Google）", "SIL Open Font License 1.1", "https://fonts.google.com/noto/specimen/Noto+Serif+JP"),
    Component("Noto Sans TC 字型（Google，經 Google Play 服務下載）", "SIL Open Font License 1.1", "https://fonts.google.com/noto/specimen/Noto+Sans+TC"),
)

@Composable
fun AboutScreen(onBack: () -> Unit, vm: AboutViewModel = hiltViewModel()) {
    val sources by vm.sources.collectAsStateWithLifecycle()
    val uri = LocalUriHandler.current
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) { Icon(Icons.Back, contentDescription = "返回", tint = Kc.Ink) }
            Text("關於與授權", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
        }

        Card("言の葉 ${BuildConfig.VERSION_NAME}") {
            Text("背 JLPT 單字的開源 APP。學習紀錄只存在這支手機。", fontSize = 14.sp, color = Kc.Subtle)
            Link("github.com/ryutasu/kotonoha-jlpt") { uri.openUri("https://github.com/ryutasu/kotonoha-jlpt") }
        }

        Card("內容包資料來源") {
            if (sources.isEmpty()) Text("還沒有安裝內容包。", fontSize = 14.sp, color = Kc.Muted)
            sources.forEach { src ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(src.title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text("${src.author}　${src.license}", fontSize = 12.sp, color = Kc.Muted)
                    Text(src.attribution, fontSize = 13.sp, color = Kc.Subtle)
                    src.url?.let { u -> Link(u) { uri.openUri(u) } }
                }
            }
        }

        Card("APP 使用的開源元件") {
            components.forEach { c ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(c.name, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text(c.license, fontSize = 12.sp, color = Kc.Muted)
                    Link(c.url) { uri.openUri(c.url) }
                }
            }
        }
    }
}

@Composable
private fun Card(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Kc.Card, RoundedCornerShape(16.dp)).border(1.dp, Kc.Line, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
        content()
    }
}

@Composable
private fun Link(text: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
        Text(text, fontSize = 13.sp, color = Kc.Leaf)
    }
}
