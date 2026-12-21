package dev.claudio.quests

import dev.claudio.quests.data.DayMarker
import dev.claudio.quests.data.QuestsSettings
import dev.claudio.quests.share.todayRow
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class ShareTest {
    private val day = LocalDate.of(2026, 12, 21)

    private fun marker(main: Int = 0, mainDone: Int = 0, side: Int = 0, sideDone: Int = 0, facts: Int = 0, factsDone: Int = 0) =
        DayMarker(day.toEpochDay(), main, mainDone, side, sideDone, facts, factsDone)

    @Test fun `a day with nothing is all zeros and not cleared`() {
        val row = todayRow(day, null, QuestsSettings())
        assertEquals("2026-12-21", row["day"])
        assertEquals(listOf(0, 0, 0, 0, 0, 0, 0), row.values.drop(1).take(7))
    }

    @Test fun `counts and the colors from settings`() {
        val row = todayRow(day, marker(4, 1, 6, 2, 3, 1), QuestsSettings(mainColor = 0xFF00D26A))
        assertEquals(listOf(4, 1, 6, 2, 3, 1, 0), row.values.drop(1).take(7))
        assertEquals(0xFF00D26A.toInt(), row["main_color"])
        assertEquals(QuestsSettings.DEFAULT_SIDE.toInt(), row["side_color"])
    }

    @Test fun `cleared like the check in the app`() {
        assertEquals(1, todayRow(day, marker(2, 2, 1, 1, facts = 1), QuestsSettings())["cleared"])
        assertEquals(1, todayRow(day, marker(facts = 1), QuestsSettings())["cleared"])
        assertEquals(0, todayRow(day, marker(2, 2, 1, 0), QuestsSettings())["cleared"])
    }
}
