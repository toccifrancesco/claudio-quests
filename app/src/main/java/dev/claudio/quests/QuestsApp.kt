package dev.claudio.quests

import android.app.Application
import android.content.ContentResolver
import dev.claudio.quests.data.QuestDatabase
import dev.claudio.quests.data.QuestRepository
import dev.claudio.quests.data.SettingsRepository
import dev.claudio.quests.share.ShareProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch

/** Hand-rolled dependency container: the app is small enough not to need a DI framework. */
class AppContainer(app: Application) {
    val quests = QuestRepository(QuestDatabase.create(app))
    val settings = SettingsRepository(app)
    val contentResolver: ContentResolver = app.contentResolver
}

class QuestsApp : Application() {
    val container by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        // Tell the launcher whenever what it shows may have changed: a quest, or a color.
        MainScope().launch(Dispatchers.Default) {
            val colors = container.settings.settings
                .map { Triple(it.mainColor, it.sideColor, it.factColor) }
                .distinctUntilChanged()
                .drop(1)
                .map { }
            merge(container.quests.changes, colors).collect {
                contentResolver.notifyChange(ShareProvider.TODAY, null)
            }
        }
    }
}
