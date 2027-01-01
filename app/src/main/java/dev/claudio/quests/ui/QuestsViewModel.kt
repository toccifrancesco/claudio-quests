package dev.claudio.quests.ui

import dev.claudio.cloud.CloudState
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.claudio.quests.AppContainer
import dev.claudio.quests.data.QuestsSettings
import dev.claudio.quests.data.DayMarker
import dev.claudio.quests.data.Quest
import dev.claudio.quests.data.QuestCsv
import dev.claudio.quests.data.QuestType
import dev.claudio.quests.domain.DateStyle
import dev.claudio.quests.domain.MonthGrid
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DayQuests(
    /** The day these lists belong to (null before the first load). */
    val date: LocalDate? = null,
    val main: List<Quest> = emptyList(),
    val side: List<Quest> = emptyList(),
    val facts: List<Quest> = emptyList(),
) {
    fun of(type: QuestType) = when (type) {
        QuestType.MAIN -> main
        QuestType.SIDE -> side
        QuestType.FACT -> facts
    }

    /** No main or side quests (facts live in their own drawer). */
    val noQuests get() = main.isEmpty() && side.isEmpty()

    /**
     * Nothing left to do: every main and side quest is done. Facts don't need to be done.
     * - today and past days: the day has at least one quest or fact (only facts is cleared);
     * - future days: the day has quests and all were finished early (only facts is not).
     */
    fun cleared(today: LocalDate): Boolean {
        if (!(main + side).all { it.done }) return false
        val future = date != null && date > today
        return if (future) !noQuests else (main.size + side.size + facts.size) > 0
    }
}

/** What the quest editor overlay is showing, if anything. */
sealed interface EditorState {
    data object Closed : EditorState
    data object New : EditorState
    data class Existing(val quest: Quest) : EditorState
}

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class QuestsViewModel(private val container: AppContainer) : ViewModel() {
    private val quests = container.quests
    private val settingsRepo = container.settings

    private val _today = MutableStateFlow(LocalDate.now())
    val today: StateFlow<LocalDate> = _today.asStateFlow()

    private val _selected = MutableStateFlow(_today.value)
    val selected: StateFlow<LocalDate> = _selected.asStateFlow()

    private val _month = MutableStateFlow(YearMonth.from(_today.value))
    val month: StateFlow<YearMonth> = _month.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _editor = MutableStateFlow<EditorState>(EditorState.Closed)
    val editor: StateFlow<EditorState> = _editor.asStateFlow()

    /** The last trashed quest, while its "undo" is still on offer. */
    private val _trashed = MutableStateFlow<Quest?>(null)
    val trashed: StateFlow<Quest?> = _trashed.asStateFlow()
    private var trashJob: Job? = null

    /** One-line status shown in settings after an export or restore. */
    private val _backupMessage = MutableStateFlow<String?>(null)
    val backupMessage: StateFlow<String?> = _backupMessage.asStateFlow()

    val settings: StateFlow<QuestsSettings> =
        settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, QuestsSettings())

    val markers: StateFlow<Map<LocalDate, DayMarker>> = _month
        .flatMapLatest { ym ->
            val days = MonthGrid.days(ym)
            quests.markers(days.first(), days.last())
        }
        .map { list -> list.associateBy { LocalDate.ofEpochDay(it.epochDay) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val day: StateFlow<DayQuests> = _selected
        .flatMapLatest { date ->
            quests.day(date).map { list ->
                DayQuests(
                    date = date,
                    main = list.filter { it.type == QuestType.MAIN },
                    side = list.filter { it.type == QuestType.SIDE },
                    facts = list.filter { it.type == QuestType.FACT },
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DayQuests())

    val results: StateFlow<List<Quest>> = _query
        .debounce(120)
        .flatMapLatest { q -> if (q.isBlank()) flowOf(emptyList()) else quests.search(q) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // ---- navigation -------------------------------------------------------------------------

    fun select(date: LocalDate) {
        _selected.value = date
        _month.value = YearMonth.from(date)
    }

    fun showMonth(month: YearMonth) {
        _month.value = month
    }

    fun shiftMonth(by: Long) {
        _month.value = _month.value.plusMonths(by)
    }

    fun goToday() = select(_today.value)

    /** Next (+1) or previous (-1) day. */
    fun shiftDay(by: Long) = select(_selected.value.plusDays(by))

    /** Call when the app comes back to the foreground: the date may have rolled over. */
    fun refreshToday() {
        val now = LocalDate.now()
        val old = _today.value
        if (now == old) return
        _today.value = now
        if (_selected.value == old) select(now)
    }

    fun setQuery(q: String) {
        _query.value = q
    }

    fun openSearchResult(quest: Quest) {
        _query.value = ""
        select(quest.date)
    }

    // ---- editor -----------------------------------------------------------------------------

    fun newQuest() {
        _editor.value = EditorState.New
    }

    fun openQuest(quest: Quest) {
        _editor.value = EditorState.Existing(quest)
    }

    /**
     * Closes the editor. [type] is where the card was slid to, or null when it was closed
     * any other way (back / tap outside): a new quest is then discarded, an existing one
     * keeps its type and saves its edits. [date] is the day it should belong to (the
     * editor lets you move it).
     */
    fun closeEditor(title: String, body: String, type: QuestType?, date: LocalDate) {
        val state = _editor.value
        _editor.value = EditorState.Closed
        val hasContent = title.isNotBlank() || body.isNotBlank()
        val sink = settings.value.sinkDone
        viewModelScope.launch {
            when (state) {
                EditorState.Closed -> Unit
                EditorState.New ->
                    if (type != null && hasContent) quests.add(date, type, title.trim(), body.trimEnd(), sink)
                is EditorState.Existing ->
                    quests.edit(state.quest, title.trim(), body.trimEnd(), type ?: state.quest.type, date, sink)
            }
        }
    }

    // ---- list actions -----------------------------------------------------------------------

    fun toggleDone(quest: Quest) = launch { quests.toggleDone(quest, settings.value.sinkDone) }

    fun convert(quest: Quest) = launch { quests.convert(quest, settings.value.sinkDone) }

    fun reorder(type: QuestType, orderedIds: List<Long>) = launch {
        quests.reorder(day.value.of(type), orderedIds)
    }

    fun trash(quest: Quest) {
        launch { quests.delete(quest) }
        _trashed.value = quest
        trashJob?.cancel()
        trashJob = viewModelScope.launch {
            delay(4_000)
            _trashed.value = null
        }
    }

    fun undoTrash() {
        val quest = _trashed.value ?: return
        trashJob?.cancel()
        _trashed.value = null
        launch { quests.restore(quest) }
    }

    // ---- settings ---------------------------------------------------------------------------

    fun setColor(type: QuestType, argb: Long) = launch { settingsRepo.setColor(type, argb) }

    fun resetColors() = launch { settingsRepo.resetColors() }

    fun setDateStyle(style: DateStyle) = launch { settingsRepo.setDateStyle(style) }

    fun setSinkDone(on: Boolean) = launch { settingsRepo.setSinkDone(on) }

    fun clearBackupMessage() {
        _backupMessage.value = null
    }

    fun exportCsv(uri: Uri) = launch {
        _backupMessage.value = runCatching {
            val all = quests.all()
            withContext(Dispatchers.IO) {
                container.contentResolver.openOutputStream(uri, "wt")!!.use { out ->
                    out.write(QuestCsv.encode(all).toByteArray(Charsets.UTF_8))
                }
            }
            "Exported ${all.size} quests"
        }.getOrElse { "Export failed: ${it.message}" }
    }

    /** Reads [uri] first and only then replaces everything, so a bad file never wipes data. */
    fun restoreCsv(uri: Uri) = launch {
        _backupMessage.value = runCatching {
            val text = withContext(Dispatchers.IO) {
                container.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
            }
            val parsed = QuestCsv.decode(text)
            quests.replaceAll(parsed)
            "Restored ${parsed.size} quests"
        }.getOrElse { "Restore failed: ${it.message}" }
    }

    val cloud: StateFlow<CloudState> = container.backup.state

    val backup = container.backup

    fun bringBack() = container.backup.bringBack()

    fun keepMine() = container.backup.keepMine()

    suspend fun questCount(): Int = quests.count()

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    companion object {
        fun factory(container: AppContainer) = viewModelFactory {
            initializer { QuestsViewModel(container) }
        }
    }
}
