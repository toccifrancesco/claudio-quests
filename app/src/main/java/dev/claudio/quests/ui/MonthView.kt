package dev.claudio.quests.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.claudio.quests.data.DashPart
import dev.claudio.quests.data.DayMarker
import dev.claudio.quests.domain.MonthGrid
import dev.claudio.design.TeColors
import dev.claudio.design.doneColor
import dev.claudio.design.TeLabel
import dev.claudio.design.TeShape
import dev.claudio.design.TeType
import dev.claudio.design.quietClickable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun MonthView(
    month: YearMonth,
    selected: LocalDate,
    today: LocalDate,
    markers: Map<LocalDate, DayMarker>,
    onSelect: (LocalDate) -> Unit,
    onShift: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shift by rememberUpdatedState(onShift)
    val threshold = with(LocalDensity.current) { 56.dp.toPx() }

    Column(
        modifier.pointerInput(Unit) {
            var total = 0f
            detectHorizontalDragGestures(
                onDragStart = { total = 0f },
                onDragEnd = {
                    when {
                        total < -threshold -> shift(1)
                        total > threshold -> shift(-1)
                    }
                },
                onHorizontalDrag = { change, dx ->
                    total += dx
                    change.consume()
                },
            )
        },
    ) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            DayOfWeek.entries.forEach { dow ->
                TeLabel(
                    dow.name.take(3),
                    modifier = Modifier.weight(1f),
                    style = TeType.label.copy(textAlign = TextAlign.Center),
                )
            }
        }
        AnimatedContent(
            targetState = month,
            modifier = Modifier.weight(1f),
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (slideInHorizontally(tween(220)) { it / 4 * dir } + fadeIn(tween(220)))
                    .togetherWith(slideOutHorizontally(tween(220)) { -it / 4 * dir } + fadeOut(tween(160)))
            },
            label = "month",
        ) { ym ->
            val days = MonthGrid.days(ym)
            Column(Modifier.fillMaxSize()) {
                days.chunked(7).forEach { week ->
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        week.forEach { date ->
                            DayCell(
                                date = date,
                                inMonth = date.month == ym.month,
                                isSelected = date == selected,
                                isToday = date == today,
                                isPast = date < today,
                                marker = markers[date],
                                onClick = { onSelect(date) },
                                modifier = Modifier.weight(1f).fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    inMonth: Boolean,
    isSelected: Boolean,
    isToday: Boolean,
    isPast: Boolean,
    marker: DayMarker?,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val palette = LocalQuestPalette.current
    val numberColor = when {
        isSelected -> TeColors.Black
        !inMonth -> TeColors.Faint
        else -> TeColors.White
    }
    Box(
        modifier = modifier
            .padding(2.dp)
            .then(
                when {
                    isSelected -> Modifier.background(TeColors.White, TeShape)
                    isToday -> Modifier.border(1.dp, TeColors.White, TeShape)
                    else -> Modifier
                },
            )
            .quietClickable(onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(date.dayOfMonth.toString(), style = TeType.display, color = numberColor)
            QuestDash(
                quests = marker?.questDash().orEmpty(),
                facts = marker?.factDash(past = isPast).orEmpty(),
                palette = palette,
                dim = !inMonth && !isSelected,
            )
        }
    }
}

/**
 * Under the day number, two stacked dashes with no gap between them:
 * - top: split by the share of main vs side quests (1 main + 9 side → 10% / 90%); each
 *   color greys out once all of its quests are done; empty when the day has no quests;
 * - bottom: the fact color when the day has facts, greyed out once all are done or the
 *   day has passed.
 */
@Composable
private fun QuestDash(quests: List<DashPart>, facts: List<DashPart>, palette: QuestPalette, dim: Boolean) {
    val alpha = if (dim) 0.35f else 1f
    Column(Modifier.width(DashWidth)) {
        DashRow(quests, palette, alpha)
        DashRow(facts, palette, alpha)
    }
}

@Composable
private fun DashRow(parts: List<DashPart>, palette: QuestPalette, alpha: Float) {
    Row(Modifier.fillMaxWidth().height(DashHeight)) {
        parts.forEach { part ->
            val color = palette.of(part.type).let { if (part.done) doneColor(it) else it }
            Spacer(Modifier.weight(part.weight.toFloat()).fillMaxHeight().background(color.copy(alpha = alpha)))
        }
    }
}

private val DashHeight = 3.dp

private val DashWidth = 20.dp
