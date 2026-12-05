package dev.claudio.quests

import dev.claudio.quests.domain.MonthInput
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MonthInputTest {
    private val ref = YearMonth.of(2026, 11)
    private fun p(s: String) = MonthInput.parse(s, ref)

    @Test fun `month and year in either order`() {
        assertEquals(YearMonth.of(2027, 3), p("3/2027"))
        assertEquals(YearMonth.of(2027, 3), p("03/2027"))
        assertEquals(YearMonth.of(2027, 3), p("2027-03"))
        assertEquals(YearMonth.of(2027, 3), p("2027 3"))
        assertEquals(YearMonth.of(2027, 3), p("03.27"))
    }

    @Test fun `digits only`() {
        assertEquals(YearMonth.of(2027, 3), p("032027"))
        assertEquals(YearMonth.of(2027, 3), p("202703"))
        assertEquals(YearMonth.of(2027, 3), p("0327"))
        assertEquals(YearMonth.of(2027, 3), p("32027"))
        assertEquals(YearMonth.of(2030, 1), p("2030"))
    }

    @Test fun `single month means this year`() {
        assertEquals(YearMonth.of(2026, 5), p("5"))
    }

    @Test fun `nonsense is rejected`() {
        assertNull(p(""))
        assertNull(p("13/2026"))
        assertNull(p("1/2/3"))
        assertNull(p("abc"))
    }
}
