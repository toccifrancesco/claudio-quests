package dev.claudio.quests

import android.app.Application
import android.content.ContentResolver
import dev.claudio.quests.data.QuestDatabase
import dev.claudio.quests.data.QuestRepository
import dev.claudio.quests.data.SettingsRepository

/** Hand-rolled dependency container: the app is small enough not to need a DI framework. */
class AppContainer(app: Application) {
    val quests = QuestRepository(QuestDatabase.create(app))
    val settings = SettingsRepository(app)
    val contentResolver: ContentResolver = app.contentResolver
}

class QuestsApp : Application() {
    val container by lazy { AppContainer(this) }
}
