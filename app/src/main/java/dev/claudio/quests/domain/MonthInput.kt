package dev.claudio.quests.domain

import java.time.YearMonth

/**
 * Parses what the user typed in the month-jump box. Deliberately forgiving:
 * - two numbers in any order, the one with 4 digits is the year: "11/2026", "2026-11", "3 2027"
 * - a single 6-digit run: "112026" or "202611"
 * - a single 1–2 digit month: that month of [reference]'s year
 * - a single 5-digit run: "32027" (MYYYY)
 * - a single 4-digit year: January of that year... unless it reads as MMYY ("0327" → 03/2027)
 *
 * Returns null when it can't make sense of the input.
 */
object MonthInput {
    fun parse(input: String, reference: YearMonth): YearMonth? {
        val groups = Regex("\\d+").findAll(input).map { it.value }.toList()
        return when (groups.size) {
            1 -> single(groups[0], reference)
            2 -> pair(groups[0], groups[1], reference)
            else -> null
        }
    }

    private fun pair(a: String, b: String, reference: YearMonth): YearMonth? {
        val (yearText, monthText) = when {
            a.length == 4 && b.length <= 2 -> a to b
            b.length == 4 && a.length <= 2 -> b to a
            // "11/26": short year after the month
            a.length <= 2 && b.length == 2 -> (expandYear(b, reference)?.toString() ?: return null) to a
            else -> return null
        }
        return of(yearText.toInt(), monthText.toInt())
    }

    private fun single(s: String, reference: YearMonth): YearMonth? = when (s.length) {
        1, 2 -> of(reference.year, s.toInt())
        4 -> {
            val mm = s.substring(0, 2).toInt()
            val yy = s.substring(2).toInt()
            if (mm in 1..12) of(2000 + yy, mm) else of(s.toInt(), 1)
        }
        5 -> of(s.substring(1).toInt(), s.substring(0, 1).toInt()) // MYYYY
        6 -> {
            // MMYYYY or YYYYMM
            of(s.substring(2).toInt(), s.substring(0, 2).toInt())
                ?: of(s.substring(0, 4).toInt(), s.substring(4).toInt())
        }
        else -> null
    }

    private fun expandYear(yy: String, reference: YearMonth): Int? =
        yy.toIntOrNull()?.let { (reference.year / 100) * 100 + it }

    private fun of(year: Int, month: Int): YearMonth? =
        if (month in 1..12 && year in 1900..2999) YearMonth.of(year, month) else null
}
