package io.github.ryutasu.kotonoha.ui.library

import android.net.ConnectivityManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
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
import io.github.ryutasu.kotonoha.core.pack.AudioFile
import io.github.ryutasu.kotonoha.core.pack.AudioManifest
import io.github.ryutasu.kotonoha.core.pack.PackKind
import io.github.ryutasu.kotonoha.data.DownloadResult
import io.github.ryutasu.kotonoha.data.InstalledPack
import io.github.ryutasu.kotonoha.data.PackDownloader
import io.github.ryutasu.kotonoha.data.PackImportException
import io.github.ryutasu.kotonoha.data.PackStore
import io.github.ryutasu.kotonoha.data.SettingsRepository
import io.github.ryutasu.kotonoha.ui.theme.Kc
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LibraryStatus(val busy: Boolean = false, val progress: Float? = null, val message: String? = null, val label: String? = null)

/** The audio-pack picker: what the release offers, which are already installed, and what is ticked. */
data class AudioChoice(val manifest: AudioManifest, val installed: Set<String>, val selected: Set<String>) {
    val selectedFiles: List<AudioFile> get() = manifest.files.filter { it.packId in selected }
}

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val store: PackStore,
    private val downloader: PackDownloader,
    private val settings: SettingsRepository,
) : ViewModel() {
    val packs: StateFlow<List<InstalledPack>> = store.packs
    private val _status = MutableStateFlow(LibraryStatus())
    val status: StateFlow<LibraryStatus> = _status
    private val _audio = MutableStateFlow<AudioChoice?>(null)
    val audio: StateFlow<AudioChoice?> = _audio

    private fun run(block: suspend () -> String?) {
        if (_status.value.busy) return
        _status.value = LibraryStatus(busy = true)
        viewModelScope.launch {
            val msg = try {
                block()
            } catch (e: PackImportException) {
                e.message
            } catch (e: java.io.IOException) {
                "連線失敗，請確認網路後再試一次"
            } catch (e: Exception) {
                "發生錯誤：${e.message}"
            }
            _status.value = LibraryStatus(message = msg)
        }
    }

    fun download() = run {
        when (val r = downloader.updatePublicPack { p -> _status.value = LibraryStatus(busy = true, progress = p) }) {
            is DownloadResult.Installed -> "已安裝「${r.meta.title}」版本 ${r.meta.packVersion}"
            is DownloadResult.UpToDate -> "公開內容包已是最新版（${r.version}）"
        }
    }

    fun openAudio() = run {
        val manifest = downloader.audioManifest()
        val installed = manifest.files.filter { downloader.isInstalled(manifest, it) }.map { it.packId }.toSet()
        val levels = settings.settings.first().levels
        _audio.value = AudioChoice(manifest, installed, manifest.defaults(levels).map { it.packId }.toSet() - installed)
        null
    }

    fun toggleAudio(packId: String) {
        val c = _audio.value ?: return
        if (packId in c.installed) return
        _audio.value = c.copy(selected = if (packId in c.selected) c.selected - packId else c.selected + packId)
    }

    fun dismissAudio() { _audio.value = null }

    fun downloadAudio() {
        val files = _audio.value?.selectedFiles.orEmpty()
        _audio.value = null
        if (files.isEmpty()) return
        run {
            downloader.installAudio(files) { i, p ->
                _status.value = LibraryStatus(busy = true, progress = p, label = "下載音檔包 ${i + 1}／${files.size}：${shortTitle(files[i])}")
            }
            "已安裝 ${files.size} 個音檔包，單字與例句會播放錄音"
        }
    }

    fun import(uri: Uri) = run { store.importUri(uri).let { "已匯入「${it.title}」" } }

    fun delete(packId: String) = run { store.delete(packId); "已移除內容包，學習紀錄仍保留" }

    fun dismiss() { _status.value = _status.value.copy(message = null) }
}

@Composable
fun LibraryScreen(onOpenAbout: () -> Unit, vm: LibraryViewModel = hiltViewModel()) {
    val packs by vm.packs.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf<InstalledPack?>(null) }
    // Most file pickers don't know the .kpack type, so accept any file and validate on import.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::import) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("書庫", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
        Text("內容包是單字資料的來源。公開包可直接下載；你自己的書整理成的個人包請用「匯入內容包」，它只會存在這支手機上。", fontSize = 14.sp, color = Kc.Subtle)

        val audio by vm.audio.collectAsStateWithLifecycle()
        var meteredWarning by remember { mutableStateOf(false) }
        val context = LocalContext.current
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = vm::download, enabled = !status.busy, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Kc.Leaf), shape = RoundedCornerShape(12.dp),
            ) { Text(if (packs.any { it.meta.kind == PackKind.Public && it.vocabCount > 0 }) "更新公開內容包" else "下載公開內容包") }
            OutlinedButton(
                onClick = { picker.launch(arrayOf("*/*")) }, enabled = !status.busy, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
            ) { Text("匯入內容包", color = Kc.Leaf) }
        }
        OutlinedButton(
            onClick = vm::openAudio, enabled = !status.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(12.dp),
        ) { Text("下載音檔包", color = Kc.Leaf) }
        audio?.let { choice ->
            val bytes = choice.selectedFiles.sumOf { it.size }
            AlertDialog(
                onDismissRequest = vm::dismissAudio,
                title = { Text("下載音檔包") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text("單字與例句的錄音（語音合成）。已預先勾選單字和你正在學的級數。", fontSize = 13.sp, color = Kc.Muted)
                        choice.manifest.files.forEach { f ->
                            val installed = f.packId in choice.installed
                            Row(
                                Modifier.fillMaxWidth().toggleable(f.packId in choice.selected, enabled = !installed, role = Role.Checkbox) { vm.toggleAudio(f.packId) }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = installed || f.packId in choice.selected, onCheckedChange = null, enabled = !installed)
                                Text(shortTitle(f), fontSize = 15.sp, modifier = Modifier.weight(1f).padding(start = 8.dp))
                                Text(if (installed) "已安裝" else megabytes(f.size), fontSize = 13.sp, color = Kc.Muted)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = bytes > 0,
                        onClick = {
                            val metered = context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: false
                            if (metered) meteredWarning = true else vm.downloadAudio()
                        },
                    ) { Text(if (bytes > 0) "下載（${megabytes(bytes)}）" else "下載", color = Kc.Leaf) }
                },
                dismissButton = { TextButton(onClick = vm::dismissAudio) { Text("取消") } },
            )
            if (meteredWarning) {
                AlertDialog(
                    onDismissRequest = { meteredWarning = false },
                    title = { Text("目前不是 Wi-Fi") },
                    text = { Text("這次下載約 ${megabytes(bytes)}，會使用行動數據。建議連上 Wi-Fi 再下載。") },
                    confirmButton = { TextButton(onClick = { meteredWarning = false; vm.downloadAudio() }) { Text("仍要下載", color = Kc.Forget) } },
                    dismissButton = { TextButton(onClick = { meteredWarning = false }) { Text("等 Wi-Fi") } },
                )
            }
        }
        if (status.busy) {
            status.label?.let { Text(it, fontSize = 13.sp, color = Kc.Muted) }
            val p = status.progress
            if (p != null) LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth(), color = Kc.Leaf)
            else LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Kc.Leaf)
        }
        status.message?.let { msg ->
            Row(
                Modifier.fillMaxWidth().background(Kc.LeafTint, RoundedCornerShape(12.dp)).padding(start = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(msg, fontSize = 14.sp, color = Kc.LeafDark, modifier = Modifier.weight(1f).padding(vertical = 12.dp))
                TextButton(onClick = vm::dismiss) { Text("知道了", color = Kc.LeafDark) }
            }
        }

        if (packs.isEmpty()) {
            Text("還沒有內容包。", fontSize = 14.sp, color = Kc.Muted)
        }
        packs.forEach { pack -> PackRow(pack, onDelete = { confirmDelete = pack }) }

        if (packs.isNotEmpty()) {
            TextButton(onClick = onOpenAbout) { Text("資料來源與授權 ›", color = Kc.Leaf) }
        }
    }

    confirmDelete?.let { pack ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("移除「${pack.meta.title}」？") },
            text = { Text("內容包檔案會從手機刪除。你的學習紀錄會保留，重新匯入後就能接著學。") },
            confirmButton = { TextButton(onClick = { vm.delete(pack.meta.packId); confirmDelete = null }) { Text("移除", color = Kc.Forget) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun PackRow(pack: InstalledPack, onDelete: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Kc.Card, RoundedCornerShape(16.dp)).border(1.dp, Kc.Line, RoundedCornerShape(16.dp))
            .padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(pack.meta.title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            val kind = if (pack.meta.kind == PackKind.Public) "公開包" else "個人包"
            val size = if (pack.vocabCount == 0 && pack.mediaCount > 0) "音檔 ${pack.mediaCount} 段" else "${pack.vocabCount} 個單字"
            Text("$kind，$size，版本 ${pack.meta.packVersion}", fontSize = 12.sp, color = Kc.Muted)
        }
        TextButton(onClick = onDelete) { Text("移除", color = Kc.Forget) }
    }
}

/** "言の葉 音檔包：例句 N1（VOICEVOX:四国めたん）" → "例句 N1". */
private fun shortTitle(f: AudioFile) = f.title.substringAfter("：").substringBefore("（")

private fun megabytes(bytes: Long) = "%.1f MB".format(bytes / 1_000_000.0)
