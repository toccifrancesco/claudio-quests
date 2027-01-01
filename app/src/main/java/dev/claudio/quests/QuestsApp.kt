package dev.claudio.quests

import android.app.Application
import android.content.ContentResolver
import dev.claudio.cloud.AppBackup
import dev.claudio.cloud.Item
import dev.claudio.cloud.Kind
import dev.claudio.cloud.Part
import dev.claudio.quests.data.Keepsake
import dev.claudio.quests.data.QuestCsv
import dev.claudio.quests.data.QuestDatabase
import dev.claudio.quests.data.QuestRepository
import dev.claudio.quests.data.SettingsRepository
import dev.claudio.quests.share.ShareProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** Hand-rolled dependency container: the app is small enough not to need a DI framework. */
class AppContainer(app: Application) {
    val quests = QuestRepository(QuestDatabase.create(app))
    val settings = SettingsRepository(app)
    val contentResolver: ContentResolver = app.contentResolver

    /** The suite's cloud backup, if it is on in the launcher. */
    val backup = AppBackup(
        app, "quests",
        parts = listOf(
            Part("quests", "Quests", "All of them, days and notes included") { listOf(Item("quests.csv", Kind.Data, QuestCsv.encode(runBlocking { quests.all() }).encodeToByteArray())) },
            Part("settings", "Colors and settings", "The three colors, date format, done quests") { listOf(Item("settings", Kind.Look, Keepsake.encode(runBlocking { settings.settings.first() }).encodeToByteArray())) },
        ),
        apply = { files ->
            // Read before anything is written: a file that doesn't make sense changes nothing here.
            val back = files["quests.csv"]?.let { QuestCsv.decode(it.readText()) }
            runBlocking {
                if (back != null) quests.join(back)
                files["settings"]?.let { settings.join(it.readText()) }
            }
        },
        isEmpty = { runBlocking { quests.count() == 0 } },
    )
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
        MainScope().launch {
            merge(container.quests.changes, container.settings.settings.drop(1).map { }).collect { container.backup.changed() }
        }
    }
}
