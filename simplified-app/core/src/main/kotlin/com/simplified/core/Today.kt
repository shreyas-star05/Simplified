package com.simplified.core

import java.time.LocalDate
import java.time.LocalTime

/** How much of a day's ticking is done. Only tasks count: events can't be ticked. */
data class Progress(val done: Int, val total: Int) {
    val left: Int get() = total - done
    val fraction: Float get() = if (total == 0) 0f else done.toFloat() / total
    val percent: Int get() = if (total == 0) 0 else Math.round(fraction * 100)
    /** Every task ticked (and there was at least one). */
    val complete: Boolean get() = total > 0 && done == total
    /** How far the percentage has turned green: 0 below three quarters done, 1 when everything is done. */
    val glow: Float get() = if (total == 0) 0f else ((fraction - 0.75f) / 0.25f).coerceIn(0f, 1f)
}

/** A task on a day, from the calendar or a list, as the widget and the focus picker show it. */
data class DayTask(
    /** "i/<item id>" or "l/<list id>/<task id>". */
    val key: String,
    val title: String,
    val time: LocalTime?,
    val priority: Priority,
    val done: Boolean,
    val categoryId: String,
    val listTitle: String? = null,
)

/** A day's focus as shown: a linked task while it is still on that day, otherwise your own words. */
data class FocusView(val day: LocalDate, val title: String, val done: Boolean, val task: DayTask?, val focus: DayFocus)

/** One pebble in the Today card: a category with its share of the day. */
data class Pebble(val categoryId: String, val progress: Progress, val events: Int)

/** An unfinished one-off task from an earlier day. */
sealed class Carried {
    abstract val from: LocalDate
    abstract val title: String
    abstract val priority: Priority
    abstract val key: String

    data class ItemTask(val item: Item) : Carried() {
        override val from: LocalDate get() = item.lastDate
        override val title: String get() = item.title
        override val priority: Priority get() = item.priority
        override val key: String get() = "i/" + item.id
    }

    data class ListItem(val list: TaskList, val task: ListTask) : Carried() {
        override val from: LocalDate get() = task.due!!
        override val title: String get() = task.text
        override val priority: Priority get() = task.priority
        override val key: String get() = "l/" + list.id + "/" + task.id
    }
}

object Today {
    /** How far back unfinished tasks are still carried over. Older ones are left where they are. */
    const val CARRY_DAYS = 60L

    private fun taskOccs(info: DayInfo): List<Occ> = (info.singles + info.spans + info.leaveOccs).filter { it.item.type == ItemType.TASK }

    /** "Good morning, Shreyas". No name: just "Good morning". Late at night: "Hello". */
    fun greeting(hour: Int, name: String): String {
        val part = when (hour) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..23 -> "Good evening"
            else -> "Hello"
        }
        val n = name.trim()
        return if (n.isEmpty()) part else "$part, $n"
    }

    /**
     * The day's tasks, the same ones [progress] counts: open ones first (timed by time, then by
     * priority), then the done ones.
     */
    fun dayTasks(index: CalendarIndex, d: LocalDate): List<DayTask> {
        val info = index.day(d)
        val items = taskOccs(info).map { o ->
            DayTask("i/" + o.item.id, o.item.title, if (o.isSpan && d != o.start) null else o.item.time, o.item.priority, o.item.isDoneOn(d), o.item.category)
        }
        val listed = info.tasks.map { t -> DayTask("l/" + t.list.id + "/" + t.task.id, t.task.text, t.task.dueTime, t.task.priority, t.task.done, t.list.category, t.list.title) }
        return (items + listed).sortedWith(
            compareBy<DayTask>({ it.done }, { it.time == null }, { it.time ?: LocalTime.MIN }, { -it.priority.ordinal }, { it.title.lowercase() }),
        )
    }

    /**
     * The tasks the home-screen widget shows as bubbles: only open ones, high priority first (those
     * are lit), then the rest in [dayTasks] order (timed by time, then by priority).
     */
    fun widgetTasks(index: CalendarIndex, d: LocalDate): List<DayTask> =
        dayTasks(index, d).filter { !it.done }.sortedBy { if (it.priority == Priority.HIGH) 0 else 1 }

    // ------------------------------------------------------------------ focus

    fun focusView(data: AppData, index: CalendarIndex, d: LocalDate): FocusView? {
        val f = data.focus[d] ?: return null
        val task = f.ref?.let { ref -> dayTasks(index, d).firstOrNull { it.key == ref } }
        return if (task != null) FocusView(d, task.title, task.done, task, f) else FocusView(d, f.text, f.done, null, f)
    }

    /** Sets (or with null or blank words, clears) a day's focus. */
    fun withFocus(data: AppData, d: LocalDate, f: DayFocus?): AppData {
        val clean = f?.copy(text = f.text.trim().take(Codec.FOCUS_MAX))?.takeIf { it.text.isNotEmpty() }
        return data.copy(focus = if (clean == null) data.focus - d else data.focus + (d to clean))
    }

    /** Ticks the focus: a linked task is ticked itself, your own words keep their own tick. */
    fun setFocusDone(data: AppData, d: LocalDate, done: Boolean, now: Long): AppData {
        val v = focusView(data, CalendarIndex(data, d, d), d) ?: return data
        return if (v.task != null) Ops.setDoneByKey(data, v.task.key, d, done, now)
        else data.copy(focus = data.focus + (d to v.focus.copy(done = done)))
    }

    /** Turns a focus in your own words into a task on that day, and links the focus to it. */
    fun focusAsTask(data: AppData, d: LocalDate, task: Item): AppData {
        val f = data.focus[d] ?: return data
        return data.copy(items = data.items + task, focus = data.focus + (d to f.copy(text = task.title, ref = "i/" + task.id)))
    }

    fun progress(index: CalendarIndex, d: LocalDate): Progress {
        val info = index.day(d)
        val occs = taskOccs(info)
        val done = occs.count { it.item.isDoneOn(d) } + info.tasks.count { it.task.done }
        return Progress(done, occs.size + info.tasks.size)
    }

    /**
     * The categories in play on a day, biggest first: tasks first, then events. At most [max]; the
     * Today card draws one pebble per category, so a busy day stacks taller.
     */
    fun pebbles(index: CalendarIndex, d: LocalDate, max: Int = 4): List<Pebble> {
        val info = index.day(d)
        val done = HashMap<String, Int>()
        val total = HashMap<String, Int>()
        val events = HashMap<String, Int>()
        taskOccs(info).forEach { o ->
            val c = o.item.category
            total[c] = (total[c] ?: 0) + 1
            if (o.item.isDoneOn(d)) done[c] = (done[c] ?: 0) + 1
        }
        info.tasks.forEach { t ->
            val c = t.list.category
            total[c] = (total[c] ?: 0) + 1
            if (t.task.done) done[c] = (done[c] ?: 0) + 1
        }
        (info.singles + info.spans).filter { it.item.type != ItemType.TASK }.forEach { o ->
            events[o.item.category] = (events[o.item.category] ?: 0) + 1
        }
        val cats = (total.keys + events.keys).distinct()
        return cats.map { c -> Pebble(c, Progress(done[c] ?: 0, total[c] ?: 0), events[c] ?: 0) }
            .sortedWith(compareByDescending<Pebble> { it.progress.total }.thenByDescending { it.events }.thenBy { c -> index.data.categories.indexOfFirst { it.id == c.categoryId } })
            .take(max)
    }

    /**
     * The day's name: the one you gave it, or an automatic one. Leave and holidays win, then a
     * multi-day plan that covers the day (so a trip names its days), then work day or day off.
     */
    fun dayName(data: AppData, index: CalendarIndex, d: LocalDate): String {
        data.dayNames[d]?.let { if (it.isNotBlank()) return it }
        return autoName(data, index, d)
    }

    fun autoName(data: AppData, index: CalendarIndex, d: LocalDate): String {
        val info = index.day(d)
        return when {
            info.onLeave && info.spans.isEmpty() -> "On leave"
            info.holidays.isNotEmpty() -> info.holidays.first().title
            info.office.isNotEmpty() -> "Office holiday"
            info.spans.isNotEmpty() -> info.spans.first().item.title
            info.onLeave -> "On leave"
            d.dayOfWeek.value in data.settings.workDays -> "Work day"
            else -> "Day off"
        }
    }

    /** Names people often give their days, offered as one-tap choices. */
    val suggestedNames = listOf("Work day", "Home day", "Office day", "Travel day", "Day off", "Rest day", "Deep work", "Family day")

    /**
     * Unfinished one-off tasks whose day has passed, oldest first: tasks on the calendar and dated
     * list tasks. Repeating tasks are not carried (the next one is coming anyway).
     */
    fun carriedOver(data: AppData, today: LocalDate): List<Carried> {
        val oldest = today.minusDays(CARRY_DAYS)
        val items = data.items.asSequence()
            .filter { it.type == ItemType.TASK && !it.repeat.isRepeating && !it.done }
            .filter { it.lastDate.isBefore(today) && !it.lastDate.isBefore(oldest) }
            .map { Carried.ItemTask(it) }
        val tasks = data.lists.asSequence().filter { it.showOnCalendar }
            .flatMap { l -> l.tasks.asSequence().filter { t -> !t.done && t.due != null && t.due.isBefore(today) && !t.due.isBefore(oldest) }.map { t -> Carried.ListItem(l, t) } }
        return (items + tasks).sortedWith(compareBy<Carried> { it.from }.thenByDescending { it.priority.ordinal }.thenBy { it.title.lowercase() }).toList()
    }

    /** Moves every carried-over task to [today], keeping times. Multi-day tasks keep their length. */
    fun moveCarriedToToday(data: AppData, today: LocalDate, now: Long): AppData {
        val carried = carriedOver(data, today)
        val itemIds = carried.filterIsInstance<Carried.ItemTask>().map { it.item.id }.toSet()
        val taskKeys = carried.filterIsInstance<Carried.ListItem>().map { it.list.id to it.task.id }.toSet()
        if (itemIds.isEmpty() && taskKeys.isEmpty()) return data
        return data.copy(
            items = data.items.map { it ->
                if (it.id !in itemIds) it else {
                    val shift = Dates.daysBetween(it.date, today)
                    it.copy(date = today, endDate = it.endDate?.plusDays(shift), milestones = it.milestones.map { m -> m.copy(date = m.date.plusDays(shift)) }, updatedAt = now)
                }
            },
            lists = data.lists.map { l ->
                if (taskKeys.none { it.first == l.id }) l
                else l.copy(tasks = l.tasks.map { t -> if ((l.id to t.id) in taskKeys) t.copy(due = today) else t })
            },
        )
    }

    /** Sets or clears (blank) the name of a day. */
    fun withDayName(data: AppData, d: LocalDate, name: String?): AppData {
        val clean = name?.trim()?.take(40).orEmpty()
        return data.copy(dayNames = if (clean.isEmpty()) data.dayNames - d else data.dayNames + (d to clean))
    }

    /** What's coming after [after]: one entry per day that has something, for [days] days. */
    fun comingUp(index: CalendarIndex, after: LocalDate, days: Int = 7): List<UpcomingDay> {
        val out = ArrayList<UpcomingDay>()
        for (i in 1..days) {
            val d = after.plusDays(i.toLong())
            val info = index.day(d)
            val rows = index.agendaRows(d).filter { r ->
                when (r) {
                    // Skip the middle of a multi-day plan unless it has a dot that day; skip leave (it's a tint).
                    is AgendaRow.Entry -> !index.isLeave(r.occ) && (!r.isMiddleOfSpan || r.milestonesToday != null) &&
                        !(r.occ.item.type == ItemType.TASK && r.occ.item.isDoneOn(d))
                    is AgendaRow.Task -> !r.due.task.done
                }
            }
            val marks = info.holidays.map { it.title } + info.office.map { "Office: " + it.title } + info.goals.map { "Goal: " + it.title }
            if (rows.isNotEmpty() || marks.isNotEmpty() || info.onLeave) out += UpcomingDay(d, rows, marks, info.onLeave)
        }
        return out
    }

    /** Orders a day's rows for the Today schedule: timed first by time, then untimed by priority. */
    fun scheduleOrder(rows: List<AgendaRow>): List<AgendaRow> = rows.sortedWith(
        compareBy<AgendaRow>({ it.sortTime() == null }, { it.sortTime() ?: LocalTime.MIN }, { -priorityOf(it).ordinal }),
    )

    fun priorityOf(r: AgendaRow): Priority = when (r) {
        is AgendaRow.Entry -> r.occ.item.priority
        is AgendaRow.Task -> r.due.task.priority
    }
}

data class UpcomingDay(val date: LocalDate, val rows: List<AgendaRow>, val marks: List<String>, val onLeave: Boolean)
