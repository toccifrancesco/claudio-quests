package dev.claudio.quests

import dev.claudio.quests.domain.DateStyle
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Test

class DateStyleTest {
    private val d = LocalDate.of(2026, 3, 7)

    @Test fun formats() {
        assertEquals("07/03/2026", DateStyle.DMY_SLASH.format(d))
        assertEquals("03/07/2026", DateStyle.MDY_SLASH.format(d))
        assertEquals("2026-03-07", DateStyle.ISO.format(d))
        assertEquals("07.03.2026", DateStyle.DMY_DOT.format(d))
        assertEquals("2026-03", DateStyle.ISO.format(YearMonth.of(2026, 3)))
    }

    @Test fun `default is day month year`() {
        assertEquals(DateStyle.DMY_SLASH, DateStyle.fromName(null))
        assertEquals(DateStyle.DMY_SLASH, DateStyle.fromName("garbage"))
    }
}
