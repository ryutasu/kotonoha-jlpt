package io.github.ryutasu.kotonoha.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.ryutasu.kotonoha.core.pack.AudioFile
import io.github.ryutasu.kotonoha.core.pack.AudioManifest
import io.github.ryutasu.kotonoha.core.pack.PackManifest
import io.github.ryutasu.kotonoha.core.pack.PackMeta
import io.github.ryutasu.kotonoha.core.pack.SemVer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

sealed interface DownloadResult {
    data class Installed(val meta: PackMeta) : DownloadResult
    data class UpToDate(val version: String) : DownloadResult
}

/** Downloads the public pack from the rolling `pack-latest` release and audio packs from `audio-latest` (docs/content-pack.md §2, §6). */
@Singleton
class PackDownloader @Inject constructor(@ApplicationContext private val context: Context, private val store: PackStore) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun updatePublicPack(onProgress: (Float) -> Unit = {}): DownloadResult = withContext(Dispatchers.IO) {
        val manifest = json.decodeFromString<PackManifest>(String(fetchSmall("$BASE/pack-manifest.json"), Charsets.UTF_8))
        if (manifest.schemaVersion > PackMeta.SUPPORTED_SCHEMA) throw PackImportException("此內容包需要較新版的言の葉，請更新 APP")
        val installed = store.packs.value.firstOrNull { it.meta.packId == manifest.packId }
        if (installed != null && !SemVer.isNewer(manifest.packVersion, installed.meta.packVersion)) {
            return@withContext DownloadResult.UpToDate(installed.meta.packVersion)
        }
        DownloadResult.Installed(install("$BASE/${manifest.file}", manifest.size, manifest.sha256) { onProgress(it.toFloat() / manifest.size) })
    }

    suspend fun audioManifest(): AudioManifest = withContext(Dispatchers.IO) {
        json.decodeFromString<AudioManifest>(String(fetchSmall("$AUDIO_BASE/audio-manifest.json"), Charsets.UTF_8))
    }

    /** True when this audio pack is already installed at the manifest's version. */
    fun isInstalled(manifest: AudioManifest, file: AudioFile): Boolean =
        store.packs.value.any { it.meta.packId == file.packId && it.meta.packVersion == manifest.version }

    /** Downloads, verifies and imports [files] one after another; [onProgress] gets (index, bytes done over all files). */
    suspend fun installAudio(files: List<AudioFile>, onProgress: (index: Int, fraction: Float) -> Unit): List<PackMeta> = withContext(Dispatchers.IO) {
        val total = files.sumOf { it.size }.coerceAtLeast(1)
        var before = 0L
        files.mapIndexed { i, f ->
            install("$AUDIO_BASE/${f.file}", f.size, f.sha256) { done -> onProgress(i, (before + done).toFloat() / total) }
                .also { before += f.size }
        }
    }

    /** Streams [url] to a temp file while hashing it, checks size and SHA-256, then imports it. */
    private suspend fun install(url: String, size: Long, sha256: String, onBytes: (Long) -> Unit): PackMeta {
        val tmp = File.createTempFile("download", ".kpack", context.cacheDir)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            open(url).let { conn ->
                try {
                    conn.inputStream.use { input ->
                        tmp.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                total += n
                                if (total > size) throw PackImportException("檔案大小與清單不符")
                                digest.update(buf, 0, n)
                                out.write(buf, 0, n)
                                onBytes(total)
                            }
                        }
                    }
                } finally {
                    conn.disconnect()
                }
            }
            if (total != size) throw PackImportException("下載不完整，請再試一次")
            val hex = digest.digest().joinToString("") { "%02x".format(it) }
            if (!hex.equals(sha256, ignoreCase = true)) throw PackImportException("檔案校驗失敗，請再試一次")
            return store.import(tmp.inputStream())
        } finally {
            tmp.delete()
        }
    }

    private fun fetchSmall(url: String): ByteArray {
        val conn = open(url)
        try {
            return conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }

    private fun open(url: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        conn.instanceFollowRedirects = true
        val code = conn.responseCode
        if (code != HttpURLConnection.HTTP_OK) {
            conn.disconnect()
            throw PackImportException("下載失敗（HTTP $code），檔案可能尚未發佈")
        }
        return conn
    }

    companion object {
        const val BASE = "https://github.com/ryutasu/kotonoha-jlpt/releases/download/pack-latest"
        const val AUDIO_BASE = "https://github.com/ryutasu/kotonoha-jlpt/releases/download/audio-latest"
    }
}
