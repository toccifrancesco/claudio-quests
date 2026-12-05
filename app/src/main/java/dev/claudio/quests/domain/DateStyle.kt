package dev.claudio.quests.domain

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The date formats offered in settings. The stored value is [name]. */
enum class DateStyle(val label: String, datePattern: String, monthPattern: String) {
    DMY_SLASH("DD/MM/YYYY", "dd/MM/yyyy", "MM/yyyy"),
    MDY_SLASH("MM/DD/YYYY", "MM/dd/yyyy", "MM/yyyy"),
    ISO("YYYY-MM-DD", "yyyy-MM-dd", "yyyy-MM"),
    DMY_DOT("DD.MM.YYYY", "dd.MM.yyyy", "MM.yyyy");

    private val dateFormatter = DateTimeFormatter.ofPattern(datePattern, Locale.ROOT)
    private val monthFormatter = DateTimeFormatter.ofPattern(monthPattern, Locale.ROOT)

    fun format(date: LocalDate): String = date.format(dateFormatter)

    fun format(month: YearMonth): String = month.format(monthFormatter)

    /** What to show as a hint in the month-jump box, e.g. "MM/YYYY". */
    val monthHint: String = monthPattern.uppercase(Locale.ROOT)

    companion object {
        val Default = DMY_SLASH
        fun fromName(name: String?): DateStyle = entries.firstOrNull { it.name == name } ?: Default
    }
}

/** "SUN" for a date, always English and uppercase to match the panel-marking style. */
fun LocalDate.weekdayShort(): String = dayOfWeek.name.take(3)

/** "NOV" for a month. */
fun YearMonth.monthShort(): String = month.name.take(3)
