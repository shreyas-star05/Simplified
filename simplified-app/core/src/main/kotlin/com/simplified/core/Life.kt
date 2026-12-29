package com.simplified.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** A part of your life with a name and a colour: school, a degree, a job, a city. No [end] means it is still going. */
data class Chapter(val id: String, val name: String, val start: LocalDate, val end: LocalDate? = null, val color: Long = 0xFF0B63B5)

/** Your life in weeks. Nothing shows until you give a birth date; it stays on this phone and never goes into an export. */
data class Life(val birth: LocalDate? = null, val years: Int = 100, val chapters: List<Chapter> = emptyList())

/**
 * One row per year of age, 52 boxes to a row. A year is 52 weeks and a day or two, so the last box
 * of each row takes the odd days: every birthday starts a new row, and no day falls outside the grid.
 */
object LifeGrid {
    const val COLS = 52
    val COLORS = listOf(0xFF0B63B5, 0xFF2E9E5B, 0xFFE07A1F, 0xFF8E3BB7, 0xFFC2255C, 0xFF0C8599, 0xFFB08900, 0xFF5C6370)

    data class Box(val age: Int, val week: Int)

    /** The birthday that starts the row for [age]. Born on 29 February, it is 1 March in other years. */
    fun rowStart(birth: LocalDate, age: Int): LocalDate {
        val d = birth.plusYears(age.toLong())
        return if (birth.monthValue == 2 && birth.dayOfMonth == 29 && d.dayOfMonth == 28) d.plusDays(1) else d
    }

    fun boxOf(birth: LocalDate, day: LocalDate): Box? {
        if (day < birth) return null
        var age = ChronoUnit.YEARS.between(birth, day).toInt()
        if (day < rowStart(birth, age)) age--
        val days = ChronoUnit.DAYS.between(rowStart(birth, age), day).toInt()
        return Box(age, (days / 7).coerceAtMost(COLS - 1))
    }

    fun first(birth: LocalDate, b: Box): LocalDate = rowStart(birth, b.age).plusDays(b.week * 7L)
    fun last(birth: LocalDate, b: Box): LocalDate = if (b.week == COLS - 1) rowStart(birth, b.age + 1).minusDays(1) else first(birth, b).plusDays(6)

    /** The chapter a box belongs to. When two overlap, the one that started later wins (a job inside a city). */
    fun chapterOf(life: Life, b: Box, today: LocalDate): Chapter? {
        val birth = life.birth ?: return null
        val from = first(birth, b); val to = last(birth, b)
        return life.chapters.filter { it.start <= to && (it.end ?: today) >= from }.maxByOrNull { it.start }
    }

    data class Stats(val weeksLived: Int, val weeksLeft: Int, val percent: Int, val age: Int, val weeksToBirthday: Int)

    fun stats(life: Life, today: LocalDate): Stats? {
        val birth = life.birth ?: return null
        val now = boxOf(birth, today) ?: return null
        val lived = (now.age * COLS + now.week).coerceAtMost(life.years * COLS)
        val total = life.years * COLS
        return Stats(lived, total - lived, lived * 100 / total, now.age, (ChronoUnit.DAYS.between(today, rowStart(birth, now.age + 1)).toInt() + 6) / 7)
    }

    /** Boxes with something on them from the calendar: goals, and plans of a week or longer. Past and future. */
    fun marks(data: AppData): Map<Box, List<String>> {
        val birth = data.life.birth ?: return emptyMap()
        val out = LinkedHashMap<Box, MutableList<String>>()
        fun put(d: LocalDate, s: String) { val b = boxOf(birth, d) ?: return; if (b.age < data.life.years) out.getOrPut(b) { ArrayList() }.let { if (s !in it) it += s } }
        data.layers.filter { it.kind == LayerKind.GOAL }.forEach { put(it.lastDate, it.title) }
        data.items.filter { !it.repeat.isRepeating && it.isMultiDay && it.category !in data.leaveCategoryIds && Dates.daysBetween(it.date, it.lastDate) >= 2 }.forEach { put(it.date, it.title) }
        return out
    }
}
