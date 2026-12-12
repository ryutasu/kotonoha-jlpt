package io.github.ryutasu.kotonoha.tts

import io.github.ryutasu.kotonoha.core.vocab.VocabCard
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single entry point for pronunciation. Audio packs (media table + audio_media_key, spec pending)
 * will plug in here: play the recorded file when one exists, otherwise fall back to system TTS.
 */
@Singleton
class Pronouncer @Inject constructor(private val tts: JapaneseTts) {
    val ttsStatus: StateFlow<TtsStatus> = tts.status

    fun speak(card: VocabCard) = tts.speak(card.reading.ifEmpty { card.headword })
}
