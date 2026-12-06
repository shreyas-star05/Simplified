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

    /** Start dates of an item's repeats that fall in [from]..[to] (inclusive), honouring until, count and skipped dates. */
    fun startDates(item: Item, from: LocalDate, to: LocalDate): List<LocalDate> {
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
            if (!d.isBefore(lookFrom) && d !in r.exDates) out += d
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
                val dom = item.date.dayOfMonth
                var monthIndex = 0L
                if (r.count == null && lookFrom > item.date) {
                    val months = ChronoUnit.MONTHS.between(item.date.withDayOfMonth(1), lookFrom.withDayOfMonth(1))
                    monthIndex = (months / iv) * iv
                }
                while (steps++ < MAX_STEPS) {
                    val first = item.date.withDayOfMonth(1).plusMonths(monthIndex)
                    if (first.isAfter(stop)) break
                    if (dom <= first.lengthOfMonth()) { if (!accept(first.withDayOfMonth(dom))) break }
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

    fun occurrences(item: Item, from: LocalDate, to: LocalDate): List<Occ> {
        val span = Dates.daysBetween(item.date, item.lastDate)
        return startDates(item, from, to).map { Occ(item, it, it.plusDays(span)) }.filter { !it.end.isBefore(from) && !it.start.isAfter(to) }
    }

    // ---------- RRULE (RFC 5545) ----------
    private val dayCodes = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")

    fun toRRule(r: Repeat): String? {
        if (!r.isRepeating) return null
        val parts = ArrayList<String>()
        parts += "FREQ=" + r.freq.name
        if (r.interval > 1) parts += "INTERVAL=${r.interval}"
        if (r.freq == Freq.WEEKLY && r.byDays.isNotEmpty()) parts += "BYDAY=" + r.byDays.sorted().joinToString(",") { dayCodes[it - 1] }
        if (r.count != null) parts += "COUNT=${r.count}"
        else if (r.until != null) {
            // UNTIL in UTC at the end of that day; local dates are fine for all-day rules.
            parts += "UNTIL=" + r.until.toString().replace("-", "") + "T235959Z"
        }
        return parts.joinToString(";")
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
        map["BYDAY"]?.let { v ->
            val codes = v.split(',').map { it.trim().uppercase() }
            // "2SA" style (nth weekday of month) is not supported yet.
            if (codes.any { it.length != 2 } || freq != Freq.WEEKLY) return null
            byDays = codes.mapNotNull { c -> dayCodes.indexOf(c).takeIf { it >= 0 }?.plus(1) }.sorted()
        }
        if (map.keys.any { it in setOf("BYSETPOS", "BYWEEKNO", "BYYEARDAY", "BYHOUR", "BYMINUTE") }) return null
        if (map["BYMONTHDAY"] != null && freq != Freq.MONTHLY) return null
        val count = map["COUNT"]?.toIntOrNull()
        val until = map["UNTIL"]?.let { u ->
            val digits = u.takeWhile { it.isDigit() }
            if (digits.length >= 8) runCatching { LocalDate.of(digits.substring(0, 4).toInt(), digits.substring(4, 6).toInt(), digits.substring(6, 8).toInt()) }.getOrNull() else null
        }
        return Repeat(freq, interval, byDays, until, count)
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
            Freq.DAILY -> if (r.interval > 1) "${every}days" else "every day"
            Freq.WEEKLY -> {
                val days = (if (r.byDays.isEmpty()) listOf(start.dayOfWeek.value) else r.byDays).map { Dates.dowShort(DayOfWeek.of(it)) }
                if (r.interval > 1) "${every}weeks on ${days.joinToString(", ")}" else "every ${days.joinToString(", ")}"
            }
            Freq.MONTHLY -> (if (r.interval > 1) "${every}months" else "every month") + " on the ${ordinal(start.dayOfMonth)}"
            Freq.YEARLY -> if (r.interval > 1) "${every}years" else "every year"
            Freq.NONE -> ""
        }
        val end = when {
            r.count != null -> ", ${r.count} times"
            r.until != null -> ", until ${Dates.shortDay(r.until)}"
            else -> ""
        }
        return base + end
    }

    fun ordinal(n: Int): String = n.toString() + when {
        n % 100 in 11..13 -> "th"
        n % 10 == 1 -> "st"
        n % 10 == 2 -> "nd"
        n % 10 == 3 -> "rd"
        else -> "th"
    }
}
