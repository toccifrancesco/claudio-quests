package dev.claudio.cloud

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface CloudState {
    /** Turned off in the launcher, or no launcher. */
    data object Off : CloudState
    data object Working : CloudState
    data class Saved(val at: Long) : CloudState
    data class Trouble(val text: String) : CloudState
    /** On in the launcher, but this app is left out. */
    data object Out : CloudState
    /** There is a backup from another phone, or from before the app was installed again: the user says what to do. */
    data class Another(val listing: Listing) : CloudState { val at: Long get() = listing.entries.values.maxOfOrNull { it.now.savedAt } ?: 0 }
}

/**
 * The whole of an app's side: say when it opens, changes and closes, what it holds, and how to put it back. Saves only while the app
 * is in use. [parts] is all it can save, each with its switch. [apply] runs on the backup's own thread, gets files already checked, some
 * perhaps missing (switched off), and must not lose what is there.
 * With [isEmpty] an app that has nothing yet takes its backup back by itself.
 */
class AppBackup(
    context: Context, private val app: String,
    val parts: List<Part>, private val apply: (Map<String, File>) -> Unit, private val isEmpty: () -> Boolean,
) {
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor { Thread(it, "backup") }
    private val link = CloudLink(context)
    private val dir = File(context.noBackupFilesDir, "cloud")
    private val _state = MutableStateFlow<CloudState>(CloudState.Off)
    val state = _state.asStateFlow()
    /** What the backup page shows: the same as in the launcher. Null with the backup off. */
    private val _panel = MutableStateFlow<Panel?>(null)
    val panel = _panel.asStateFlow()

    private var waiting = false
    private val soon = Runnable { run() }
    private fun runIn(ms: Long) { main.removeCallbacks(soon); waiting = true; main.postDelayed(soon, ms) }

    /** On the main thread, these four. */
    fun opened() { io.execute { refresh() }; runIn(1_500) }
    /** A switch of the panel: a part's id, or [Choices.WHOLE]. */
    fun choose(id: String, on: Boolean) {
        _panel.value = _panel.value?.let { it.copy(choices = it.choices.with(id, on)) }
        io.execute { refresh(id to on) }
        changed()
    }
    fun changed() = runIn(QUIET)
    fun left() { if (waiting) run() }

    private fun refresh(change: Pair<String, Boolean>? = null): Panel? = runCatching { link.panel(parts, change) }.getOrNull().also { _panel.value = it }

    /** [sure]: the user asked, so look at Dropbox even if nothing is new here. */
    fun run(sure: Boolean = false) {
        main.removeCallbacks(soon)
        waiting = false
        work { b, items ->
            when (val out = b.run(items, sure)) {
                is Outcome.Done -> CloudState.Saved(System.currentTimeMillis())
                is Outcome.Another -> if (isEmpty() && b.restore(File(dir, "back"), apply) != null) CloudState.Saved(System.currentTimeMillis()) else CloudState.Another(out.listing)
            }
        }
    }

    /** The backup's things come back, next to the ones here; then all of them are saved. */
    fun bringBack() = work { b, _ ->
        b.restore(File(dir, "back"), apply)
        b.run(chosen())
        CloudState.Saved(System.currentTimeMillis())
    }

    /** Only the things here go on. What was in the backup stays there thirty days. */
    fun keepMine() = work { b, items ->
        b.takeOver()
        b.run(items)
        CloudState.Saved(System.currentTimeMillis())
    }

    private fun chosen(): List<Item> = _panel.value?.choices.let { c -> parts.filter { c != null && c.has(it) }.flatMap { it.items() } }

    private fun work(f: (Backup, List<Item>) -> CloudState) = io.execute {
        val before = _state.value
        val next = try {
            val panel = refresh()
            val pass = if (panel == null) null else link.ask()
            if (panel == null || pass == null) CloudState.Off else {
                if (before !is CloudState.Saved) _state.value = CloudState.Working
                val b = Backup(app, pass.key, link.remote(pass), File(dir, "mine"))
                // Left out: what was there starts its thirty days. Another phone's backup is not touched, nor asked about.
                if (!panel.choices.whole) { b.run(emptyList()); CloudState.Out } else f(b, chosen())
            }
        } catch (e: Exception) {
            Log.w("Cloud", "Backup", e)
            CloudState.Trouble(said(e))
        }
        _state.value = next
        when (next) {
            is CloudState.Saved -> link.tell(next.at, null)
            is CloudState.Trouble -> link.tell(0, next.text)
            CloudState.Out -> link.tell(0, null)
            is CloudState.Another -> link.tell(0, "Open its settings: there is a backup from before")
            else -> {}
        }
        refresh()
    }

    private companion object { const val QUIET = 10_000L }
}
