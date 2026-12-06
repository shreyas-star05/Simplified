package com.simplified.core

import java.time.LocalDate
import java.time.LocalTime

// ---------------------------------------------------------------- month

/** A multi-day line inside one week row. x values are in day units from the row's first day (0..7). */
data class Segment(
    val occ: Occ,
    val x0: Float,
    val x1: Float,
    val lane: Int,
    val startsHere: Boolean,
    val endsHere: Boolean,
    val dots: List<Dot>,
)

data class Dot(val x: Float, val milestone: Milestone)

data class WeekRow(val start: LocalDate, val days: List<LocalDate>, val segments: List<Segment>, val lanes: Int)

object MonthLayout {
    fun gridStart(year: Int, month: Int, weekStart: Int): LocalDate = Dates.weekStartOf(LocalDate.of(year, month, 1), weekStart)

    fun weeksIn(year: Int, month: Int, weekStart: Int): Int {
        val first = LocalDate.of(year, month, 1)
        val start = gridStart(year, month, weekStart)
        val days = Dates.daysBetween(start, first) + first.lengthOfMonth()
        return ((days + 6) / 7).toInt()
    }

    fun rows(year: Int, month: Int, index: CalendarIndex): List<WeekRow> {
        val s = index.data.settings
        val start = gridStart(year, month, s.weekStart)
        val n = weeksIn(year, month, s.weekStart)
        return (0 until n).map { w -> row(start.plusDays(7L * w), 7, index) }
    }

    /** Lays out the multi-day lines of [days] days starting at [start]. Used by the month grid and the week view's top strip. */
    fun row(start: LocalDate, days: Int, index: CalendarIndex): WeekRow {
        val s = index.data.settings
        val end = start.plusDays(days - 1L)
        val dayList = (0 until days).map { start.plusDays(it.toLong()) }
        if (!s.multiDayAsLines) return WeekRow(start, dayList, emptyList(), 0)
        val spans = index.occs.filter { it.isSpan && !index.isLeave(it) && !it.end.isBefore(start) && !it.start.isAfter(end) }
            .distinctBy { it.key }
        val cut = s.cutLinesToHour
        val raw = spans.map { o ->
            val a = if (o.start < start) start else o.start
            val b = if (o.end > end) end else o.end
            val ai = Dates.daysBetween(start, a).toFloat()
            val bi = Dates.daysBetween(start, b).toFloat()
            val sf = if (cut && a == o.start) Dates.dayFraction(o.item.time) ?: 0f else 0f
            val ef = if (cut && b == o.end) Dates.dayFraction(o.item.endTime)?.takeIf { it > 0f } ?: 1f else 1f
            var x0 = ai + sf
            var x1 = bi + ef
            if (x1 - x0 < 0.12f) x1 = x0 + 0.12f
            if (x0 < 0f) x0 = 0f
            val dots = o.item.milestones.filter { !it.date.isBefore(a) && !it.date.isAfter(b) }.map { m ->
                val f = if (cut) Dates.dayFraction(m.time) ?: 0.5f else 0.5f
                Dot(Dates.daysBetween(start, m.date) + f, m)
            }
            Triple(o, x0 to x1, Triple(a == o.start, b == o.end, dots))
        }.sortedWith(compareBy({ it.second.first }, { -(it.second.second - it.second.first) }))
        val laneEnds = ArrayList<Float>()
        val segs = raw.map { (o, xs, flags) ->
            var lane = laneEnds.indexOfFirst { it <= xs.first + 0.001f }
            if (lane < 0) { lane = laneEnds.size; laneEnds += xs.second } else laneEnds[lane] = xs.second
            Segment(o, xs.first, xs.second, lane, flags.first, flags.second, flags.third)
        }
        return WeekRow(start, dayList, segs, laneEnds.size)
    }
}

// ---------------------------------------------------------------- week (time grid)

data class Block(val occ: Occ, val dayIndex: Int, val startMin: Int, val endMin: Int, val col: Int, val cols: Int)

object WeekLayout {
    /** Timed, single-day occurrences as blocks with side-by-side columns where they overlap. */
    fun blocks(days: List<LocalDate>, index: CalendarIndex): List<Block> {
        val dur = index.data.settings.defaultDurationMin
        val out = ArrayList<Block>()
        days.forEachIndexed { di, d ->
            val info = index.day(d)
            val timed = info.singles.filter { it.item.time != null && !it.isSpan }.map { o ->
                val st = o.item.time!!.let { it.hour * 60 + it.minute }
                val en = o.item.endTime?.let { it.hour * 60 + it.minute }?.takeIf { it > st } ?: (st + dur).coerceAtMost(24 * 60)
                Triple(o, st, en.coerceAtLeast(st + 15))
            }.sortedWith(compareBy({ it.second }, { -it.third }))
            // Cluster overlapping blocks, then give each a column.
            var cluster = ArrayList<Triple<Occ, Int, Int>>()
            var clusterEnd = -1
            fun flush() {
                if (cluster.isEmpty()) return
                val colEnds = ArrayList<Int>()
                val assigned = cluster.map { t ->
                    var c = colEnds.indexOfFirst { it <= t.second }
                    if (c < 0) { c = colEnds.size; colEnds += t.third } else colEnds[c] = t.third
                    t to c
                }
                assigned.forEach { (t, c) -> out += Block(t.first, di, t.second, t.third, c, colEnds.size) }
                cluster = ArrayList()
            }
            for (t in timed) {
                if (t.second >= clusterEnd) { flush(); clusterEnd = t.third } else clusterEnd = maxOf(clusterEnd, t.third)
                cluster += t
            }
            flush()
        }
        return out
    }

    /** All-day single items for the top strip, per day. */
    fun allDay(days: List<LocalDate>, index: CalendarIndex): List<List<Occ>> =
        days.map { d -> index.day(d).singles.filter { it.item.time == null } }
}

// ---------------------------------------------------------------- timeline (light Gantt)

enum class TBarKind { SPAN, SINGLE, TASK, LIST_SPAN, GOAL, SEASON }

data class TDot(val x: Float, val label: String, val done: Boolean, val taskKey: String? = null)

data class TBar(
    val key: String,
    val label: String,
    val emoji: String,
    val color: Long,
    val x0: Float,
    val x1: Float,
    val lane: Int,
    val kind: TBarKind,
    val tentative: Boolean = false,
    val done: Boolean = false,
    val dots: List<TDot> = emptyList(),
    val itemId: String? = null,
    val listId: String? = null,
    val occStart: LocalDate? = null,
)

data class TGroup(val key: String, val title: String, val color: Long, val emoji: String, val lanes: Int, val bars: List<TBar>, val collapsed: Boolean)

object TimelineLayout {
    private fun x(start: LocalDate, d: LocalDate, t: LocalTime?, cut: Boolean, dflt: Float): Float =
        Dates.daysBetween(start, d) + (if (cut) Dates.dayFraction(t) ?: dflt else dflt)

    private fun pack(bars: List<TBar>, gap: Float = 0.15f): Pair<List<TBar>, Int> {
        val sorted = bars.sortedWith(compareBy({ it.x0 }, { -(it.x1 - it.x0) }))
        val ends = ArrayList<Float>()
        val out = sorted.map { b ->
            var lane = ends.indexOfFirst { it + gap <= b.x0 }
            if (lane < 0) { lane = ends.size; ends += b.x1 } else ends[lane] = b.x1
            b.copy(lane = lane)
        }
        return out to ends.size
    }

    fun groups(data: AppData, start: LocalDate, end: LocalDate, collapsed: Set<String>): List<TGroup> {
        val s = data.settings
        val index = CalendarIndex(data, start, end)
        val cut = s.cutLinesToHour
        fun occBar(o: Occ): TBar {
            val cat = data.category(o.item.category)
            val single = !o.isSpan
            val x0 = if (single) x(start, o.start, o.item.time, cut, 0.5f) else x(start, o.start, o.item.time, cut, 0f)
            val x1 = if (single) x0 else x(start, o.end, o.item.endTime?.takeIf { it > LocalTime.MIDNIGHT }, cut, 1f)
            return TBar(
                key = o.key, label = o.item.title, emoji = o.item.emoji, color = cat.color, x0 = x0, x1 = x1, lane = 0,
                kind = if (single) TBarKind.SINGLE else TBarKind.SPAN, tentative = o.item.tentative,
                done = o.item.type == ItemType.TASK && o.item.isDoneOn(o.start),
                dots = o.item.milestones.filter { !it.date.isBefore(o.start) && !it.date.isAfter(o.end) }
                    .map { m -> TDot(x(start, m.date, m.time, cut, 0.5f), m.label, false) },
                itemId = o.item.id, occStart = o.start,
            )
        }
        val visible = index.occs.distinctBy { it.key }.filter { o -> o.isSpan || (s.timelineSingles && !index.isLeave(o)) }
        val out = ArrayList<TGroup>()

        // Layers on top: seasons as bands, goals as diamonds.
        if (s.timelineLayers) {
            val layerBars = index.layers.filter { it.kind == LayerKind.SEASON || it.kind == LayerKind.GOAL }.map { l ->
                val isGoal = l.kind == LayerKind.GOAL
                TBar(
                    key = "layer:" + l.id, label = l.title, emoji = "", color = if (isGoal) 0xFF7A7A85 else 0xFF9A9AA3,
                    x0 = x(start, l.date, null, false, if (isGoal) 0.5f else 0f),
                    x1 = if (isGoal) x(start, l.date, null, false, 0.5f) else x(start, l.lastDate, null, false, 1f),
                    lane = 0, kind = if (isGoal) TBarKind.GOAL else TBarKind.SEASON,
                )
            }
            if (layerBars.isNotEmpty()) {
                val (packed, lanes) = pack(layerBars)
                out += TGroup("layers", "Seasons & goals", 0xFF8A8A93, "", lanes, packed, "layers" in collapsed)
            }
        }

        fun listGroups(perList: Boolean) {
            if (!s.timelineTasks) return
            val lists = data.lists.filter { it.showOnCalendar && it.category !in s.hiddenCategories }
            val listBars = lists.mapNotNull { l ->
                val dated = l.tasks.filter { it.due != null }.sortedBy { it.due }
                if (dated.isEmpty()) return@mapNotNull null
                val first = dated.first().due!!
                val last = dated.last().due!!
                if (last.isBefore(start) || first.isAfter(end)) return@mapNotNull null
                val cat = data.category(l.category)
                TBar(
                    key = "list:" + l.id, label = l.title, emoji = l.emoji, color = cat.color,
                    x0 = x(start, first, null, false, 0.5f), x1 = x(start, last, null, false, 0.5f), lane = 0, kind = TBarKind.LIST_SPAN,
                    done = dated.all { it.done },
                    dots = dated.map { t -> TDot(x(start, t.due!!, t.dueTime, cut, 0.5f), t.text, t.done, l.id + "/" + t.id) },
                    listId = l.id,
                )
            }
            if (listBars.isEmpty()) return
            if (perList) {
                listBars.forEach { b ->
                    out += TGroup("list:" + b.listId, b.label, b.color, b.emoji, 1, listOf(b.copy(lane = 0)), ("list:" + b.listId) in collapsed)
                }
            } else {
                // One lane per list keeps each list readable.
                val laned = listBars.mapIndexed { i, b -> b.copy(lane = i) }
                out += TGroup("lists", "Lists", 0xFF8A8A93, "", laned.size, laned, "lists" in collapsed)
            }
        }

        when (s.timelineGroup) {
            TimelineGroup.CATEGORY -> {
                data.categories.forEach { cat ->
                    val bars = visible.filter { it.item.category == cat.id }.map { occBar(it) }
                    if (bars.isNotEmpty()) {
                        val (packed, lanes) = pack(bars)
                        out += TGroup("cat:" + cat.id, cat.name, cat.color, cat.emoji, lanes, packed, ("cat:" + cat.id) in collapsed)
                    }
                }
                listGroups(perList = false)
            }
            TimelineGroup.LIST -> {
                val bars = visible.map { occBar(it) }
                if (bars.isNotEmpty()) {
                    val (packed, lanes) = pack(bars)
                    out += TGroup("plans", "Plans", 0xFF8A8A93, "", lanes, packed, "plans" in collapsed)
                }
                listGroups(perList = true)
            }
            TimelineGroup.NONE -> {
                val bars = visible.map { occBar(it) }
                if (bars.isNotEmpty()) {
                    val (packed, lanes) = pack(bars)
                    out += TGroup("all", "Everything", 0xFF8A8A93, "", lanes, packed, "all" in collapsed)
                }
                listGroups(perList = false)
            }
        }
        return out
    }
}
