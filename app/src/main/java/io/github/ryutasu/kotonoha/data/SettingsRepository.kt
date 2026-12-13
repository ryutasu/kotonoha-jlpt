package io.github.ryutasu.kotonoha.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

data class Settings(
    val dailyNew: Int = 20,
    /** JLPT levels to draw new words from, 5 = N5. */
    val levels: Set<Int> = setOf(5),
    /** Level the user is aiming for, shown on the Today screen. */
    val targetLevel: Int = 5,
    val autoSpeak: Boolean = true,
    /** New grammar patterns per day; 0 turns grammar study off. */
    val dailyNewGrammar: Int = 2,
)

private val Context.dataStore by preferencesDataStore("settings")

@Singleton
class SettingsRepository @Inject constructor(@ApplicationContext private val context: Context) {
    private object Keys {
        val dailyNew = intPreferencesKey("daily_new")
        val levels = stringPreferencesKey("levels")
        val targetLevel = intPreferencesKey("target_level")
        val autoSpeak = booleanPreferencesKey("auto_speak")
        val dailyNewGrammar = intPreferencesKey("daily_new_grammar")
    }

    val settings: Flow<Settings> = context.dataStore.data.map { it.toSettings() }

    suspend fun current(): Settings = settings.first()

    suspend fun update(transform: (Settings) -> Settings) {
        context.dataStore.edit { prefs ->
            val s = transform(prefs.toSettings())
            prefs[Keys.dailyNew] = s.dailyNew.coerceIn(0, 200)
            prefs[Keys.levels] = s.levels.filter { it in 1..5 }.joinToString(",")
            prefs[Keys.targetLevel] = s.targetLevel.coerceIn(1, 5)
            prefs[Keys.autoSpeak] = s.autoSpeak
            prefs[Keys.dailyNewGrammar] = s.dailyNewGrammar.coerceIn(0, 20)
        }
    }

    fun asMap(s: Settings): Map<String, String> = mapOf(
        "daily_new" to s.dailyNew.toString(),
        "levels" to s.levels.joinToString(","),
        "target_level" to s.targetLevel.toString(),
        "auto_speak" to s.autoSpeak.toString(),
        "daily_new_grammar" to s.dailyNewGrammar.toString(),
    )

    fun fromMap(m: Map<String, String>): Settings {
        val d = Settings()
        return Settings(
            dailyNew = m["daily_new"]?.toIntOrNull() ?: d.dailyNew,
            levels = m["levels"]?.let(::parseLevels) ?: d.levels,
            targetLevel = m["target_level"]?.toIntOrNull() ?: d.targetLevel,
            autoSpeak = m["auto_speak"]?.toBooleanStrictOrNull() ?: d.autoSpeak,
            dailyNewGrammar = m["daily_new_grammar"]?.toIntOrNull() ?: d.dailyNewGrammar,
        )
    }

    private fun Preferences.toSettings(): Settings {
        val d = Settings()
        return Settings(
            dailyNew = this[Keys.dailyNew] ?: d.dailyNew,
            levels = this[Keys.levels]?.let(::parseLevels) ?: d.levels,
            targetLevel = this[Keys.targetLevel] ?: d.targetLevel,
            autoSpeak = this[Keys.autoSpeak] ?: d.autoSpeak,
            dailyNewGrammar = this[Keys.dailyNewGrammar] ?: d.dailyNewGrammar,
        )
    }

    private fun parseLevels(s: String): Set<Int> = s.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..5 }.toSet()
}
