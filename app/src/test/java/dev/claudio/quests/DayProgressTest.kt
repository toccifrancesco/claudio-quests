package dev.claudio.quests

import dev.claudio.quests.data.DashPart
import dev.claudio.quests.data.DayMarker
import dev.claudio.quests.data.Quest
import dev.claudio.quests.data.QuestType
import dev.claudio.quests.data.QuestType.FACT
import dev.claudio.quests.data.QuestType.MAIN
import dev.claudio.quests.data.QuestType.SIDE
import dev.claudio.quests.ui.DayQuests
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DayProgressTest {
    private fun marker(main: Int = 0, mainDone: Int = 0, side: Int = 0, sideDone: Int = 0, facts: Int = 0, factsDone: Int = 0) =
        DayMarker(0, main, mainDone, side, sideDone, facts, factsDone)

    @Test fun `a color greys out only when all of its quests are done`() {
        // 4 main + 6 side, 2 of each done: nothing greyed yet.
        assertEquals(
            listOf(DashPart(MAIN, done = false, weight = 4), DashPart(SIDE, done = false, weight = 6)),
            marker(main = 4, mainDone = 2, side = 6, sideDone = 2).questDash(),
        )
        // All main done: blue greys out, magenta stays.
        assertEquals(
            listOf(DashPart(MAIN, done = true, weight = 4), DashPart(SIDE, done = false, weight = 6)),
            marker(main = 4, mainDone = 4, side = 6, sideDone = 5).questDash(),
        )
    }

    @Test fun `empty parts are left out`() {
        assertEquals(listOf(DashPart(SIDE, done = true, weight = 3)), marker(side = 3, sideDone = 3).questDash())
        assertEquals(emptyList<DashPart>(), marker(facts = 1).questDash())
    }

    @Test fun `facts grey out when all are done or the day has passed`() {
        assertEquals(listOf(DashPart(FACT, done = false, weight = 3)), marker(facts = 3, factsDone = 2).factDash(past = false))
        assertEquals(listOf(DashPart(FACT, done = true, weight = 3)), marker(facts = 3, factsDone = 3).factDash(past = false))
        assertEquals(listOf(DashPart(FACT, done = true, weight = 3)), marker(facts = 3).factDash(past = true))
        assertEquals(emptyList<DashPart>(), marker(main = 2).factDash(past = true))
    }

    private fun q(type: QuestType, done: Boolean) = Quest(0, 0, type, "t", "", done, 0, 0, 0)

    private val today = LocalDate.of(2026, 12, 8)

    @Test fun `today or a past day is cleared when every quest is done and it isn't empty`() {
        for (date in listOf(null, today, today.minusDays(1))) {
            assertFalse(DayQuests(date).cleared(today))
            assertTrue(DayQuests(date, main = listOf(q(MAIN, true)), side = listOf(q(SIDE, true))).cleared(today))
            assertFalse(DayQuests(date, main = listOf(q(MAIN, true)), side = listOf(q(SIDE, false))).cleared(today))
            // Facts don't need to be done.
            assertTrue(DayQuests(date, main = listOf(q(MAIN, true)), facts = listOf(q(FACT, false))).cleared(today))
            assertTrue(DayQuests(date, facts = listOf(q(FACT, false))).cleared(today))
        }
    }

    @Test fun `a future day is cleared only when it has quests and all were finished early`() {
        val date = today.plusDays(1)
        assertFalse(DayQuests(date).cleared(today))
        assertFalse(DayQuests(date, facts = listOf(q(FACT, false))).cleared(today))
        assertFalse(DayQuests(date, facts = listOf(q(FACT, true))).cleared(today))
        assertFalse(DayQuests(date, main = listOf(q(MAIN, false)), facts = listOf(q(FACT, false))).cleared(today))
        assertTrue(DayQuests(date, main = listOf(q(MAIN, true)), facts = listOf(q(FACT, false))).cleared(today))
        assertTrue(DayQuests(date, side = listOf(q(SIDE, true))).cleared(today))
    }
}
