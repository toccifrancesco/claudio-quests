package dev.claudio.quests.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.claudio.design.TeColors

@Composable
fun QuestsRoot(vm: QuestsViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var showSettings by rememberSaveable { mutableStateOf(false) }

    CompositionLocalProvider(LocalQuestPalette provides QuestPalette.from(settings)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(TeColors.Black)
                .windowInsetsPadding(WindowInsets.systemBars)
                .padding(horizontal = 12.dp),
        ) {
            if (showSettings) {
                val message by vm.backupMessage.collectAsStateWithLifecycle()
                SettingsScreen(vm, settings, message, onBack = { showSettings = false; vm.clearBackupMessage() })
            } else {
                QuestsScreen(vm, onSettings = { showSettings = true })
            }
        }
    }
}

@Composable
private fun QuestsScreen(vm: QuestsViewModel, onSettings: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val month by vm.month.collectAsStateWithLifecycle()
    val markers by vm.markers.collectAsStateWithLifecycle()
    val day by vm.day.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    val editor by vm.editor.collectAsStateWithLifecycle()
    val trashed by vm.trashed.collectAsStateWithLifecycle()
    val drag = remember { BoardDragState() }
    var factsOpen by rememberSaveable { mutableStateOf(false) }
    val actions = remember(vm) {
        BoardActions(
            onNew = vm::newQuest,
            onOpen = vm::openQuest,
            onToggleDone = vm::toggleDone,
            onConvert = vm::convert,
            onReorder = vm::reorder,
            onTrash = vm::trash,
            onToday = vm::goToday,
            onShiftDay = vm::shiftDay,
            sinkDone = { vm.settings.value.sinkDone },
        )
    }

    BackHandler(enabled = query.isNotEmpty()) { vm.setQuery("") }

    var screenCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var drawerCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val searching = query.isNotEmpty()
    val closeOnTouchOutside by rememberUpdatedState(factsOpen && !searching && editor == EditorState.Closed)

    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { screenCoords = it }
            // While the facts drawer is open, a touch that starts anywhere outside it closes
            // the drawer and does nothing else. Runs before the children see the touch.
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val screen = screenCoords
                    val drawer = drawerCoords
                    if (!closeOnTouchOutside || screen == null || drawer == null || !drawer.isAttached) {
                        return@awaitEachGesture
                    }
                    if (screen.localBoundingBoxOf(drawer).contains(down.position)) return@awaitEachGesture
                    down.consume()
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                    factsOpen = false
                }
            },
    ) {
        Column(Modifier.fillMaxSize()) {
            // Top 2/5: search + month grid. While searching, results take the whole screen.
            // The top bar keeps the same slot in both modes so the search field keeps focus.
            Column(Modifier.weight(2f).fillMaxWidth()) {
                TopBar(query, vm::setQuery, month, settings.dateStyle, vm::showMonth, vm::goToday, onSettings)
                if (searching) {
                    SearchResults(
                        query = query,
                        results = results,
                        dateStyle = settings.dateStyle,
                        onOpen = vm::openSearchResult,
                        modifier = Modifier.weight(1f).fillMaxWidth().imePadding(),
                    )
                } else {
                    MonthView(
                        month = month,
                        selected = selected,
                        today = today,
                        markers = markers,
                        onSelect = vm::select,
                        onShift = vm::shiftMonth,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                }
            }
            if (!searching) {
                // Bottom 3/5: the selected day's quests.
                QuestBoard(
                    date = selected,
                    today = today,
                    quests = day,
                    dateStyle = settings.dateStyle,
                    drag = drag,
                    actions = actions,
                    factsOpen = factsOpen,
                    onFactsOpenChange = { factsOpen = it },
                    onDrawerPlaced = { drawerCoords = it },
                    modifier = Modifier.weight(3f).fillMaxWidth(),
                )
            }
        }

        AnimatedVisibility(
            visible = drag.isDragging,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            TrashZone(drag)
        }

        AnimatedVisibility(
            visible = trashed != null && !drag.isDragging,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            UndoBar(onUndo = vm::undoTrash)
        }

        QuestEditor(
            state = editor,
            defaultDate = selected,
            today = today,
            dateStyle = settings.dateStyle,
            onClose = vm::closeEditor,
        )
    }
}
