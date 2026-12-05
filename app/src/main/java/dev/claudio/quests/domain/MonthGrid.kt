package dev.claudio.quests.domain

import java.time.LocalDate
import java.time.YearMonth

/** Weeks start on Monday; the grid shows at least 5 rows and 6 when the month needs them. */
object MonthGrid {
    const val MIN_ROWS = 5

    /** Every date shown for [month], row by row, including dimmed days of the neighbouring months. */
    fun days(month: YearMonth): List<LocalDate> {
        val first = month.atDay(1)
        val lead = first.dayOfWeek.value - 1 // Monday = 1 → 0 leading cells
        val rows = rows(month)
        val start = first.minusDays(lead.toLong())
        return List(rows * 7) { start.plusDays(it.toLong()) }
    }

    fun rows(month: YearMonth): Int {
        val lead = month.atDay(1).dayOfWeek.value - 1
        val needed = (lead + month.lengthOfMonth() + 6) / 7
        return maxOf(MIN_ROWS, needed)
    }
}
