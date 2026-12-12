package io.github.ryutasu.kotonoha.data

import io.github.ryutasu.kotonoha.core.pack.PackManifest
import io.github.ryutasu.kotonoha.core.pack.PackMeta
import io.github.ryutasu.kotonoha.core.pack.SemVer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

sealed interface DownloadResult {
    data class Installed(val meta: PackMeta) : DownloadResult
    data class UpToDate(val version: String) : DownloadResult
}

/** Downloads the public pack from the rolling `pack-latest` release (docs/content-pack.md §2, §6). */
@Singleton
class PackDownloader @Inject constructor(private val store: PackStore) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun updatePublicPack(onProgress: (Float) -> Unit = {}): DownloadResult = withContext(Dispatchers.IO) {
        val manifest = json.decodeFromString<PackManifest>(String(fetch("$BASE/pack-manifest.json"), Charsets.UTF_8))
        if (manifest.schemaVersion > PackMeta.SUPPORTED_SCHEMA) throw PackImportException("此內容包需要較新版的言の葉，請更新 APP")
        val installed = store.packs.value.firstOrNull { it.meta.packId == manifest.packId }
        if (installed != null && !SemVer.isNewer(manifest.packVersion, installed.meta.packVersion)) {
            return@withContext DownloadResult.UpToDate(installed.meta.packVersion)
        }
        val bytes = fetch("$BASE/${manifest.file}", manifest.size, onProgress)
        if (bytes.size.toLong() != manifest.size) throw PackImportException("下載不完整，請再試一次")
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        if (!digest.equals(manifest.sha256, ignoreCase = true)) throw PackImportException("檔案校驗失敗，請再試一次")
        DownloadResult.Installed(store.import(ByteArrayInputStream(bytes)))
    }

    // shortcut: buffers the whole pack in memory (~30 MB); stream to a temp file if packs grow past ~100 MB.
    private fun fetch(url: String, expected: Long = -1, onProgress: (Float) -> Unit = {}): ByteArray {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        conn.instanceFollowRedirects = true
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                throw PackImportException("下載失敗（HTTP ${conn.responseCode}），公開內容包可能尚未發佈")
            }
            val out = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buf = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    total += n
                    if (expected > 0) {
                        if (total > expected) throw PackImportException("檔案大小與清單不符")
                        onProgress(total.toFloat() / expected)
                    }
                }
            }
            return out.toByteArray()
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        const val BASE = "https://github.com/ryutasu/kotonoha-jlpt/releases/download/pack-latest"
    }
}
