package dev.claudio.quests

import dev.claudio.quests.data.Quest
import dev.claudio.quests.data.QuestType
import dev.claudio.quests.domain.DoneOrder
import org.junit.Assert.assertEquals
import org.junit.Test

class DoneOrderTest {
    private fun q(id: Long, done: Boolean = false) =
        Quest(id = id, epochDay = 0, type = QuestType.MAIN, title = "$id", body = "", done = done, position = id.toInt(), createdAt = 0, updatedAt = 0)

    @Test fun `a quest marked done sinks to the first place under the open ones`() {
        val lane = listOf(q(1), q(2), q(3), q(4, done = true), q(5, done = true))
        assertEquals(listOf(2L, 3, 1, 4, 5), DoneOrder.atBorder(lane, q(1, done = true)))
        assertEquals(listOf(1L, 3, 2, 4, 5), DoneOrder.atBorder(lane, q(2, done = true)))
        assertEquals(listOf(2L, 3, 1), DoneOrder.atBorder(listOf(q(1), q(2), q(3)), q(1, done = true)))
    }

    @Test fun `the lowest open quest stays put, even with done ones under it`() {
        val lane = listOf(q(1), q(2), q(3, done = true), q(4, done = true))
        assertEquals(listOf(1L, 2, 3, 4), DoneOrder.atBorder(lane, q(2, done = true)))
        assertEquals(listOf(1L, 2), DoneOrder.atBorder(listOf(q(1), q(2, done = true)), q(1, done = true)))
        assertEquals(listOf(1L), DoneOrder.atBorder(listOf(q(1)), q(1, done = true)))
    }

    @Test fun `a quest opened again rises to the last place among the open ones`() {
        val lane = listOf(q(1), q(2, done = true), q(3, done = true), q(4, done = true))
        assertEquals(listOf(1L, 4, 2, 3), DoneOrder.atBorder(lane, q(4, done = false)))
        assertEquals(listOf(1L, 2, 3, 4), DoneOrder.atBorder(lane, q(2, done = false)))
        // Nothing open: it goes to the top.
        val allDone = listOf(q(1, done = true), q(2, done = true))
        assertEquals(listOf(2L, 1), DoneOrder.atBorder(allDone, q(2, done = false)))
    }

    @Test fun `a lane mixed before the setting was on is not shuffled`() {
        // An open quest under a done one: the border is after the last open quest.
        val lane = listOf(q(1, done = true), q(2), q(3))
        assertEquals(listOf(1L, 2, 3), DoneOrder.atBorder(lane, q(3, done = true)))
    }

    @Test fun `a new quest goes under the open ones, above the done ones`() {
        // It comes in at the end of the list, still open.
        val lane = listOf(q(1), q(2), q(3, done = true), q(4, done = true), q(5))
        assertEquals(listOf(1L, 2, 5, 3, 4), DoneOrder.atBorder(lane, q(5)))
        // Everything else done: it goes to the top.
        val allDone = listOf(q(1, done = true), q(2, done = true), q(3))
        assertEquals(listOf(3L, 1, 2), DoneOrder.atBorder(allDone, q(3)))
        assertEquals(listOf(1L, 2, 3), DoneOrder.atBorder(listOf(q(1), q(2), q(3)), q(3)))
    }
}
