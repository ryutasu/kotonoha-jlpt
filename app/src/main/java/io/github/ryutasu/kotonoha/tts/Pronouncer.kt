package io.github.ryutasu.kotonoha.tts

import android.media.MediaDataSource
import android.media.MediaPlayer
import io.github.ryutasu.kotonoha.core.vocab.VocabCard
import io.github.ryutasu.kotonoha.core.vocab.VocabExample
import io.github.ryutasu.kotonoha.data.PackStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single entry point for pronunciation: plays the clip from an installed audio pack
 * (docs/content-pack.md §4.7.1), otherwise the phone's TTS.
 */
@Singleton
class Pronouncer @Inject constructor(private val tts: JapaneseTts, private val store: PackStore) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: MediaPlayer? = null

    val ttsStatus: StateFlow<TtsStatus> = tts.status

    /** Whether anything can be played: an audio pack is installed or TTS is ready. */
    val canSpeak: StateFlow<Boolean> = combine(tts.status, store.packs) { status, packs ->
        status == TtsStatus.Ready || packs.any { it.mediaCount > 0 }
    }.stateIn(scope, SharingStarted.Eagerly, false)

    fun speak(card: VocabCard) = play(
        keys = card.sections.flatMap { it.senses }.map { "vocab:${it.vocabKey}" },
        fallback = card.reading.ifEmpty { card.headword },
    )

    fun speak(vocabKey: String, example: VocabExample) =
        play(listOf("vocab_example:$vocabKey#${example.ord}"), fallback = example.ja)

    /** Text with no recording of its own, e.g. a synonym-note example: always TTS. */
    fun speak(text: String) = play(emptyList(), text)

    /** A listening item: the recording from an audio pack, otherwise the script read turn by turn with TTS. */
    fun speakScript(mediaKeys: List<String>, turns: List<String>) {
        scope.launch {
            stop()
            val clip = mediaKeys.firstNotNullOfOrNull { store.media(it) }
            if (clip == null || !playClip(clip)) tts.speakTurns(turns)
        }
    }

    private fun play(keys: List<String>, fallback: String) {
        scope.launch {
            stop()
            val clip = keys.firstNotNullOfOrNull { store.media(it) }
            if (clip == null || !playClip(clip)) tts.speak(fallback)
        }
    }

    private fun playClip(clip: ByteArray): Boolean {
        val mp = MediaPlayer()
        return try {
            mp.setDataSource(BytesSource(clip))
            mp.setOnCompletionListener { it.release(); if (player === it) player = null }
            mp.prepare() // in-memory clip, so this is quick
            mp.start()
            player = mp
            true
        } catch (e: Exception) {
            mp.release()
            false
        }
    }

    fun stop() {
        player?.release()
        player = null
        tts.stop()
    }

    private class BytesSource(private val bytes: ByteArray) : MediaDataSource() {
        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (position >= bytes.size) return -1
            val n = minOf(size, bytes.size - position.toInt())
            System.arraycopy(bytes, position.toInt(), buffer, offset, n)
            return n
        }

        override fun getSize(): Long = bytes.size.toLong()
        override fun close() = Unit
    }
}
