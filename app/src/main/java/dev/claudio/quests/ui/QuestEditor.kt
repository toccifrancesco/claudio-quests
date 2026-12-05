package dev.claudio.quests.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.Text
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.claudio.quests.data.QuestType
import dev.claudio.quests.domain.DateStyle
import dev.claudio.quests.domain.monthShort
import dev.claudio.quests.domain.weekdayShort
import dev.claudio.design.quietClickable
import dev.claudio.design.TeColors
import dev.claudio.design.TeLabel
import dev.claudio.design.TeShape
import dev.claudio.design.TeType
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlinx.coroutines.launch

/**
 * Centered card with a title and a free-text body. Slide it left to file it as a main
 * quest, right for a side quest, down for a fact. Back or a tap outside closes it: a new
 * one is then discarded, edits to an existing one are kept.
 */
@Composable
fun QuestEditor(
    state: EditorState,
    defaultDate: LocalDate,
    today: LocalDate,
    dateStyle: DateStyle,
    onClose: (title: String, body: String, type: QuestType?, date: LocalDate) -> Unit,
) {
    if (state == EditorState.Closed) return
    val existing = (state as? EditorState.Existing)?.quest
    val palette = LocalQuestPalette.current
    val haptics = LocalHapticFeedback.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val config = LocalConfiguration.current
    val screenWidth = with(LocalDensity.current) { config.screenWidthDp.dp.toPx() }
    val screenHeight = with(LocalDensity.current) { config.screenHeightDp.dp.toPx() }

    var title by rememberSaveable(state) { mutableStateOf(existing?.title.orEmpty()) }
    var body by rememberSaveable(state) { mutableStateOf(existing?.body.orEmpty()) }
    // The card moves along one axis at a time: x (main/side) or y, downward only (fact).
    var offset by remember(state) { mutableFloatStateOf(0f) }
    var offsetY by remember(state) { mutableFloatStateOf(0f) }
    var cardWidth by remember { mutableFloatStateOf(1f) }
    // The day the quest belongs to; tap the date line to pick another one.
    val originalDate = existing?.date ?: defaultDate
    var date by rememberSaveable(state) { mutableStateOf(originalDate) }
    var picking by remember(state) { mutableStateOf(false) }
    var pickerMonth by remember(state) { mutableStateOf(YearMonth.from(originalDate)) }
    val slideEnabled by rememberUpdatedState(!picking)
    var closing by remember(state) { mutableStateOf(false) }
    val threshold = cardWidth * 0.28f

    fun close(type: QuestType?) {
        if (closing) return
        closing = true
        keyboard?.hide()
        focus.clearFocus()
        onClose(title, body, type, date)
    }

    fun release(dx: Float, dy: Float) {
        when {
            abs(dx) > threshold -> {
                val type = if (dx < 0) QuestType.MAIN else QuestType.SIDE
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                scope.launch {
                    animate(offset, if (dx < 0) -screenWidth else screenWidth, animationSpec = tween(160)) { v, _ -> offset = v }
                    close(type)
                }
            }
            dy > threshold -> {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                scope.launch {
                    animate(offsetY, screenHeight, animationSpec = tween(180)) { v, _ -> offsetY = v }
                    close(QuestType.FACT)
                }
            }
            else -> scope.launch {
                launch { animate(offset, 0f, animationSpec = spring(stiffness = 500f)) { v, _ -> offset = v } }
                animate(offsetY, 0f, animationSpec = spring(stiffness = 500f)) { v, _ -> offsetY = v }
            }
        }
    }

    val onSlide by rememberUpdatedState { dx: Float, dy: Float ->
        offset = dx
        offsetY = dy.coerceAtLeast(0f)
    }
    val onRelease by rememberUpdatedState { dx: Float, dy: Float -> release(dx, dy) }

    BackHandler { close(null) }
    // Registered later, so it wins while the picker is open.
    BackHandler(enabled = picking) { picking = false }

    val downward = offsetY > abs(offset)
    val progress = (maxOf(abs(offset), offsetY) / threshold.coerceAtLeast(1f)).coerceIn(0f, 1f)
    val toward: Color = when {
        downward -> palette.fact
        offset < 0 -> palette.main
        else -> palette.side
    }
    val border = lerp(existing?.let { palette.of(it.type) } ?: TeColors.White, toward, progress)
    val fill = lerp(TeColors.Black, toward, progress * 0.9f)
    val ink = lerp(TeColors.White, contentOn(toward), progress * 0.9f)

    val titleFocus = remember { FocusRequester() }
    LaunchedEffect(state) { if (existing == null) titleFocus.requestFocus() }

    Box(
        Modifier
            .fillMaxSize()
            .background(TeColors.Black.copy(alpha = 0.9f))
            .pointerInput(state) { detectTapGestures(onTap = { close(null) }) }
            .imePadding(),
        contentAlignment = Alignment.Center,
    ) {
        // Screen-edge bars that light up on the side the card is heading to.
        Box(
            Modifier.align(Alignment.CenterStart).width(4.dp).fillMaxHeight(0.5f)
                .background(palette.main.copy(alpha = if (offset < 0 && !downward) 0.15f + 0.85f * progress else 0.15f)),
        )
        Box(
            Modifier.align(Alignment.CenterEnd).width(4.dp).fillMaxHeight(0.5f)
                .background(palette.side.copy(alpha = if (offset > 0 && !downward) 0.15f + 0.85f * progress else 0.15f)),
        )
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth(0.5f).height(4.dp)
                .background(palette.fact.copy(alpha = if (downward) 0.15f + 0.85f * progress else 0.15f)),
        )

        Column(
            Modifier
                .fillMaxWidth(0.78f)
                .onSizeChanged { cardWidth = it.width.toFloat() }
                .graphicsLayer {
                    translationX = offset
                    translationY = offsetY
                    rotationZ = offset / screenWidth * 6f
                }
                .background(fill, TeShape)
                .border(1.dp, border, TeShape)
                // Eat taps on the card itself so they don't close the editor.
                .pointerInput(Unit) { detectTapGestures { } }
                // Intercept slides before the text fields see them: sideways → main/side,
                // downward → fact. Upward drags are left to the text fields (scrolling).
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        // While picking a date, swipes belong to the month picker.
                        if (!slideEnabled) return@awaitEachGesture
                        val slop = viewConfiguration.touchSlop
                        var axis = 0 // 0 undecided, 1 horizontal, 2 downward
                        var dx = 0f
                        var dy = 0f
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial).changes
                                .firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (axis != 0) {
                                    change.consume()
                                    onRelease(dx, dy)
                                }
                                break
                            }
                            if (axis == 0) {
                                val d = change.position - down.position
                                when {
                                    abs(d.x) > slop * 1.5f && abs(d.x) > abs(d.y) * 1.5f -> { axis = 1; dx = d.x }
                                    d.y > slop * 1.5f && d.y > abs(d.x) * 1.5f -> { axis = 2; dy = d.y }
                                    d.y < -slop * 2 -> break // upward: leave it to the text fields
                                }
                            } else if (axis == 1) {
                                dx += change.positionChange().x
                            } else {
                                dy += change.positionChange().y
                            }
                            if (axis != 0) {
                                change.consume()
                                onSlide(dx, dy)
                            }
                        }
                    }
                }
                .padding(16.dp),
        ) {
            // Date line: tap to move the quest to another day.
            Row(
                Modifier
                    .heightIn(min = 32.dp)
                    .quietClickable {
                        keyboard?.hide()
                        focus.clearFocus()
                        pickerMonth = YearMonth.from(date)
                        picking = !picking
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val moved = date != originalDate
                TeLabel(
                    (if (existing == null) "new · " else "") + "${date.weekdayShort()} ${dateStyle.format(date)}",
                    color = if (moved || picking) ink else ink.copy(alpha = 0.7f),
                )
                Spacer(Modifier.width(8.dp))
                TeLabel(if (picking) "▲" else "▼", color = ink.copy(alpha = 0.5f))
            }
            Spacer(Modifier.height(8.dp))
            if (picking) {
                DatePicker(
                    month = pickerMonth,
                    selected = date,
                    today = today,
                    onMonth = { pickerMonth = it },
                    onPick = {
                        date = it
                        picking = false
                    },
                )
            } else {
                EditorField(
                    value = title,
                    onValue = { title = it },
                    hint = "title",
                    style = TeType.title.copy(fontSize = 18.sp, lineHeight = 24.sp),
                    color = ink,
                    imeAction = ImeAction.Next,
                    maxLines = 3,
                    modifier = Modifier.focusRequester(titleFocus),
                )
                Spacer(Modifier.height(10.dp))
                Spacer(Modifier.fillMaxWidth().height(1.dp).background(ink.copy(alpha = 0.25f)))
                Spacer(Modifier.height(10.dp))
                EditorField(
                    value = body,
                    onValue = { body = it },
                    hint = "time, place, notes…",
                    style = TeType.body,
                    color = ink,
                    imeAction = ImeAction.Default,
                    maxLines = 12,
                    modifier = Modifier.heightIn(min = 96.dp, max = 260.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TeLabel("◀ main", color = palette.main)
                Spacer(Modifier.weight(1f))
                TeLabel("▼ fact", color = palette.fact)
                Spacer(Modifier.weight(1f))
                TeLabel("side ▶", color = palette.side)
            }
        }
    }
}

/** Compact month grid inside the editor card: ◀ ▶ or swipe to change month, tap a day. */
@Composable
private fun DatePicker(
    month: YearMonth,
    selected: LocalDate,
    today: LocalDate,
    onMonth: (YearMonth) -> Unit,
    onPick: (LocalDate) -> Unit,
) {
    Column {
        Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).quietClickable { onMonth(month.minusMonths(1)) }, contentAlignment = Alignment.Center) {
                TeLabel("◀", color = TeColors.White)
            }
            Text(
                "${month.monthShort()} ${month.year}",
                style = TeType.title,
                color = TeColors.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            Box(Modifier.size(40.dp).quietClickable { onMonth(month.plusMonths(1)) }, contentAlignment = Alignment.Center) {
                TeLabel("▶", color = TeColors.White)
            }
        }
        MonthView(
            month = month,
            selected = selected,
            today = today,
            markers = emptyMap(),
            onSelect = onPick,
            onShift = { onMonth(month.plusMonths(it)) },
            modifier = Modifier.fillMaxWidth().height(250.dp),
        )
    }
}

@Composable
private fun EditorField(
    value: String,
    onValue: (String) -> Unit,
    hint: String,
    style: TextStyle,
    color: Color,
    imeAction: ImeAction,
    maxLines: Int,
    modifier: Modifier = Modifier,
) {
    BasicTextField(
        value = value,
        onValueChange = onValue,
        modifier = modifier.fillMaxWidth(),
        textStyle = style.copy(color = color),
        cursorBrush = SolidColor(color),
        maxLines = maxLines,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = imeAction),
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) TeLabel(hint, color = color.copy(alpha = 0.4f), style = style.copy(color = color))
                inner()
            }
        },
    )
}
