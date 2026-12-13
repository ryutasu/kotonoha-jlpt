package io.github.ryutasu.kotonoha.tts

import android.content.Context
import android.speech.tts.TextToSpeech
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

enum class TtsStatus { Initializing, Ready, MissingJapanese, Unavailable }

/** Pronunciation through the phone's built-in TTS engine (no audio files ship with the app). */
@Singleton
class JapaneseTts @Inject constructor(@ApplicationContext context: Context) : TextToSpeech.OnInitListener {
    private val _status = MutableStateFlow(TtsStatus.Initializing)
    val status: StateFlow<TtsStatus> = _status

    private val tts = TextToSpeech(context.applicationContext, this)

    override fun onInit(code: Int) {
        _status.value = if (code != TextToSpeech.SUCCESS) {
            TtsStatus.Unavailable
        } else {
            when (tts.setLanguage(Locale.JAPAN)) {
                TextToSpeech.LANG_MISSING_DATA, TextToSpeech.LANG_NOT_SUPPORTED -> TtsStatus.MissingJapanese
                else -> TtsStatus.Ready
            }
        }
    }

    fun speak(text: String) {
        if (_status.value == TtsStatus.Ready) tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, text)
    }

    /** Reads [turns] one after another with a short silence between them, so a dialogue's speaker changes can be heard. */
    fun speakTurns(turns: List<String>, pauseMillis: Long = 800) {
        if (_status.value != TtsStatus.Ready) return
        turns.forEachIndexed { i, t ->
            if (i > 0) tts.playSilentUtterance(pauseMillis, TextToSpeech.QUEUE_ADD, "pause$i")
            tts.speak(t, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "turn$i")
        }
    }

    fun stop() {
        if (_status.value == TtsStatus.Ready) tts.stop()
    }
}
