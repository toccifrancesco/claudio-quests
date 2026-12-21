package dev.claudio.quests.share

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import dev.claudio.quests.QuestsApp
import dev.claudio.quests.data.DayMarker
import dev.claudio.quests.data.QuestsSettings
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * Today in numbers, for the claudio launcher (dashboard and lock-screen wallpaper): how many
 * quests and facts there are, how many are done, and the colors picked in settings. Never any
 * text of a quest.
 *
 * Read-only, and only for apps signed with the same key (see the permission in the manifest).
 * [TODAY] always has exactly one row; observers are told whenever a quest or a color changes, but
 * not at midnight: the "day" column says which day the row is about.
 */
class ShareProvider : ContentProvider() {
    override fun onCreate() = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? {
        if (uri != TODAY) return null
        val container = (requireNotNull(context).applicationContext as QuestsApp).container
        val today = LocalDate.now()
        // Queries come in on a binder thread, so waiting here is fine.
        val (marker, settings) = runBlocking {
            container.quests.markers(today, today).first().firstOrNull() to container.settings.settings.first()
        }
        val row = todayRow(today, marker, settings)
        return MatrixCursor(row.keys.toTypedArray(), 1).apply {
            addRow(row.values.toTypedArray())
            setNotificationUri(requireNotNull(context).contentResolver, TODAY)
        }
    }

    override fun getType(uri: Uri): String? =
        if (uri == TODAY) "vnd.android.cursor.item/vnd.dev.claudio.quests.today" else null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException("Read-only")

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("Read-only")

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("Read-only")

    companion object {
        val TODAY: Uri = Uri.parse("content://dev.claudio.quests.share/today")
    }
}

/** The row's columns and values, in order. Colors are ARGB, true is 1; a day with nothing has no [marker]. */
fun todayRow(day: LocalDate, marker: DayMarker?, settings: QuestsSettings): Map<String, Any> = linkedMapOf(
    "day" to day.toString(),
    "main" to (marker?.main ?: 0),
    "main_done" to (marker?.mainDone ?: 0),
    "side" to (marker?.side ?: 0),
    "side_done" to (marker?.sideDone ?: 0),
    "facts" to (marker?.facts ?: 0),
    "facts_done" to (marker?.factsDone ?: 0),
    "cleared" to (if (marker?.cleared == true) 1 else 0),
    "main_color" to settings.mainColor.toInt(),
    "side_color" to settings.sideColor.toInt(),
    "fact_color" to settings.factColor.toInt(),
)
