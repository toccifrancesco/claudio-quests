package dev.claudio.quests.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.LayoutCoordinates
import kotlin.math.abs

/** Everything a quest card can be told by a finger. */
class CardGestureCallbacks(
    val onTap: () -> Unit,
    /** Long-press threshold reached and the finger hasn't moved: the "hold" moment. */
    val onHold: () -> Unit,
    /** Released after a hold without moving. */
    val onHoldRelease: () -> Unit,
    /** Horizontal swipe, [dx] is the total offset since the finger went down. */
    val onSwipe: (dx: Float) -> Unit,
    val onSwipeEnd: (dx: Float) -> Unit,
    val onDragStart: () -> Unit,
    /** Hold-then-move. [dy] is the incremental vertical move, [pointer] the finger in root coordinates. */
    val onDrag: (dy: Float, pointer: Offset) -> Unit,
    val onDragEnd: () -> Unit,
)

@Composable
fun rememberCardCallbacks(callbacks: CardGestureCallbacks): State<CardGestureCallbacks> =
    rememberUpdatedState(callbacks)

private enum class Phase { Tap, Swipe, Scroll, Cancel }

/**
 * One gesture detector per card, so the gestures can't fight each other:
 *
 * - horizontal move before the long-press timeout → swipe
 * - vertical move before the timeout → nothing; the parent's scroll takes it
 * - release before the timeout → tap
 * - timeout reached → hold; then release in place → hold-release, or move → drag
 *
 * Must sit *outside* any graphicsLayer that moves the card, so positions stay in a stable
 * coordinate space. [coordinates] are those of the same node and turn the finger into root
 * coordinates (for hit-testing the trash zone).
 */
fun Modifier.questCardGestures(
    callbacks: State<CardGestureCallbacks>,
    coordinates: () -> LayoutCoordinates?,
): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val slop = viewConfiguration.touchSlop
        var last: PointerInputChange = down

        val phase: Phase? = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                    ?: return@withTimeoutOrNull Phase.Cancel
                last = change
                if (!change.pressed) {
                    return@withTimeoutOrNull if (change.isConsumed) Phase.Cancel else Phase.Tap
                }
                val d = change.position - down.position
                if (abs(d.x) > slop && abs(d.x) > abs(d.y)) return@withTimeoutOrNull Phase.Swipe
                if (abs(d.y) > slop) return@withTimeoutOrNull Phase.Scroll
            }
            @Suppress("UNREACHABLE_CODE")
            Phase.Cancel
        }

        when (phase) {
            Phase.Tap -> {
                last.consume()
                callbacks.value.onTap()
            }

            Phase.Scroll, Phase.Cancel -> Unit

            Phase.Swipe -> {
                var dx = last.position.x - down.position.x
                last.consume()
                callbacks.value.onSwipe(dx)
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        change.consume()
                        break
                    }
                    dx += change.positionChange().x
                    change.consume()
                    callbacks.value.onSwipe(dx)
                }
                callbacks.value.onSwipeEnd(dx)
            }

            null -> { // long press reached
                callbacks.value.onHold()
                var dragging = false
                var lastRoot = toRoot(coordinates(), last.position)
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                    if (change == null) {
                        if (dragging) callbacks.value.onDragEnd()
                        break
                    }
                    change.consume()
                    if (!change.pressed) {
                        if (dragging) callbacks.value.onDragEnd() else callbacks.value.onHoldRelease()
                        break
                    }
                    val root = toRoot(coordinates(), change.position)
                    if (!dragging && (change.position - down.position).getDistance() > slop) {
                        dragging = true
                        callbacks.value.onDragStart()
                    }
                    if (dragging) callbacks.value.onDrag(root.y - lastRoot.y, root)
                    lastRoot = root
                }
            }
        }
    }
}

private fun toRoot(coordinates: LayoutCoordinates?, local: Offset): Offset =
    coordinates?.takeIf { it.isAttached }?.localToRoot(local) ?: local
