package com.simplified.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A task in the week review. [times] counts the days a repeating task was ticked. */
data class ReviewTask(
    val key: String,
    val title: String,
    val date: LocalDate?,
    val priority: Priority,
    val categoryId: String,
    val listTitle: String? = null,
    val times: Int = 1,
)

/** How full a day of next week is. Leave is a tint, not load. */
data class DayLoad(val date: LocalDate, val tasks: Int, val events: Int, val onLeave: Boolean, val marks: List<String>, val titles: List<String>) {
    val total: Int get() = tasks + events
}

data class WeekFocus(val date: LocalDate, val title: String, val done: Boolean)

data class WeekReview(
    val start: LocalDate,
    val end: LocalDate,
    val done: List<ReviewTask>,
    val open: List<ReviewTask>,
    val days: List<Pair<LocalDate, Progress>>,
    val focus: List<WeekFocus>,
    val next: List<DayLoad>,
) {
    val doneCount: Int get() = done.sumOf { it.times }
    val nextStart: LocalDate get() = end.plusDays(1)
    val nextEnd: LocalDate get() = end.plusDays(7)
    /** The fullest day of next week (the earliest one on a tie), if anything is planned. */
    val busiest: DayLoad? get() = next.filter { it.total > 0 }.maxWithOrNull(compareBy<DayLoad> { it.total }.thenByDescending { it.date })
}

/**
 * The Friday review: what got done this week, what is still open, each day's focus, and how full
 * next week already is. One tap turns it into text for Claude.
 */
object Review {
    /** The review card shows from Friday to the end of the week. */
    fun isReviewDay(d: LocalDate, weekStart: Int): Boolean {
        val start = Dates.weekStartOf(d, weekStart)
        val friday = (0..6).map { start.plusDays(it.toLong()) }.first { it.dayOfWeek == DayOfWeek.FRIDAY }
        return !d.isBefore(friday)
    }

    fun build(data: AppData, start: LocalDate, today: LocalDate, zone: ZoneId): WeekReview {
        val end = start.plusDays(6)
        val index = CalendarIndex(data, start, end.plusDays(7), ignoreFilters = true)
        fun dayOf(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        fun inWeek(d: LocalDate) = !d.isBefore(start) && !d.isAfter(end)

        // Done: by when it was ticked; for older ticks (no time kept), by the task's own date.
        val done = ArrayList<ReviewTask>()
        for (it in data.items) {
            if (it.type != ItemType.TASK) continue
            if (it.repeat.isRepeating) {
                val days = it.doneOn.filter { d -> inWeek(d) }
                if (days.isNotEmpty()) done += ReviewTask("i/" + it.id, it.title, days.max(), it.priority, it.category, times = days.size)
            } else if (it.done) {
                val counted = if (it.doneAt > 0) inWeek(dayOf(it.doneAt)) else !it.date.isAfter(end) && !it.lastDate.isBefore(start)
                if (counted) done += ReviewTask("i/" + it.id, it.title, if (it.doneAt > 0) dayOf(it.doneAt) else it.date, it.priority, it.category)
            }
        }
        for (l in data.lists) for (t in l.tasks) {
            if (!t.done) continue
            val counted = if (t.doneAt > 0) inWeek(dayOf(t.doneAt)) else t.due != null && inWeek(t.due)
            if (counted) done += ReviewTask("l/" + l.id + "/" + t.id, t.text, if (t.doneAt > 0) dayOf(t.doneAt) else t.due, t.priority, l.category, l.title)
        }
        done.sortWith(compareBy<ReviewTask>({ it.date }, { it.title.lowercase() }))

        // Still open: unfinished one-off tasks up to today. This week also carries older ones;
        // a past week shows only its own; a week that hasn't come yet has nothing open.
        val open = if (start.isAfter(today)) emptyList() else {
            val thisWeek = !today.isAfter(end)
            Today.carriedOver(data, minOf(end, today).plusDays(1))
                .filter { thisWeek || !it.from.isBefore(start) }
                .map { c ->
                    when (c) {
                        is Carried.ItemTask -> ReviewTask(c.key, c.title, c.from, c.priority, c.item.category)
                        is Carried.ListItem -> ReviewTask(c.key, c.title, c.from, c.priority, c.list.category, c.list.title)
                    }
                }
        }

        val days = (0..6).map { i -> start.plusDays(i.toLong()).let { d -> d to Today.progress(index, d) } }
        val focus = (0..6).mapNotNull { i ->
            val d = start.plusDays(i.toLong())
            Today.focusView(data, index, d)?.let { WeekFocus(d, it.title, it.done) }
        }
        val next = (1..7).map { i ->
            val d = end.plusDays(i.toLong())
            val info = index.day(d)
            val rows = index.agendaRows(d).filter { r ->
                when (r) {
                    is AgendaRow.Entry -> !index.isLeave(r.occ) && (!r.isMiddleOfSpan || r.milestonesToday != null) &&
                        r.occ.item.type != ItemType.NOTE && !(r.occ.item.type == ItemType.TASK && r.occ.item.isDoneOn(d))
                    is AgendaRow.Task -> !r.due.task.done
                }
            }
            val tasks = rows.count { it is AgendaRow.Task || (it is AgendaRow.Entry && it.occ.item.type == ItemType.TASK) }
            val titles = rows.take(3).map { r ->
                when (r) {
                    is AgendaRow.Entry -> (r.shownTime()?.let { Dates.time(it, data.settings.use24h) + " " } ?: "") + r.occ.item.title +
                        (r.milestonesToday?.let { ms -> " · " + ms.joinToString(", ") { it.label } } ?: "")
                    is AgendaRow.Task -> r.due.task.text
                }
            }
            DayLoad(d, tasks, rows.size - tasks, info.onLeave, info.holidays.map { it.title } + info.office.map { "Office: " + it.title }, titles)
        }
        return WeekReview(start, end, done, open, days, focus, next)
    }

    /** The review as text for Claude, with names swapped for codes and contacts hidden unless [mask] is off. */
    fun text(data: AppData, r: WeekReview, today: LocalDate, mask: Boolean = true): String {
        val masker = Masker(if (mask) data.masks else emptyList(), mask)
        fun label(t: ReviewTask) = (if (t.listTitle != null) "[List: ${t.listTitle}] " else "[${data.category(t.categoryId).name}] ") + t.title
        val sb = StringBuilder()
        sb.append("# Week review: ${Dates.shortDay(r.start)} to ${Dates.shortDay(r.end)} ${r.end.year}\n")
        sb.append("From Simplified, made on ${Dates.shortDay(today)}.")
        if (mask) sb.append(" Names are replaced by codes (P1, P2…) and contact details are hidden.")
        sb.append("\n\n## Done (${r.doneCount})\n")
        if (r.done.isEmpty()) sb.append("- Nothing ticked off\n")
        r.done.forEach { t ->
            sb.append("- ").append(label(t))
            if (t.times > 1) sb.append(" (${t.times} times)") else t.date?.let { sb.append(" (${Dates.shortDay(it)})") }
            sb.append('\n')
        }
        sb.append("\n## Still open (${r.open.size})\n")
        if (r.open.isEmpty()) sb.append("- Nothing left open\n")
        r.open.forEach { t ->
            sb.append("- ").append(label(t))
            val bits = listOfNotNull(t.date?.let { "from ${Dates.shortDay(it)}" }, if (t.priority != Priority.NONE) "${t.priority.name.lowercase()} priority" else null)
            if (bits.isNotEmpty()) sb.append(" (").append(bits.joinToString(", ")).append(")")
            sb.append('\n')
        }
        if (r.focus.isNotEmpty()) {
            sb.append("\n## Focus each day\n")
            r.focus.forEach { f -> sb.append("- ${Dates.shortDay(f.date)}: ${f.title} (${if (f.done) "done" else "not done"})\n") }
        }
        sb.append("\n## Next week: ${Dates.shortDay(r.nextStart)} to ${Dates.shortDay(r.nextEnd)}\n")
        r.next.forEach { l ->
            val parts = ArrayList<String>()
            if (l.onLeave) parts += "on leave"
            parts += l.marks
            if (l.tasks > 0) parts += "${l.tasks} task${if (l.tasks > 1) "s" else ""}"
            if (l.events > 0) parts += "${l.events} event${if (l.events > 1) "s" else ""}"
            if (parts.isEmpty()) parts += "nothing planned"
            sb.append("- ${Dates.shortDay(l.date)}: ${parts.joinToString(", ")}")
            if (l.titles.isNotEmpty()) sb.append(" — ").append(l.titles.joinToString("; "))
            sb.append('\n')
        }
        r.busiest?.let { sb.append("Busiest day: ${Dates.shortDay(it.date)} (${it.total} planned)\n") }
        sb.append("\n---\nThis is my week from Simplified. Please review it with me: what went well, what keeps slipping, and how to plan next week around what's already booked. Ask me before adding anything to my calendar, and confirm any times with me.\n")
        return masker.apply(sb.toString())
    }
}
