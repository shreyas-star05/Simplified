package com.simplified.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID

object Defaults {
    fun categories(): List<Category> = listOf(
        Category("work", "Work", 0xFF5A48C4, "💼"),
        Category("leave", "Leave", 0xFFE8892B, "🌴", kind = CatKind.LEAVE),
        Category("personal", "Personal", 0xFFE4002B, "✨"),
        Category("travel", "Travel", 0xFF0B6BB8, "✈️"),
        Category("family", "Family", 0xFFC98A12, "🏡"),
        Category("finance", "Finance", 0xFF0F8A7E, "₹"),
        Category("health", "Health", 0xFF2E9E5B, "💪"),
    )

    /** Colours offered when adding or recolouring a category. */
    val categoryColors: List<Long> = listOf(
        0xFFE4002B, 0xFFF0592A, 0xFFE8892B, 0xFFC98A12, 0xFF8DA316, 0xFF2E9E5B, 0xFF0F8A7E,
        0xFF0B8DB8, 0xFF0B6BB8, 0xFF3D5AFE, 0xFF5A48C4, 0xFF8E44AD, 0xFFC2185B, 0xFF6D4C41, 0xFF546E7A,
    )

    fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(16)
}

object Dates {
    private val iso: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private val hm: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun parseDate(s: String?): LocalDate? = try {
        if (s.isNullOrBlank()) null else LocalDate.parse(s.trim().take(10), iso)
    } catch (e: Exception) {
        null
    }

    /** Accepts 21:00, 9:00, 9 PM, 9:30pm. */
    fun parseTime(s: String?): LocalTime? {
        if (s.isNullOrBlank()) return null
        val t = s.trim().lowercase(Locale.ROOT).replace(".", ":")
        val m = Regex("^(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?$").find(t) ?: return null
        var h = m.groupValues[1].toInt()
        val min = m.groupValues[2].ifEmpty { "0" }.toInt()
        val ap = m.groupValues[3]
        if (ap == "pm" && h < 12) h += 12
        if (ap == "am" && h == 12) h = 0
        if (h !in 0..23 || min !in 0..59) return null
        return LocalTime.of(h, min)
    }

    fun dateStr(d: LocalDate): String = d.format(iso)
    fun timeStr(t: LocalTime): String = t.format(hm)

    fun dayFraction(t: LocalTime?): Float? = t?.let { (it.hour * 60 + it.minute) / 1440f }

    fun shortDay(d: LocalDate): String =
        d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + d.dayOfMonth + " " +
            d.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)

    fun longDay(d: LocalDate): String =
        d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH) + ", " + d.dayOfMonth + " " +
            d.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)

    fun monthName(month: Int): String = java.time.Month.of(month).getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    fun monthShort(month: Int): String = java.time.Month.of(month).getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
    fun dowShort(d: DayOfWeek): String = d.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
    fun dowNarrow(d: DayOfWeek): String = d.getDisplayName(TextStyle.NARROW, Locale.ENGLISH)

    fun time(t: LocalTime, use24h: Boolean): String = if (use24h) t.format(hm) else {
        val h = if (t.hour % 12 == 0) 12 else t.hour % 12
        val ap = if (t.hour < 12) "AM" else "PM"
        if (t.minute == 0) "$h $ap" else "$h:${t.minute.toString().padStart(2, '0')} $ap"
    }

    /** "9:30" and "PM" separately, for the big time column. */
    fun timeParts(t: LocalTime, use24h: Boolean): Pair<String, String> = if (use24h) t.format(hm) to "" else {
        val h = if (t.hour % 12 == 0) 12 else t.hour % 12
        "$h:${t.minute.toString().padStart(2, '0')}" to (if (t.hour < 12) "AM" else "PM")
    }

    fun daysBetween(a: LocalDate, b: LocalDate): Long = ChronoUnit.DAYS.between(a, b)

    /** First day of the week containing [d], for a week that starts on ISO day [weekStart] (1 = Monday). */
    fun weekStartOf(d: LocalDate, weekStart: Int): LocalDate {
        val diff = ((d.dayOfWeek.value - weekStart) % 7 + 7) % 7
        return d.minusDays(diff.toLong())
    }

    fun relativeLabel(d: LocalDate, today: LocalDate): String = when (daysBetween(today, d)) {
        0L -> "Today"
        1L -> "Tomorrow"
        -1L -> "Yesterday"
        else -> shortDay(d)
    }

    fun minutesLabel(m: Int): String = when {
        m == 0 -> "At the time"
        m % 10080 == 0 -> "${m / 10080} wk before"
        m % 1440 == 0 -> "${m / 1440} day${if (m / 1440 > 1) "s" else ""} before"
        m % 60 == 0 -> "${m / 60} hr before"
        else -> "$m min before"
    }

    fun allDayReminderLabel(m: Int, atMin: Int, use24h: Boolean): String {
        val at = time(LocalTime.of((atMin / 60).coerceIn(0, 23), atMin % 60), use24h)
        return when {
            m <= 0 -> "On the day, $at"
            m % 10080 == 0 -> "${m / 10080} wk before, $at"
            else -> "${(m + 1439) / 1440} day${if ((m + 1439) / 1440 > 1) "s" else ""} before, $at"
        }
    }
}
