package com.simplified.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** One appearance of an item on the calendar. A multi-day item gives one occurrence that spans days. */
data class Occ(
    val item: Item,
    val start: LocalDate,
    val end: LocalDate,
) {
    val isSpan: Boolean get() = end > start
    val startTime: LocalTime? get() = item.time
    val endTime: LocalTime? get() = item.endTime
    fun covers(d: LocalDate): Boolean = !d.isBefore(start) && !d.isAfter(end)
    val key: String get() = item.id + "@" + start
}

object Recurrence {
    private const val MAX_STEPS = 20_000

    /**
     * Start dates of an item's repeats that fall in [from]..[to] (inclusive), honouring until, count,
     * skipped dates, and what the repeat does on the days in [off].
     */
    fun startDates(item: Item, from: LocalDate, to: LocalDate, off: DaysOff = DaysOff.NONE): List<LocalDate> {
        val r = item.repeat
        if (!r.isRepeating || r.holiday == HolidayRule.KEEP) return nominal(item, from, to, off).filter { it !in r.exDates }
        // A day moved off a holiday can come from just outside the range.
        val spanDays = Dates.daysBetween(item.date, item.lastDate)
        return nominal(item, from.minusDays(15), to.plusDays(15), off)
            .filter { it !in r.exDates }.mapNotNull { moved(r, it, off) }
            .filter { it !in r.exDates && it >= from.minusDays(spanDays) && it <= to && (r.until == null || it <= r.until) }.distinct().sorted()
    }

    /** Where a repeat lands when its day is off: null when it is skipped. Weekday rules mind holidays only, since "every Saturday" means it. */
    fun moved(r: Repeat, d: LocalDate, off: DaysOff): LocalDate? {
        val byWeekday = r.freq == Freq.WEEKLY || (r.freq == Freq.MONTHLY && r.monthRule == MonthRule.WEEKDAY)
        val hit = if (byWeekday) off.isHoliday(d) else off.isOff(d)
        if (!hit) return d
        return when (r.holiday) {
            HolidayRule.KEEP -> d
            HolidayRule.SKIP -> null
            HolidayRule.BEFORE -> off.workingDayFrom(d, -1) ?: d
            HolidayRule.AFTER -> off.workingDayFrom(d, 1) ?: d
        }
    }

    /** The day a monthly rule names in the month of [first] (its 1st), or null when that month has none (a 5th Saturday). */
    private fun dayInMonth(item: Item, first: LocalDate, off: DaysOff): LocalDate? {
        val r = item.repeat
        return when (r.monthRule) {
            MonthRule.DATE -> if (item.date.dayOfMonth <= first.lengthOfMonth()) first.withDayOfMonth(item.date.dayOfMonth) else null
            MonthRule.LAST_DAY -> first.withDayOfMonth(first.lengthOfMonth())
            MonthRule.WORKDAY -> off.workingDayOf(first, if (r.nth == 0) 1 else r.nth)
            MonthRule.WEEKDAY -> {
                val dow = r.byDays.firstOrNull() ?: item.date.dayOfWeek.value
                val days = (0 until first.lengthOfMonth()).map { first.plusDays(it.toLong()) }.filter { it.dayOfWeek.value == dow }
                if (r.nth < 0) days.getOrNull(days.size + r.nth) else days.getOrNull((if (r.nth == 0) 1 else r.nth) - 1)
            }
        }
    }

    /**
     * The item with its date on the first day the repeat really names, on or after the date picked.
     * "Last working day" picked on the 10th starts on the last working day of that month.
     */
    fun aligned(item: Item, off: DaysOff): Item {
        val r = item.repeat
        fun shifted(it: Item, to: LocalDate): Item {
            val by = Dates.daysBetween(it.date, to)
            return if (by == 0L) it else it.copy(date = to, endDate = it.endDate?.plusDays(by), milestones = it.milestones.map { m -> m.copy(date = m.date.plusDays(by)) })
        }
        // "Every Friday" picked on a Wednesday starts on the Friday
        if (r.freq == Freq.WEEKLY && r.byDays.isNotEmpty() && item.date.dayOfWeek.value !in r.byDays)
            return nominal(item, item.date, item.date.plusWeeks(r.interval + 1L), off).firstOrNull()?.let { shifted(item, it) } ?: item
        if (r.freq != Freq.MONTHLY || r.monthRule == MonthRule.DATE) return item
        val fixed = if (r.monthRule == MonthRule.WEEKDAY && r.byDays.size != 1) item.copy(repeat = r.copy(byDays = listOf(r.byDays.firstOrNull() ?: item.date.dayOfWeek.value))) else item
        val month = item.date.withDayOfMonth(1)
        val first = (0L..60L).firstNotNullOfOrNull { k -> dayInMonth(fixed, month.plusMonths(k), off)?.takeIf { it >= item.date } } ?: return fixed
        return shifted(fixed, first)
    }

    /** The days the rule names, before holidays move them. */
    private fun nominal(item: Item, from: LocalDate, to: LocalDate, off: DaysOff): List<LocalDate> {
        val r = item.repeat
        val spanDays = Dates.daysBetween(item.date, item.lastDate)
        // An occurrence that starts before `from` can still cover it, so look back by the item's length.
        val lookFrom = from.minusDays(spanDays)
        if (!r.isRepeating) {
            return if (!item.date.isAfter(to) && !item.lastDate.isBefore(from)) listOf(item.date) else emptyList()
        }
        val out = ArrayList<LocalDate>()
        var produced = 0
        val untilDate = r.until
        val stop = if (untilDate != null && untilDate < to) untilDate else to
        val iv = r.interval.coerceAtLeast(1).toLong()
        var steps = 0

        fun accept(d: LocalDate): Boolean {
            // returns false when we should stop
            if (d.isAfter(stop)) return false
            produced++
            if (r.count != null && produced > r.count) return false
            if (!d.isBefore(lookFrom)) out += d
            return true
        }

        when (r.freq) {
            Freq.DAILY -> {
                var d = item.date
                if (r.count == null && lookFrom > d) {
                    val k = (Dates.daysBetween(d, lookFrom) + iv - 1) / iv
                    d = d.plusDays(k * iv)
                }
                while (steps++ < MAX_STEPS) { if (!accept(d)) break; d = d.plusDays(iv) }
            }
            Freq.WEEKLY -> {
                val days = (if (r.byDays.isEmpty()) listOf(item.date.dayOfWeek.value) else r.byDays).sorted()
                var weekStart = item.date.with(DayOfWeek.MONDAY)
                if (r.count == null && lookFrom > weekStart) {
                    val weeks = ChronoUnit.WEEKS.between(weekStart, lookFrom.with(DayOfWeek.MONDAY))
                    weekStart = weekStart.plusWeeks((weeks / iv) * iv)
                }
                outer@ while (steps++ < MAX_STEPS) {
                    for (dow in days) {
                        val d = weekStart.plusDays((dow - 1).toLong())
                        if (d < item.date) continue
                        if (!accept(d)) break@outer
                    }
                    weekStart = weekStart.plusWeeks(iv)
                }
            }
            Freq.MONTHLY -> {
                var monthIndex = 0L
                if (r.count == null && lookFrom > item.date) {
                    val months = ChronoUnit.MONTHS.between(item.date.withDayOfMonth(1), lookFrom.withDayOfMonth(1))
                    monthIndex = (months / iv) * iv
                }
                while (steps++ < MAX_STEPS) {
                    val first = item.date.withDayOfMonth(1).plusMonths(monthIndex)
                    if (first.isAfter(stop)) break
                    val d = dayInMonth(item, first, off)
                    if (d != null && d >= item.date && !accept(d)) break
                    monthIndex += iv
                }
            }
            Freq.YEARLY -> {
                var yearIndex = 0L
                if (r.count == null && lookFrom.year > item.date.year) {
                    yearIndex = ((lookFrom.year - item.date.year).toLong() / iv) * iv
                }
                while (steps++ < MAX_STEPS) {
                    val y = item.date.year + yearIndex
                    if (y > stop.year) break
                    val ok = !(item.date.monthValue == 2 && item.date.dayOfMonth == 29 && !java.time.Year.isLeap(y))
                    if (ok) { if (!accept(LocalDate.of(y.toInt(), item.date.monthValue, item.date.dayOfMonth))) break }
                    yearIndex += iv
                }
            }
            Freq.NONE -> {}
        }
        return out
    }

    fun occurrences(item: Item, from: LocalDate, to: LocalDate, off: DaysOff = DaysOff.NONE): List<Occ> {
        val span = Dates.daysBetween(item.date, item.lastDate)
        return startDates(item, from, to, off).map { Occ(item, it, it.plusDays(span)) }.filter { !it.end.isBefore(from) && !it.start.isAfter(to) }
    }

    // ---------- RRULE (RFC 5545) ----------
    private val dayCodes = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")

    /** The rule for the phone calendar. Null when no rule can say it (working days depend on your holiday list; see [phoneDates]). */
    fun toRRule(r: Repeat): String? {
        if (!r.isRepeating) return null
        if (r.freq == Freq.MONTHLY && r.monthRule == MonthRule.WORKDAY) return null
        val parts = ArrayList<String>()
        parts += "FREQ=" + r.freq.name
        if (r.interval > 1) parts += "INTERVAL=${r.interval}"
        if (r.freq == Freq.WEEKLY && r.byDays.isNotEmpty()) parts += "BYDAY=" + r.byDays.sorted().joinToString(",") { dayCodes[it - 1] }
        if (r.freq == Freq.MONTHLY && r.monthRule == MonthRule.LAST_DAY) parts += "BYMONTHDAY=-1"
        if (r.freq == Freq.MONTHLY && r.monthRule == MonthRule.WEEKDAY) parts += "BYDAY=${if (r.nth == 0) 1 else r.nth}${dayCodes[(r.byDays.firstOrNull() ?: 1) - 1]}"
        if (r.count != null) parts += "COUNT=${r.count}"
        else if (r.until != null) {
            // UNTIL in UTC at the end of that day; local dates are fine for all-day rules.
            parts += "UNTIL=" + r.until.toString().replace("-", "") + "T235959Z"
        }
        return parts.joinToString(";")
    }

    /**
     * What a plain rule can't say, as dates: days it must leave out and days it must add, through
     * [until]. Only for repeats that depend on the holiday list.
     */
    fun phoneDates(item: Item, off: DaysOff, until: LocalDate): Pair<List<LocalDate>, List<LocalDate>> {
        val r = item.repeat
        if (!r.needsDaysOff) return emptyList<LocalDate>() to emptyList()
        val real = startDates(item, item.date.minusDays(15), until, off)
        if (toRRule(r) == null) return emptyList<LocalDate>() to real
        val said = nominal(item, item.date, until, off)
        return (said - real.toSet()) to (real - said.toSet())
    }

    /** Reads the parts of an RRULE that Simplified understands. Returns null for rules it cannot show faithfully. */
    fun fromRRule(rule: String?): Repeat? {
        if (rule.isNullOrBlank()) return Repeat()
        val map = rule.removePrefix("RRULE:").split(';').mapNotNull {
            val i = it.indexOf('='); if (i <= 0) null else it.substring(0, i).uppercase() to it.substring(i + 1)
        }.toMap()
        val freq = when (map["FREQ"]?.uppercase()) {
            "DAILY" -> Freq.DAILY; "WEEKLY" -> Freq.WEEKLY; "MONTHLY" -> Freq.MONTHLY; "YEARLY" -> Freq.YEARLY
            else -> return null
        }
        val interval = map["INTERVAL"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        var byDays = emptyList<Int>()
        var monthRule = MonthRule.DATE
        var nth = 0
        val setPos = map["BYSETPOS"]?.toIntOrNull()
        map["BYDAY"]?.let { v ->
            val codes = v.split(',').map { it.trim().uppercase() }
            if (freq == Freq.MONTHLY) {
                // "2SA" is the 2nd Saturday; "SA" with BYSETPOS=2 says the same; Monday to Friday with BYSETPOS is a working day.
                val one = Regex("^([+-]?\\d)?(MO|TU|WE|TH|FR|SA|SU)$").find(codes.singleOrNull() ?: "")
                if (one != null) {
                    nth = one.groupValues[1].toIntOrNull() ?: setPos ?: return null
                    monthRule = MonthRule.WEEKDAY
                    byDays = listOf(dayCodes.indexOf(one.groupValues[2]) + 1)
                } else if (setPos != null && codes.toSet() == dayCodes.take(5).toSet()) { nth = setPos; monthRule = MonthRule.WORKDAY }
                else return null
                if (nth !in 1..5 && nth != -1) return null
                return@let
            }
            if (codes.any { it.length != 2 } || freq != Freq.WEEKLY) return null
            byDays = codes.mapNotNull { c -> dayCodes.indexOf(c).takeIf { it >= 0 }?.plus(1) }.sorted()
        }
        if (map.keys.any { it in setOf("BYWEEKNO", "BYYEARDAY", "BYHOUR", "BYMINUTE") } || (setPos != null && monthRule == MonthRule.DATE)) return null
        if (map["BYMONTHDAY"] != null && freq != Freq.MONTHLY) return null
        if (map["BYMONTHDAY"] == "-1") monthRule = MonthRule.LAST_DAY
        val count = map["COUNT"]?.toIntOrNull()
        val until = map["UNTIL"]?.let { u ->
            val digits = u.takeWhile { it.isDigit() }
            if (digits.length >= 8) runCatching { LocalDate.of(digits.substring(0, 4).toInt(), digits.substring(4, 6).toInt(), digits.substring(6, 8).toInt()) }.getOrNull() else null
        }
        return Repeat(freq, interval, byDays, until, count, monthRule = monthRule, nth = nth)
    }

    /** Parses RFC 5545 durations like P1D, PT1H30M, PT3600S, P1W. Returns seconds. */
    fun durationSeconds(d: String?): Long? {
        if (d.isNullOrBlank()) return null
        val m = Regex("^([+-])?P(?:(\\d+)W)?(?:(\\d+)D)?(?:T(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?)?$").find(d.trim().uppercase()) ?: return null
        fun g(i: Int) = m.groupValues[i].ifEmpty { "0" }.toLong()
        val secs = g(2) * 604800 + g(3) * 86400 + g(4) * 3600 + g(5) * 60 + g(6)
        return if (m.groupValues[1] == "-") -secs else secs
    }

    fun describe(r: Repeat, start: LocalDate): String {
        if (!r.isRepeating) return ""
        val every = if (r.interval > 1) "every ${r.interval} " else "every "
        val base = when (r.freq) {
            Freq.DAILY -> if (r.interval > 1) "${every}days" else if (r.holiday == HolidayRule.SKIP) "every working day" else "every day"
            Freq.WEEKLY -> {
                val days = (if (r.byDays.isEmpty()) listOf(start.dayOfWeek.value) else r.byDays).map { Dates.dowShort(DayOfWeek.of(it)) }
                if (r.interval > 1) "${every}weeks on ${days.joinToString(", ")}" else "every ${days.joinToString(", ")}"
            }
            Freq.MONTHLY -> SmartWords.rule(r, start)?.let { it + " of every " + if (r.interval > 1) "${r.interval} months" else "month" } ?: (if (r.interval > 1) "${every}months" else "every month") + " on the ${ordinal(start.dayOfMonth)}"
            Freq.YEARLY -> if (r.interval > 1) "${every}years" else "every year"
            Freq.NONE -> ""
        }
        val end = when {
            r.count != null -> ", ${r.count} times"
            r.until != null -> ", until ${Dates.shortDay(r.until)}"
            else -> ""
        }
        val onOff = when (r.holiday) {
            HolidayRule.KEEP -> ""
            HolidayRule.SKIP -> if (r.freq == Freq.DAILY && r.interval == 1) "" else ", not on holidays"
            HolidayRule.BEFORE -> ", or the working day before"
            HolidayRule.AFTER -> ", or the working day after"
        }
        return base + (if (r.freq == Freq.MONTHLY && r.monthRule == MonthRule.WORKDAY) "" else onOff) + end
    }

    fun ordinal(n: Int): String = n.toString() + when {
        n % 100 in 11..13 -> "th"
        n % 10 == 1 -> "st"
        n % 10 == 2 -> "nd"
        n % 10 == 3 -> "rd"
        else -> "th"
    }
}
