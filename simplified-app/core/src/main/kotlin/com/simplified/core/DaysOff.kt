package com.simplified.core

import java.time.LocalDate

/**
 * Which days smart repeats treat as off: the days outside your work week, and holidays. Your office
 * list decides for every year it covers; a year without one uses the public holidays.
 */
class DaysOff(workDays: Set<Int> = setOf(1, 2, 3, 4, 5), val holidays: Set<LocalDate> = emptySet(), val officeYears: Set<Int> = emptySet()) {
    val workDays: Set<Int> = workDays.filter { it in 1..7 }.toSet().ifEmpty { setOf(1, 2, 3, 4, 5) }

    fun isHoliday(d: LocalDate): Boolean = d in holidays
    fun isOff(d: LocalDate): Boolean = d.dayOfWeek.value !in workDays || d in holidays

    /** The nearest working day before ([step] -1) or after (+1) [d], or null when a fortnight has none. */
    fun workingDayFrom(d: LocalDate, step: Long): LocalDate? = (1..14).map { d.plusDays(it * step) }.firstOrNull { !isOff(it) }

    /** Working day number [n] of the month [d] is in: 1 is the first, -1 the last. */
    fun workingDayOf(d: LocalDate, n: Int): LocalDate? {
        val first = d.withDayOfMonth(1)
        val days = (0 until first.lengthOfMonth()).map { first.plusDays(it.toLong()) }.filter { !isOff(it) }
        return if (n < 0) days.getOrNull(days.size + n) else days.getOrNull(n - 1)
    }

    companion object {
        val NONE = DaysOff()

        fun of(data: AppData): DaysOff {
            fun days(l: LayerEntry) = (0..Dates.daysBetween(l.date, l.lastDate).coerceAtMost(60)).map { l.date.plusDays(it) }
            val office = data.layers.filter { it.kind == LayerKind.OFFICE }.flatMap { days(it) }.toSet()
            val years = office.map { it.year }.toSet()
            val public = data.layers.filter { it.kind == LayerKind.HOLIDAY }.flatMap { days(it) }.filter { it.year !in years }
            return DaysOff(data.settings.workDays, office + public, years)
        }
    }
}

/** Reads and writes smart repeats in plain words: "last working day", "2nd Saturday", "last day", "skip holidays". */
object SmartWords {
    private val names = listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")
    private val ords = mapOf("first" to 1, "1st" to 1, "second" to 2, "2nd" to 2, "third" to 3, "3rd" to 3, "fourth" to 4, "4th" to 4, "fifth" to 5, "5th" to 5, "last" to -1)

    /** Fills in the monthly rule and the holiday rule that [text] names. Null when it names neither. */
    fun read(text: String, base: Repeat = Repeat(Freq.MONTHLY)): Repeat? {
        val t = text.lowercase().replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
        val o = ords.keys.joinToString("|")
        var r = base
        var found = false
        val work = Regex("(?:\\b($o) )?(?:working|business) day").find(t)
        val dow = Regex("\\b($o) (${names.joinToString("|")})\\b").find(t)
        when {
            work != null && work.groupValues[1].isEmpty() && Regex("\\b(every|each|all) (working|business) days?\\b").containsMatchIn(t) -> {
                r = Repeat(Freq.DAILY, holiday = HolidayRule.SKIP, until = base.until); found = true
            }
            work != null && work.groupValues[1].isNotEmpty() -> { r = r.copy(freq = Freq.MONTHLY, byDays = emptyList(), monthRule = MonthRule.WORKDAY, nth = ords.getValue(work.groupValues[1])); found = true }
            dow != null -> { r = r.copy(freq = Freq.MONTHLY, monthRule = MonthRule.WEEKDAY, nth = ords.getValue(dow.groupValues[1]), byDays = listOf(names.indexOf(dow.groupValues[2]) + 1)); found = true }
            Regex("\\blast day\\b").containsMatchIn(t) -> { r = r.copy(freq = Freq.MONTHLY, byDays = emptyList(), monthRule = MonthRule.LAST_DAY, nth = 0); found = true }
        }
        holiday(t)?.let { r = r.copy(holiday = it); found = true }
        return if (found) r else null
    }

    fun holiday(text: String): HolidayRule? {
        val t = text.lowercase()
        return when {
            Regex("\\b(skip|except|excluding|not on|no) (on |the |any |my |all )*(office |public )?holidays?\\b").containsMatchIn(t) || t.trim() == "skip" -> HolidayRule.SKIP
            Regex("\\bbefore\\b").containsMatchIn(t) && ("holiday" in t || "day off" in t || t.trim() == "before") -> HolidayRule.BEFORE
            Regex("\\bafter\\b").containsMatchIn(t) && ("holiday" in t || "day off" in t || t.trim() == "after") -> HolidayRule.AFTER
            else -> null
        }
    }

    fun nth(n: Int): String = if (n < 0) "last" else if (n == 1) "first" else Recurrence.ordinal(n)

    /** "last working day", "2nd Saturday", "last day", or null for a plain date. */
    fun rule(r: Repeat, start: LocalDate): String? = when {
        r.freq != Freq.MONTHLY -> null
        r.monthRule == MonthRule.WORKDAY -> nth(r.nth) + " working day"
        r.monthRule == MonthRule.WEEKDAY -> nth(r.nth) + " " + names[(r.byDays.firstOrNull() ?: start.dayOfWeek.value) - 1].replaceFirstChar { it.uppercase() }
        r.monthRule == MonthRule.LAST_DAY -> "last day"
        else -> null
    }
}
