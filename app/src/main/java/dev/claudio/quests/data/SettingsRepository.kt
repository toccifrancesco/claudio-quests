package dev.claudio.quests.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.claudio.quests.domain.DateStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class QuestsSettings(
    /** ARGB. */
    val mainColor: Long = DEFAULT_MAIN,
    val sideColor: Long = DEFAULT_SIDE,
    val factColor: Long = DEFAULT_FACT,
    val dateStyle: DateStyle = DateStyle.Default,
    /** A quest marked done slides down under the open ones. */
    val sinkDone: Boolean = true,
) {
    companion object {
        const val DEFAULT_MAIN = 0xFF2E6BFF
        const val DEFAULT_SIDE = 0xFFFF2BD6
        const val DEFAULT_FACT = 0xFFFFD400
    }
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(context: Context) {
    private val store = context.applicationContext.dataStore

    private object Keys {
        val main = longPreferencesKey("main_color")
        val side = longPreferencesKey("side_color")
        val fact = longPreferencesKey("fact_color")
        val dateStyle = stringPreferencesKey("date_style")
        val sinkDone = booleanPreferencesKey("sink_done")
    }

    val settings: Flow<QuestsSettings> = store.data.map { p ->
        QuestsSettings(
            mainColor = p[Keys.main] ?: QuestsSettings.DEFAULT_MAIN,
            sideColor = p[Keys.side] ?: QuestsSettings.DEFAULT_SIDE,
            factColor = p[Keys.fact] ?: QuestsSettings.DEFAULT_FACT,
            dateStyle = DateStyle.fromName(p[Keys.dateStyle]),
            sinkDone = p[Keys.sinkDone] ?: true,
        )
    }

    suspend fun setColor(type: QuestType, argb: Long) {
        val key = when (type) {
            QuestType.MAIN -> Keys.main
            QuestType.SIDE -> Keys.side
            QuestType.FACT -> Keys.fact
        }
        store.edit { it[key] = argb }
    }

    suspend fun setSinkDone(on: Boolean) {
        store.edit { it[Keys.sinkDone] = on }
    }

    suspend fun setDateStyle(style: DateStyle) {
        store.edit { it[Keys.dateStyle] = style.name }
    }

    /** Puts a backup's choices where none was made here ([Keepsake.joined]). */
    suspend fun join(back: String) {
        val s = Keepsake.joined(settings.first(), back)
        store.edit {
            it[Keys.main] = s.mainColor
            it[Keys.side] = s.sideColor
            it[Keys.fact] = s.factColor
            it[Keys.dateStyle] = s.dateStyle.name
            it[Keys.sinkDone] = s.sinkDone
        }
    }

    suspend fun resetColors() {
        store.edit {
            it.remove(Keys.main)
            it.remove(Keys.side)
            it.remove(Keys.fact)
        }
    }
}
