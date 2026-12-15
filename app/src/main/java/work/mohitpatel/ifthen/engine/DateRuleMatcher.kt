package work.mohitpatel.ifthen.engine

import work.mohitpatel.ifthen.data.model.MatchMode
import work.mohitpatel.ifthen.data.model.TriggerCondition
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.util.Locale

object DateRuleMatcher {

    fun matches(condition: TriggerCondition, date: LocalDate = LocalDate.now()): Boolean {
        if (condition.matchMode == MatchMode.ANY) return true
        return matchesRaw(condition.primaryPattern(), condition.secondaryPattern(), date)
    }

    fun matchesRaw(modeRaw: String, valuesRaw: String, date: LocalDate = LocalDate.now()): Boolean {
        val mode = modeRaw.trim().uppercase(Locale.US)
        if (mode == "ANY" || mode == "*") return true
        if (mode == "WEEKDAYS") return date.dayOfWeek.value in 1..5
        if (mode == "WEEKENDS") return date.dayOfWeek.value in 6..7

        val tokens = valuesRaw.split(',', ';', ' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        return when (mode) {
            "", "WEEKDAY", "DAY_OF_WEEK", "DAYS" -> {
                if (tokens.isEmpty()) false else tokens.any { matchesWeekdayToken(it, date.dayOfWeek) }
            }
            "MONTH", "MONTHS" -> {
                if (tokens.isEmpty()) false else tokens.any { matchesMonthToken(it, date.month) }
            }
            "DAY_OF_MONTH", "DAY" -> {
                if (tokens.isEmpty()) false else tokens.any { matchesDayOfMonthToken(it, date) }
            }
            "DATE", "EXACT_DATE", "MONTH_DAY" -> {
                if (tokens.isEmpty()) false else tokens.any { matchesDateToken(it, date) }
            }
            else -> {
                // Resilient fallback if user wrote a weekday/month/date directly into the primary field
                val direct = listOf(modeRaw) + tokens
                direct.any { tok ->
                    matchesWeekdayToken(tok, date.dayOfWeek) ||
                        matchesMonthToken(tok, date.month) ||
                        matchesDateToken(tok, date)
                }
            }
        }
    }

    fun matchesWeekdayToken(token: String, dow: DayOfWeek): Boolean {
        val clean = token.trim().uppercase(Locale.US)
        if (clean == "WEEKDAY" || clean == "WEEKDAYS") return dow.value in 1..5
        if (clean == "WEEKEND" || clean == "WEEKENDS") return dow.value in 6..7
        val parsed: DayOfWeek? = when (clean) {
            "1", "MON", "MONDAY" -> DayOfWeek.MONDAY
            "2", "TUE", "TUES", "TUESDAY" -> DayOfWeek.TUESDAY
            "3", "WED", "WEDNESDAY" -> DayOfWeek.WEDNESDAY
            "4", "THU", "THUR", "THURS", "THURSDAY" -> DayOfWeek.THURSDAY
            "5", "FRI", "FRIDAY" -> DayOfWeek.FRIDAY
            "6", "SAT", "SATURDAY" -> DayOfWeek.SATURDAY
            "7", "SUN", "SUNDAY" -> DayOfWeek.SUNDAY
            else -> null
        }
        return parsed == dow
    }

    fun parseSelectedWeekdays(primary: String, secondary: String): Set<DayOfWeek> {
        val pClean = primary.trim().uppercase(Locale.US)
        if (pClean == "WEEKDAYS") {
            return linkedSetOf(
                DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
                DayOfWeek.THURSDAY, DayOfWeek.FRIDAY
            )
        }
        if (pClean == "WEEKENDS") {
            return linkedSetOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
        }
        return parseSelectedTokens(secondary, DayOfWeek.entries) { tok, dow -> matchesWeekdayToken(tok, dow) }
    }

    fun formatWeekdays(days: Set<DayOfWeek>): String =
        formatSelectedTokens(days, DayOfWeek.entries) { shortCode(it) }

    fun shortCode(dow: DayOfWeek): String = dow.name.take(3)

    fun parseSelectedMonths(secondary: String): Set<Month> =
        parseSelectedTokens(secondary, Month.entries) { tok, month -> matchesMonthToken(tok, month) }

    fun formatMonths(months: Set<Month>): String =
        formatSelectedTokens(months, Month.entries) { shortMonthCode(it) }

    fun shortMonthCode(month: Month): String = month.name.take(3)

    private fun <E : Enum<E>> parseSelectedTokens(
        secondary: String,
        entries: Iterable<E>,
        matcher: (String, E) -> Boolean
    ): Set<E> {
        val tokens = secondary.split(',', ';', ' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val result = LinkedHashSet<E>()
        for (entry in entries) {
            if (tokens.any { matcher(it, entry) }) {
                result.add(entry)
            }
        }
        return result
    }

    private fun <E : Enum<E>> formatSelectedTokens(
        selected: Set<E>,
        entries: Iterable<E>,
        codeSelector: (E) -> String
    ): String {
        return entries
            .filter { selected.contains(it) }
            .joinToString(",") { codeSelector(it) }
    }

    fun matchesMonthToken(token: String, month: Month): Boolean {
        val clean = token.trim().uppercase(Locale.US)
        val num = clean.toIntOrNull()
        if (num != null && num in 1..12) {
            return month.value == num
        }
        val parsed: Month? = when (clean) {
            "JAN", "JANUARY" -> Month.JANUARY
            "FEB", "FEBRUARY" -> Month.FEBRUARY
            "MAR", "MARCH" -> Month.MARCH
            "APR", "APRIL" -> Month.APRIL
            "MAY" -> Month.MAY
            "JUN", "JUNE" -> Month.JUNE
            "JUL", "JULY" -> Month.JULY
            "AUG", "AUGUST" -> Month.AUGUST
            "SEP", "SEPT", "SEPTEMBER" -> Month.SEPTEMBER
            "OCT", "OCTOBER" -> Month.OCTOBER
            "NOV", "NOVEMBER" -> Month.NOVEMBER
            "DEC", "DECEMBER" -> Month.DECEMBER
            else -> null
        }
        return parsed == month
    }

    fun matchesDayOfMonthToken(token: String, date: LocalDate): Boolean {
        val clean = token.trim().uppercase(Locale.US)
        if (clean == "LAST") return date.dayOfMonth == date.lengthOfMonth()
        val day = clean.toIntOrNull() ?: return false
        return day in 1..31 && date.dayOfMonth == day
    }

    fun matchesDateToken(token: String, date: LocalDate): Boolean {
        val clean = token.trim().uppercase(Locale.US)
        if (clean == "LAST") return date.dayOfMonth == date.lengthOfMonth()

        // Single integer -> day of month (e.g. 15 = 15th of every month)
        clean.toIntOrNull()?.let { day ->
            return day in 1..31 && date.dayOfMonth == day
        }

        val sep = when {
            clean.contains('-') -> '-'
            clean.contains('/') -> '/'
            else -> return false
        }
        val parts = clean.split(sep).map { it.trim().toIntOrNull() ?: return false }
        return when (parts.size) {
            2 -> {
                // Recurring MM-dd (e.g. 12-25)
                val (m, d) = parts
                m in 1..12 && d in 1..31 && date.monthValue == m && date.dayOfMonth == d
            }
            3 -> {
                if (parts[0] >= 1000) {
                    // yyyy-MM-dd
                    val (y, m, d) = parts
                    date.year == y && date.monthValue == m && date.dayOfMonth == d
                } else if (parts[2] >= 1000) {
                    // dd-MM-yyyy
                    val (d, m, y) = parts
                    date.year == y && date.monthValue == m && date.dayOfMonth == d
                } else {
                    false
                }
            }
            else -> false
        }
    }
}
