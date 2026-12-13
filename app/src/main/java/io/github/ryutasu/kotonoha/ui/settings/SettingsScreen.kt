@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package io.github.ryutasu.kotonoha.ui.settings

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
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
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.ryutasu.kotonoha.BuildConfig
import io.github.ryutasu.kotonoha.data.PackStore
import io.github.ryutasu.kotonoha.data.Settings
import io.github.ryutasu.kotonoha.data.SettingsRepository
import io.github.ryutasu.kotonoha.data.StudyRepository
import io.github.ryutasu.kotonoha.tts.JapaneseTts
import io.github.ryutasu.kotonoha.tts.TtsStatus
import io.github.ryutasu.kotonoha.ui.theme.Kc
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repo: SettingsRepository,
    private val study: StudyRepository,
    tts: JapaneseTts,
    packs: PackStore,
) : ViewModel() {
    val settings: StateFlow<Settings> = repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())
    val ttsStatus: StateFlow<TtsStatus> = tts.status
    val hasAudioPack: StateFlow<Boolean> =
        packs.packs.map { list -> list.any { it.mediaCount > 0 } }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    fun update(transform: (Settings) -> Settings) = viewModelScope.launch { repo.update(transform) }

    fun export(uri: Uri) = viewModelScope.launch {
        _message.value = runCatching {
            val json = study.exportBackup()
            withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.toByteArray()) }
            }
            "備份完成"
        }.getOrElse { "備份失敗：${it.message}" }
    }

    fun restore(uri: Uri) = viewModelScope.launch {
        _message.value = runCatching {
            val json = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
            }
            "已還原 ${study.importBackup(json)} 張卡片的學習紀錄"
        }.getOrElse { "還原失敗：${it.message}" }
    }

    fun dismiss() { _message.value = null }
}

@Composable
fun SettingsScreen(onOpenAbout: () -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val tts by vm.ttsStatus.collectAsStateWithLifecycle()
    val hasAudio by vm.hasAudioPack.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    var confirmRestore by remember { mutableStateOf<Uri?>(null) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(vm::export) }
    val restorer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { confirmRestore = it }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("我的", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })

        Section("學習") {
            Text("學習級數（可複選）", fontSize = 14.sp, fontWeight = FontWeight.Medium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (level in 5 downTo 1) {
                    LevelChip("N$level", level in s.levels) {
                        vm.update { it.copy(levels = if (level in it.levels) it.levels - level else it.levels + level) }
                    }
                }
            }
            Text("目標級數", fontSize = 14.sp, fontWeight = FontWeight.Medium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (level in 5 downTo 1) LevelChip("N$level", s.targetLevel == level) { vm.update { it.copy(targetLevel = level) } }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("每日新單字", fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.update { it.copy(dailyNew = (it.dailyNew - 5).coerceAtLeast(0)) } }) { Text("－5", color = Kc.Leaf) }
                Text("${s.dailyNew} 個", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = { vm.update { it.copy(dailyNew = (it.dailyNew + 5).coerceAtMost(200)) } }) { Text("＋5", color = Kc.Leaf) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("每日新文法", fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.update { it.copy(dailyNewGrammar = (it.dailyNewGrammar - 1).coerceAtLeast(0)) } }) { Text("－1", color = Kc.Leaf) }
                Text(if (s.dailyNewGrammar == 0) "關閉" else "${s.dailyNewGrammar} 條", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = { vm.update { it.copy(dailyNewGrammar = (it.dailyNewGrammar + 1).coerceAtMost(20)) } }) { Text("＋1", color = Kc.Leaf) }
            }
        }

        Section("發音") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("顯示答案時自動朗讀", fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Switch(
                    checked = s.autoSpeak, onCheckedChange = { on -> vm.update { it.copy(autoSpeak = on) } },
                    colors = SwitchDefaults.colors(checkedTrackColor = Kc.Leaf),
                )
            }
            if (hasAudio) {
                Text("已安裝音檔包：有錄音的單字與例句會播放錄音（VOICEVOX:四国めたん），其餘使用手機內建語音。", fontSize = 13.sp, color = Kc.Muted)
            }
            if (!(hasAudio && tts == TtsStatus.Ready)) Text(
                when (tts) {
                    TtsStatus.Ready -> "使用手機內建的日語語音。"
                    TtsStatus.MissingJapanese -> "手機還沒有日語語音，請到系統設定的「文字轉語音」安裝日文。"
                    TtsStatus.Unavailable -> "這支手機沒有可用的文字轉語音引擎。"
                    TtsStatus.Initializing -> "正在準備語音…"
                },
                fontSize = 13.sp, color = Kc.Muted,
            )
        }

        Section("備份") {
            Text("學習紀錄只存在這支手機。換手機或重裝前，請先備份成檔案；備份不含內容包。", fontSize = 13.sp, color = Kc.Muted)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { exporter.launch("kotonoha-backup-${LocalDate.now()}.json") },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp),
                ) { Text("匯出備份", color = Kc.Leaf) }
                OutlinedButton(
                    onClick = { restorer.launch(arrayOf("application/json", "*/*")) },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp),
                ) { Text("從備份還原", color = Kc.Leaf) }
            }
            message?.let {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(it, fontSize = 14.sp, color = Kc.LeafDark, modifier = Modifier.weight(1f))
                    TextButton(onClick = vm::dismiss) { Text("知道了", color = Kc.LeafDark) }
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onOpenAbout)
                .heightIn(min = 48.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("關於與授權", fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text("言の葉 ${BuildConfig.VERSION_NAME}　›", fontSize = 13.sp, color = Kc.Muted)
        }
    }

    confirmRestore?.let { uri ->
        AlertDialog(
            onDismissRequest = { confirmRestore = null },
            title = { Text("用備份取代目前的學習紀錄？") },
            text = { Text("這支手機上現有的學習紀錄會被備份檔的內容完全取代，無法復原。") },
            confirmButton = { TextButton(onClick = { vm.restore(uri); confirmRestore = null }) { Text("取代", color = Kc.Forget) } },
            dismissButton = { TextButton(onClick = { confirmRestore = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Kc.Card, RoundedCornerShape(16.dp)).border(1.dp, Kc.Line, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
        content()
    }
}

@Composable
private fun LevelChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        modifier = Modifier.heightIn(min = 48.dp),
        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Kc.LeafTint, selectedLabelColor = Kc.LeafDark),
    )
}
