package dev.claudio.quests.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.claudio.quests.data.Quest
import dev.claudio.quests.data.QuestType
import dev.claudio.quests.domain.DateStyle
import dev.claudio.quests.domain.weekdayShort
import dev.claudio.design.CheckGlyph
import dev.claudio.design.PlusGlyph
import dev.claudio.design.TeButton
import dev.claudio.design.TeColors
import dev.claudio.design.DoneVeil
import dev.claudio.design.TeLabel
import dev.claudio.design.TeShape
import dev.claudio.design.TeType
import dev.claudio.design.TrashGlyph
import dev.claudio.design.quietClickable
import java.time.LocalDate
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.FastOutSlowInEasing
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Shared between the lanes and the trash zone while a card is being dragged. */
@Stable
class BoardDragState {
    var draggingId by mutableStateOf<Long?>(null)
        internal set
    var pointer by mutableStateOf(Offset.Unspecified)
        internal set
    var trashBounds by mutableStateOf<Rect?>(null)

    val isDragging get() = draggingId != null
    val overTrash: Boolean
        get() = draggingId != null && pointer.isSpecified && trashBounds?.contains(pointer) == true
}

class BoardActions(
    val onNew: () -> Unit,
    val onOpen: (Quest) -> Unit,
    val onToggleDone: (Quest) -> Unit,
    val onConvert: (Quest) -> Unit,
    val onReorder: (QuestType, List<Long>) -> Unit,
    val onTrash: (Quest) -> Unit,
    val onToday: () -> Unit,
    /** +1 next day, -1 previous day. */
    val onShiftDay: (Long) -> Unit,
    /** The setting: a quest marked done slides down under the open ones. */
    val sinkDone: () -> Boolean = { false },
)

@Composable
fun QuestBoard(
    date: LocalDate,
    today: LocalDate,
    quests: DayQuests,
    dateStyle: DateStyle,
    drag: BoardDragState,
    actions: BoardActions,
    factsOpen: Boolean,
    onFactsOpenChange: (Boolean) -> Unit,
    onDrawerPlaced: (LayoutCoordinates) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalQuestPalette.current
    val onNew by rememberUpdatedState(actions.onNew)

    val shiftDay by rememberUpdatedState(actions.onShiftDay)
    val swipeThreshold = with(LocalDensity.current) { 56.dp.toPx() }

    // Sideways swipe on empty space changes day (left → next, right → previous, like the
    // month grid). Cards handle their own swipes first and consume them, so a swipe that
    // starts on a card never gets here.
    Column(
        modifier.pointerInput(Unit) {
            var total = 0f
            detectHorizontalDragGestures(
                onDragStart = { total = 0f },
                onDragEnd = {
                    when {
                        total < -swipeThreshold -> shiftDay(1)
                        total > swipeThreshold -> shiftDay(-1)
                    }
                },
                onHorizontalDrag = { change, dx ->
                    total += dx
                    change.consume()
                },
            )
        },
    ) {
        Row(
            Modifier.fillMaxWidth().height(40.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "${date.weekdayShort()} ${dateStyle.format(date)}",
                style = TeType.title,
                color = TeColors.White,
            )
            Spacer(Modifier.weight(1f))
            if (date != today) TeButton("today", actions.onToday, Modifier.height(32.dp))
        }

        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val drawerHeight = maxHeight * 0.5f
            // Slide the day's content in from the side we're moving towards. Keyed on the
            // date, so edits within the same day don't animate.
            AnimatedContent(
                targetState = quests,
                contentKey = { it.date },
                transitionSpec = {
                    val forward = (targetState.date ?: LocalDate.MIN) > (initialState.date ?: LocalDate.MIN)
                    val dir = if (forward) 1 else -1
                    (slideInHorizontally(tween(200)) { it / 5 * dir } + fadeIn(tween(200)))
                        .togetherWith(slideOutHorizontally(tween(200)) { -it / 5 * dir } + fadeOut(tween(120)))
                },
                label = "day",
            ) { dayQuests ->
                Column(Modifier.fillMaxSize()) {
                    QuestLanes(dayQuests, today, palette, drag, actions, onNew, Modifier.weight(1f).fillMaxWidth())
                    FactDrawer(
                        facts = dayQuests.facts,
                        color = palette.fact,
                        open = factsOpen,
                        onOpenChange = onFactsOpenChange,
                        openHeight = drawerHeight,
                        drag = drag,
                        actions = actions,
                        onNew = onNew,
                        onPlaced = onDrawerPlaced,
                    )
                }
            }
        }
    }
}

@Composable
private fun QuestLanes(
    quests: DayQuests,
    today: LocalDate,
    palette: QuestPalette,
    drag: BoardDragState,
    actions: BoardActions,
    onNew: () -> Unit,
    modifier: Modifier,
) {
        // Double-tap anywhere that isn't a card. Cards consume their own taps, so only
        // empty space reaches this detector, and the middle lane is always empty.
        Row(
            modifier.pointerInput(Unit) { detectTapGestures(onDoubleTap = { onNew() }) },
        ) {
            QuestLane(
                type = QuestType.MAIN,
                quests = quests.main,
                color = palette.main,
                drag = drag,
                actions = actions,
                modifier = Modifier.weight(0.38f).fillMaxHeight(),
            )
            MiddleLane(empty = quests.noQuests, cleared = quests.cleared(today), modifier = Modifier.weight(0.24f).fillMaxHeight())
            QuestLane(
                type = QuestType.SIDE,
                quests = quests.side,
                color = palette.side,
                drag = drag,
                actions = actions,
                modifier = Modifier.weight(0.38f).fillMaxHeight(),
            )
        }
}

/**
 * Bottom drawer for the day's facts. Collapsed it's a single "FACT x/y" handle; tap it or
 * swipe it up to open, tap or swipe down to close. A touch anywhere outside it also closes
 * it (handled by the screen, see [QuestsScreen]).
 */
@Composable
private fun FactDrawer(
    facts: List<Quest>,
    color: Color,
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    openHeight: Dp,
    drag: BoardDragState,
    actions: BoardActions,
    onNew: () -> Unit,
    onPlaced: (LayoutCoordinates) -> Unit,
) {
    val height by animateDpAsState(if (open) openHeight else 0.dp, tween(220), label = "drawer")
    val setOpen by rememberUpdatedState(onOpenChange)
    val isOpen by rememberUpdatedState(open)
    val swipe = with(LocalDensity.current) { 24.dp.toPx() }

    Column(Modifier.fillMaxWidth().onGloballyPositioned(onPlaced)) {
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(TeColors.Line))
        Row(
            Modifier
                .fillMaxWidth()
                .height(40.dp)
                .pointerInput(Unit) {
                    var total = 0f
                    detectVerticalDragGestures(
                        onDragStart = { total = 0f },
                        onDragEnd = {
                            if (total < -swipe) setOpen(true) else if (total > swipe) setOpen(false)
                        },
                        onVerticalDrag = { change, dy ->
                            total += dy
                            change.consume()
                        },
                    )
                }
                .quietClickable { setOpen(!isOpen) }
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LaneLabel(QuestType.FACT, facts, color, alert = facts.any { !it.done })
            Spacer(Modifier.width(12.dp))
            TeLabel(if (open) "▼" else "▲")
        }
        if (height > 0.dp) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(height)
                    .pointerInput(Unit) { detectTapGestures(onDoubleTap = { onNew() }) },
            ) {
                QuestLane(
                    type = QuestType.FACT,
                    quests = facts,
                    color = color,
                    drag = drag,
                    actions = actions,
                    showHeader = false,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/** Colored square, uppercase lane name (with an optional red "!"), open/total count. */
@Composable
private fun RowScope.LaneLabel(type: QuestType, quests: List<Quest>, color: Color, alert: Boolean = false) {
    Spacer(Modifier.width(8.dp).height(8.dp).background(color))
    Spacer(Modifier.width(6.dp))
    TeLabel(type.name.lowercase(), color = TeColors.White)
    if (alert) {
        Spacer(Modifier.width(6.dp))
        TeLabel("!", color = TeColors.Alert, style = TeType.title)
    }
    Spacer(Modifier.weight(1f))
    val open = quests.count { !it.done }
    if (quests.isNotEmpty()) TeLabel("$open/${quests.size}")
}

@Composable
private fun MiddleLane(empty: Boolean, cleared: Boolean, modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        if (cleared) {
            // Small and quiet: the day is settled. Sits exactly where the "+" would be
            // (the invisible hint keeps the same layout).
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CheckGlyph()
                Spacer(Modifier.height(8.dp))
                TeLabel("2× tap", color = Color.Transparent)
            }
        } else if (empty) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                PlusGlyph(color = TeColors.Faint)
                Spacer(Modifier.height(8.dp))
                TeLabel("2× tap", color = TeColors.Faint)
            }
        }
    }
}

@Composable
private fun QuestLane(
    type: QuestType,
    quests: List<Quest>,
    color: Color,
    drag: BoardDragState,
    actions: BoardActions,
    modifier: Modifier,
    showHeader: Boolean = true,
) {
    val spacingPx = with(LocalDensity.current) { CardSpacing.toPx() }

    // Order applied locally right after a drop/convert/trash, until the database catches up,
    // so cards don't jump back for a frame.
    var pending by remember { mutableStateOf<List<Long>?>(null) }
    LaunchedEffect(quests) { pending = null }
    val shown = pending?.let { ids -> ids.mapNotNull { id -> quests.firstOrNull { it.id == id } } } ?: quests

    // Card id → (top, height) inside the lane's column; measured before any translation.
    val slots = remember { mutableStateMapOf<Long, Pair<Float, Float>>() }
    // After a done toggle that re-sorts the lane, cards glide from their old place to the new one
    // (only then: a drop or an edit must not animate).
    val moveUntil = remember { longArrayOf(0L) }
    var dragId by remember { mutableStateOf<Long?>(null) }
    var dragDy by remember { mutableFloatStateOf(0f) }

    val from = shown.indexOfFirst { it.id == dragId }
    val target = if (from < 0) -1 else {
        val (top, h) = slots[dragId] ?: (0f to 0f)
        val center = top + h / 2 + dragDy
        shown.count { q -> q.id != dragId && slots[q.id]?.let { (t, hh) -> t + hh / 2 < center } == true }
    }
    val dragHeight = slots[dragId]?.second ?: 0f

    Column(modifier.padding(horizontal = 4.dp)) {
        if (showHeader) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LaneLabel(type, quests, color)
            }
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(CardSpacing),
        ) {
            shown.forEachIndexed { index, quest ->
                key(quest.id) {
                    val isDragged = quest.id == dragId
                    val shift = when {
                        from < 0 || isDragged -> 0f
                        from < target && index in (from + 1)..target -> -(dragHeight + spacingPx)
                        from > target && index in target until from -> dragHeight + spacingPx
                        else -> 0f
                    }
                    QuestCard(
                        quest = quest,
                        color = color,
                        otherColor = LocalQuestPalette.current.of(type.other),
                        isDragged = isDragged,
                        dragDy = if (isDragged) dragDy else 0f,
                        shift = shift,
                        overTrash = isDragged && drag.overTrash,
                        onMeasured = { top, h -> slots[quest.id] = top to h },
                        sinks = actions.sinkDone(),
                        gliding = { SystemClock.uptimeMillis() < moveUntil[0] },
                        onTap = { actions.onOpen(quest) },
                        onToggleDone = { sorted ->
                            if (sorted) moveUntil[0] = SystemClock.uptimeMillis() + 1500
                            actions.onToggleDone(quest)
                        },
                        onConvert = {
                            pending = shown.map { it.id } - quest.id
                            actions.onConvert(quest)
                        },
                        onDragStart = {
                            dragId = quest.id
                            dragDy = 0f
                            drag.draggingId = quest.id
                        },
                        onDrag = { dy, pointer ->
                            // Can't rise above the top of the list (it would be clipped there).
                            val top = slots[quest.id]?.first ?: 0f
                            dragDy = (dragDy + dy).coerceAtLeast(-top)
                            drag.pointer = pointer
                        },
                        onDragEnd = {
                            val ids = shown.map { it.id }
                            if (drag.overTrash) {
                                pending = ids - quest.id
                                actions.onTrash(quest)
                            } else if (from >= 0 && target >= 0 && target != from) {
                                val reordered = ids.toMutableList().apply { removeAt(from); add(target, quest.id) }
                                pending = reordered
                                actions.onReorder(type, reordered)
                            }
                            dragId = null
                            dragDy = 0f
                            drag.draggingId = null
                            drag.pointer = Offset.Unspecified
                        },
                    )
                }
            }
            // Leaves room to drop below the last card and keeps a tappable gap at the bottom.
            Spacer(Modifier.height(96.dp))
        }
    }
}

private val CardSpacing = 6.dp

/** Marking done with "sink" on: the veil comes first, then the card slides to its new place. */
private const val VeilMs = 200
private const val PauseMs = 80
private const val GlideMs = 450

@Composable
private fun QuestCard(
    quest: Quest,
    color: Color,
    otherColor: Color,
    isDragged: Boolean,
    dragDy: Float,
    shift: Float,
    overTrash: Boolean,
    onMeasured: (top: Float, height: Float) -> Unit,
    sinks: Boolean,
    gliding: () -> Boolean,
    onTap: () -> Unit,
    /** true when the lane will be re-sorted, so the cards glide. */
    onToggleDone: (sorted: Boolean) -> Unit,
    onConvert: () -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Float, Offset) -> Unit,
    onDragEnd: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    // For the light tick: the phone ignores Compose's TextHandleMove.
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val swipe = remember { Animatable(0f) }
    var width by remember { mutableFloatStateOf(1f) }
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val animatedShift by animateFloatAsState(shift, spring(stiffness = 600f), label = "shift")
    val lift by animateFloatAsState(if (isDragged) 1f else 0f, tween(120), label = "lift")

    // The veil can go on before the database says done, so it's seen before the card moves.
    var veilAhead by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(quest.done) { veilAhead = null }
    val veil by animateFloatAsState(if (veilAhead ?: quest.done) 1f else 0f, tween(VeilMs), label = "veil")

    // Glide: when the lane re-sorts, the card starts where it was and slides to its new slot.
    val glide = remember { Animatable(0f) }
    val lastTop = remember { floatArrayOf(Float.NaN) }
    // The card that was marked passes over the others on its way.
    var leading by remember { mutableStateOf(false) }

    // Main quests convert by swiping right, side quests by swiping left; facts don't convert.
    val direction = when (quest.type) {
        QuestType.MAIN -> 1f
        QuestType.SIDE -> -1f
        QuestType.FACT -> 0f
    }
    val threshold = width * 0.35f

    val callbacks = rememberCardCallbacks(
        CardGestureCallbacks(
            onTap = onTap,
            onHold = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
            onHoldRelease = {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                if (sinks) {
                    veilAhead = !quest.done
                    leading = true
                    scope.launch {
                        delay((VeilMs + PauseMs).toLong())
                        onToggleDone(true)
                        delay(GlideMs + 600L)
                        leading = false
                    }
                } else {
                    onToggleDone(false)
                }
            },
            onSwipe = { dx ->
                // Full movement toward the conversion side, heavy resistance the other way.
                val v = if (dx * direction > 0) dx else dx * 0.15f
                scope.launch { swipe.snapTo(v) }
            },
            onSwipeEnd = { dx ->
                scope.launch {
                    if (direction != 0f && dx * direction > threshold) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        swipe.animateTo(direction * width * 1.3f, tween(140))
                        onConvert()
                    } else {
                        swipe.animateTo(0f, spring(stiffness = 500f))
                    }
                }
            },
            onDragStart = onDragStart,
            onDrag = onDrag,
            onDragEnd = onDragEnd,
        ),
    )

    val progress = (swipe.value * direction / threshold.coerceAtLeast(1f)).coerceIn(0f, 1f)
    val fill = if (overTrash) TeColors.Signal else lerp(color, otherColor, progress)
    val content = contentOn(fill)

    Box(
        Modifier
            .fillMaxWidth()
            .onPlaced {
                val top = it.positionInParent().y
                val was = lastTop[0]
                lastTop[0] = top
                if (!was.isNaN() && was != top && !isDragged && gliding()) {
                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        glide.snapTo(glide.value + was - top)
                        glide.animateTo(0f, tween(GlideMs, easing = FastOutSlowInEasing))
                    }
                }
                onMeasured(top, it.size.height.toFloat())
            }
            .onSizeChanged { width = it.width.toFloat() }
            .onGloballyPositioned { coords = it }
            .questCardGestures(callbacks) { coords }
            .zIndex(if (isDragged || leading) 1f else 0f)
            .graphicsLayer {
                translationY = if (isDragged) dragDy else animatedShift + glide.value
                translationX = swipe.value
                val s = 1f + 0.04f * lift
                scaleX = s
                scaleY = s
                alpha = if (overTrash) 0.75f else 1f
            }
            .background(fill, TeShape)
            .drawWithContent {
                drawContent()
                if (veil > 0f) {
                    // Grey veil: the quest's color still shows through underneath.
                    drawRoundRect(TeColors.Done.copy(alpha = DoneVeil * veil), cornerRadius = CornerRadius(4.dp.toPx()))
                }
            }
            .padding(horizontal = 10.dp, vertical = 9.dp),
    ) {
        Column {
            if (quest.title.isNotBlank()) {
                Text(
                    quest.title,
                    style = TeType.title,
                    color = content,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (quest.body.isNotBlank()) {
                Text(
                    quest.body,
                    style = TeType.body.copy(fontSize = TeType.label.fontSize * 1.15f),
                    color = content.copy(alpha = 0.85f),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Slides up from the bottom while a card is being dragged. */
@Composable
fun TrashZone(drag: BoardDragState, modifier: Modifier = Modifier) {
    val over = drag.overTrash
    Box(
        modifier
            .fillMaxWidth()
            .height(88.dp)
            // Opaque, so nothing underneath (e.g. the fact handle) shows through.
            .background(if (over) lerp(TeColors.Black, TeColors.Signal, 0.25f) else TeColors.Black)
            .onGloballyPositioned { c ->
                val pos = c.localToRoot(Offset.Zero)
                drag.trashBounds = Rect(pos, Size(c.size.width.toFloat(), c.size.height.toFloat()))
            },
        contentAlignment = Alignment.Center,
    ) {
        Spacer(Modifier.fillMaxWidth().height(1.dp).align(Alignment.TopCenter).background(if (over) TeColors.Signal else TeColors.Line))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            TrashGlyph(color = if (over) TeColors.Signal else TeColors.White)
            Spacer(Modifier.height(6.dp))
            TeLabel(if (over) "release to trash" else "drop here to trash", color = if (over) TeColors.Signal else TeColors.Dim)
        }
    }
}

@Composable
fun UndoBar(onUndo: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(12.dp)
            .background(TeColors.Black, TeShape)
            .border(1.dp, TeColors.Signal, TeShape)
            .padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TeLabel("quest trashed", color = TeColors.White, modifier = Modifier.weight(1f))
        Box(Modifier.height(44.dp).quietClickable(onUndo).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
            TeLabel("undo", color = TeColors.Signal)
        }
    }
}
