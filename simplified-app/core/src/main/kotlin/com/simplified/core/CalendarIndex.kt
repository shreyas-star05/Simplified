package com.simplified.core

import java.time.LocalDate
import java.time.LocalTime

/** A list task with a due date, as it appears on the calendar. */
data class DueTask(val list: TaskList, val task: ListTask) {
    val key: String get() = list.id + "/" + task.id
}

data class DayInfo(
    val date: LocalDate,
    /** Occurrences that are not multi-day lines (or all of them when lines are off), excluding leave. */
    val singles: List<Occ>,
    /** Multi-day occurrences covering this day, excluding leave. */
    val spans: List<Occ>,
    val milestones: List<Pair<Occ, Milestone>>,
    val tasks: List<DueTask>,
    val onLeave: Boolean,
    val leaveOccs: List<Occ>,
    val holidays: List<LayerEntry>,
    val office: List<LayerEntry>,
    val seasons: List<LayerEntry>,
    val goals: List<LayerEntry>,
) {
    val isHoliday: Boolean get() = holidays.isNotEmpty() || office.isNotEmpty()
    val busyCount: Int get() = singles.size + spans.size + tasks.size
    val isEmpty: Boolean get() = singles.isEmpty() && spans.isEmpty() && tasks.isEmpty() && milestones.isEmpty() &&
        !onLeave && holidays.isEmpty() && office.isEmpty() && seasons.isEmpty() && goals.isEmpty()
}

/**
 * Everything the calendar needs for a date range, computed once. Respects the hidden-category filter
 * and the layer switches in the settings.
 */
class CalendarIndex(val data: AppData, val from: LocalDate, val to: LocalDate, ignoreFilters: Boolean = false) {
    private val s = data.settings
    private val hidden: Set<String> = if (ignoreFilters) emptySet() else s.hiddenCategories + data.categories.filter { it.hidden }.map { it.id }
    private val leaveIds = data.leaveCategoryIds

    val occs: List<Occ> = data.items.asSequence()
        .filter { it.category !in hidden }
        .flatMap { Recurrence.occurrences(it, from, to, data.daysOff).asSequence() }
        .toList()

    val dueTasks: List<Pair<LocalDate, DueTask>> = data.lists.asSequence()
        .filter { it.showOnCalendar && it.category !in hidden }
        .flatMap { l -> l.tasks.asSequence().filter { t -> t.due != null && !t.due.isBefore(from) && !t.due.isAfter(to) }.map { t -> t.due!! to DueTask(l, t) } }
        .toList()

    val layers: List<LayerEntry> = data.layers.filter { l ->
        (ignoreFilters || when (l.kind) {
            LayerKind.HOLIDAY -> s.showHolidays
            LayerKind.OFFICE -> s.showOffice
            LayerKind.SEASON -> s.showSeasons
            LayerKind.GOAL -> s.showGoals
        }) && !l.lastDate.isBefore(from) && !l.date.isAfter(to)
    }

    private val cache = HashMap<LocalDate, DayInfo>()

    fun isLeave(o: Occ): Boolean = o.item.category in leaveIds

    fun day(d: LocalDate): DayInfo = cache.getOrPut(d) { build(d) }

    private fun build(d: LocalDate): DayInfo {
        val here = occs.filter { it.covers(d) }
        val leave = here.filter { isLeave(it) }
        val rest = here.filter { !isLeave(it) }
        val linesOn = s.multiDayAsLines
        val spans = rest.filter { it.isSpan }
        val singles = if (linesOn) rest.filter { !it.isSpan } else rest
        val ms = rest.flatMap { o -> o.item.milestones.filter { it.date == d }.map { o to it } }
            .sortedBy { it.second.time ?: LocalTime.MIDNIGHT }
        val lay = layers.filter { it.covers(d) }
        return DayInfo(
            date = d,
            singles = singles.sortedWith(compareBy({ it.item.time == null && !it.isSpan }, { it.item.time ?: LocalTime.MIN }, { it.item.title.lowercase() })),
            spans = spans.sortedBy { it.start },
            milestones = ms,
            tasks = dueTasks.filter { it.first == d }.map { it.second }.sortedBy { it.task.done },
            onLeave = leave.isNotEmpty(),
            leaveOccs = leave,
            holidays = lay.filter { it.kind == LayerKind.HOLIDAY },
            office = lay.filter { it.kind == LayerKind.OFFICE },
            seasons = lay.filter { it.kind == LayerKind.SEASON },
            goals = lay.filter { it.kind == LayerKind.GOAL },
        )
    }

    /** Rows for the day panel and agenda, in the order they should be read. */
    fun agendaRows(d: LocalDate): List<AgendaRow> {
        val info = day(d)
        val rows = ArrayList<AgendaRow>()
        info.leaveOccs.forEach { rows += AgendaRow.Entry(it, d, null) }
        info.spans.forEach { o ->
            val todays = info.milestones.filter { it.first.key == o.key }.map { it.second }
            rows += AgendaRow.Entry(o, d, todays.ifEmpty { null })
        }
        info.singles.forEach { rows += AgendaRow.Entry(it, d, null) }
        info.tasks.forEach { rows += AgendaRow.Task(it, d) }
        return rows.sortedWith(compareBy({ it.sortTime() == null }, { it.sortTime() ?: LocalTime.MIN }))
    }
}

sealed class AgendaRow {
    abstract val date: LocalDate
    abstract fun sortTime(): LocalTime?

    data class Entry(val occ: Occ, override val date: LocalDate, val milestonesToday: List<Milestone>?) : AgendaRow() {
        val isMiddleOfSpan: Boolean get() = occ.isSpan && date != occ.start
        /** The time to show: a milestone's time, the start time on the first day, the end time on the last day. */
        fun shownTime(): LocalTime? = when {
            milestonesToday != null -> milestonesToday.firstOrNull { it.time != null }?.time
            occ.isSpan && date == occ.start -> occ.item.time
            occ.isSpan && date == occ.end -> null
            occ.isSpan -> null
            else -> occ.item.time
        }
        override fun sortTime(): LocalTime? = shownTime()
    }

    data class Task(val due: DueTask, override val date: LocalDate) : AgendaRow() {
        override fun sortTime(): LocalTime? = due.task.dueTime
    }
}
