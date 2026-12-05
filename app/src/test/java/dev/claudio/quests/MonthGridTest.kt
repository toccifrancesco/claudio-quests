package dev.claudio.quests

import dev.claudio.quests.domain.MonthGrid
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Test

class MonthGridTest {
    @Test fun `four-week february is padded to five rows`() {
        val feb = YearMonth.of(2027, 2) // starts on a Monday, 28 days
        assertEquals(5, MonthGrid.rows(feb))
        val days = MonthGrid.days(feb)
        assertEquals(35, days.size)
        assertEquals(LocalDate.of(2027, 2, 1), days.first())
        assertEquals(LocalDate.of(2027, 3, 7), days.last())
    }

    @Test fun `months starting on sunday with 30 or 31 days need six rows`() {
        assertEquals(6, MonthGrid.rows(YearMonth.of(2026, 3)))
        assertEquals(6, MonthGrid.rows(YearMonth.of(2026, 11)))
    }

    @Test fun `ordinary month has five rows`() {
        assertEquals(5, MonthGrid.rows(YearMonth.of(2026, 12))) // starts Tuesday, 31 days
    }

    @Test fun `grid always starts on monday and contains the whole month`() {
        for (m in 1..12) {
            val ym = YearMonth.of(2026, m)
            val days = MonthGrid.days(ym)
            assertEquals(DayOfWeek.MONDAY, days.first().dayOfWeek)
            assertEquals(DayOfWeek.SUNDAY, days.last().dayOfWeek)
            assert(days.contains(ym.atDay(1)) && days.contains(ym.atEndOfMonth()))
        }
    }
}
