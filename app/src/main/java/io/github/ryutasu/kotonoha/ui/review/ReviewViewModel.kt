package io.github.ryutasu.kotonoha.ui.review

import io.github.ryutasu.kotonoha.core.synonym.SynonymEntry
import io.github.ryutasu.kotonoha.data.SynonymRepository

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.ryutasu.kotonoha.core.fsrs.FsrsScheduler
import io.github.ryutasu.kotonoha.core.fsrs.Rating
import io.github.ryutasu.kotonoha.core.vocab.VocabCard
import io.github.ryutasu.kotonoha.data.SettingsRepository
import io.github.ryutasu.kotonoha.data.StudyRepository
import io.github.ryutasu.kotonoha.core.vocab.VocabExample
import io.github.ryutasu.kotonoha.tts.Pronouncer
import io.github.ryutasu.kotonoha.tts.TtsStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface ReviewUi {
    data object Loading : ReviewUi
    data class Showing(
        val card: VocabCard,
        val isNew: Boolean,
        val revealed: Boolean,
        val intervals: Map<Rating, String>,
        val done: Int,
        val synonyms: List<SynonymEntry> = emptyList(),
    ) : ReviewUi
    data class Finished(val done: Int) : ReviewUi
}

@HiltViewModel
class ReviewViewModel @Inject constructor(
    private val repo: StudyRepository,
    private val settings: SettingsRepository,
    private val pronouncer: Pronouncer,
    private val synonyms: SynonymRepository,
) : ViewModel() {
    private val _ui = MutableStateFlow<ReviewUi>(ReviewUi.Loading)
    val ui: StateFlow<ReviewUi> = _ui
    val ttsStatus: StateFlow<TtsStatus> = pronouncer.ttsStatus
    val canSpeak: StateFlow<Boolean> = pronouncer.canSpeak

    private var done = 0
    private var shownAt = 0L
    private var busy = false

    init { loadNext() }

    fun reveal() {
        val s = _ui.value as? ReviewUi.Showing ?: return
        if (s.revealed) return
        _ui.value = s.copy(revealed = true)
        viewModelScope.launch { if (settings.current().autoSpeak) speak() }
    }

    fun speak() {
        val s = _ui.value as? ReviewUi.Showing ?: return
        pronouncer.speak(s.card)
    }

    fun speakExample(vocabKey: String, example: VocabExample) = pronouncer.speak(vocabKey, example)

    fun answer(rating: Rating) {
        val s = _ui.value as? ReviewUi.Showing ?: return
        if (!s.revealed || busy) return
        busy = true
        viewModelScope.launch {
            repo.answer(s.card.mergeKey, rating, System.currentTimeMillis() - shownAt)
            done++
            loadNext()
        }
    }

    private fun loadNext() {
        viewModelScope.launch {
            // Skip keys whose pack was removed; their progress is kept until the pack returns.
            val skipped = HashSet<String>()
            while (true) {
                val next = repo.next(skipped)
                if (next == null) {
                    _ui.value = ReviewUi.Finished(done)
                    break
                }
                val card = repo.card(next.key)
                if (card == null) { skipped += next.key; continue }
                val now = System.currentTimeMillis()
                val preview = repo.scheduler.preview(repo.fsrsCard(next.key), now)
                shownAt = now
                _ui.value = ReviewUi.Showing(
                    card = card,
                    isNew = next.isNew,
                    revealed = false,
                    intervals = preview.mapValues { (_, c) -> formatInterval(c.dueMillis - now) },
                    done = done,
                    synonyms = synonyms.forWord(card.mergeKey),
                )
                break
            }
            busy = false
        }
    }

    companion object {
        fun formatInterval(millis: Long): String {
            val minutes = millis / 60_000
            val days = millis / FsrsScheduler.DAY
            return when {
                minutes < 60 -> "${minutes.coerceAtLeast(1)} 分鐘"
                minutes < 24 * 60 -> "${minutes / 60} 小時"
                days < 31 -> "$days 天"
                days < 365 -> "${days / 30} 個月"
                else -> "%.1f 年".format(days / 365.0)
            }
        }
    }
}
