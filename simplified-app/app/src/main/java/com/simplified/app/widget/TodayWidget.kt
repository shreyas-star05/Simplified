package com.simplified.app.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.simplified.app.MainActivity
import com.simplified.app.R
import com.simplified.app.SimplifiedApp
import com.simplified.core.AppData
import com.simplified.core.CalendarIndex
import com.simplified.core.Dates
import com.simplified.core.DayTask
import com.simplified.core.Priority
import com.simplified.core.ThemeMode
import com.simplified.core.Today
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The Today widget on the home screen, in speech bubbles: a violet card with how many tasks are
 * left ("3 to go"), then each open task as a bubble, high priority ones first and lit in peach. A
 * ring on each bubble ticks the task without opening the app (the bubble leaves); tapping anywhere
 * else opens Simplified on Today. With nothing left, one calm bubble says so. With titles switched
 * off (for privacy: the app lock can't cover the home screen) the bubbles show only times.
 */
object TodayWidget {
    const val ACTION_TOGGLE = "com.simplified.app.widget.TOGGLE"
    const val ACTION_MIDNIGHT = "com.simplified.app.widget.MIDNIGHT"

    /** Two widths times eight heights (Android takes 16 layouts at most); the launcher shows the biggest that fits. */
    private val widths = listOf(180f, 250f)
    private val heights = listOf(110f, 160f, 200f, 240f, 280f, 340f, 420f, 520f)

    fun ids(ctx: Context): IntArray =
        AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, TodayWidgetProvider::class.java))

    /** Redraws every Today widget. Cheap when there are none. */
    fun refreshAll(ctx: Context) {
        val ids = runCatching { ids(ctx) }.getOrNull() ?: return
        if (ids.isEmpty()) return
        val app = ctx.applicationContext as SimplifiedApp
        app.store.loadBlocking()
        val views = build(ctx, app.store.data.value, LocalDate.now())
        val mgr = AppWidgetManager.getInstance(ctx)
        ids.forEach { id -> runCatching { mgr.updateAppWidget(id, views) }.onFailure { Log.e("Simplified", "widget update failed", it) } }
    }

    fun build(ctx: Context, data: AppData, today: LocalDate): RemoteViews =
        RemoteViews(widths.flatMap { w -> heights.map { h -> SizeF(w, h) } }.associateWith { buildFor(ctx, data, today, it.width, it.height) })

    // ---------------------------------------------------------------- colours

    /** A colour by day and by night. */
    private class Tone(day: Long, night: Long) {
        val day = day.toInt()
        val night = night.toInt()
    }

    // Vivid violet ground (deep indigo at night), darker violet bubbles, peach for what's urgent.
    private val GROUND = Tone(0xFF5B3FE0, 0xFF281C72)
    private val INK = Tone(0xFFFFFFFF, 0xFFFFFFFF)
    private val SOFT = Tone(0xFFE3DDFF, 0xFFCFC8F2)
    private val BOX = Tone(0xFF4329BD, 0xFF3B2D9C)
    private val ACCENT = Tone(0xFFFFD2B5, 0xFFFFC8A6)
    private val ON_ACCENT = Tone(0xFF24165E, 0xFF24165E)

    /** Sets colours for light and dark, following the app's own Light / Dark / System choice. */
    private class Paint(val rv: RemoteViews, val mode: ThemeMode) {
        fun set(id: Int, method: String, t: Tone) = when (mode) {
            ThemeMode.SYSTEM -> rv.setColorInt(id, method, t.day, t.night)
            ThemeMode.LIGHT -> rv.setColorInt(id, method, t.day, t.day)
            ThemeMode.DARK, ThemeMode.BLACK -> rv.setColorInt(id, method, t.night, t.night)
        }

        fun text(id: Int, t: Tone) = set(id, "setTextColor", t)
        fun tint(id: Int, t: Tone) = set(id, "setColorFilter", t)
    }

    // ---------------------------------------------------------------- sizes

    private enum class Mode { SMALL, TALL, FLAT, WIDE, LARGE }

    private fun modeFor(w: Float, h: Float): Mode = when {
        w >= 250f && h < 160f -> Mode.FLAT
        w >= 250f && h < 280f -> Mode.WIDE
        w >= 250f -> Mode.LARGE
        h < 280f -> Mode.SMALL
        else -> Mode.TALL
    }

    /** dp and text measures. A line of text is 1.17 times its size (no font padding). */
    private class Geo(ctx: Context) {
        val density = ctx.resources.displayMetrics.density
        val fs = ctx.resources.configuration.fontScale.coerceIn(0.85f, 2f)
        fun px(dp: Float): Int = (dp * density).roundToInt()
        fun lead(sp: Float): Float = sp * 1.17f * fs
        fun wide(text: String, sp: Float, em: Float = 0.58f): Float = text.length * sp * fs * em
        fun fits(text: String, sp: Float, w: Float, em: Float = 0.58f): Boolean = wide(text, sp, em) <= w

        /** Lines that [text] wraps to in [w] (a little wide per letter, so it never guesses too few). */
        fun linesOf(text: String, sp: Float, w: Float, em: Float = 0.6f): Int {
            val u = sp * fs * em
            var k = 1
            var c = 0f
            for (word in text.split(' ')) {
                val ww = word.length * u
                if (c > 0f && c + u + ww > w) { k++; c = 0f }
                c += (if (c > 0f) u else 0f) + ww
                while (c > w) { k++; c -= w }
            }
            return k
        }

        /** A one-line bubble ("+N more"), padded 8 (6 when dense); at least 40 high. */
        fun lineH(dense: Boolean): Float = max(40f, 2 * (if (dense) 6f else 8f) + lead(if (dense) 13f else 15f))

        /** A small widget's bubble: one line, at least 32 high. */
        val smallH: Float get() = max(32f, 12f + lead(15f))
    }

    /** How many bubbles of [h] (plus [gap] under each) fit whole in [room]. */
    private fun fitCount(room: Float, h: Float, gap: Float): Int = max(0, floor((room + gap) / (h + gap)).toInt())

    /**
     * How a full bubble lays out at [bubbleW] wide: the title's lines (2 where the bubble is narrow),
     * whether "Urgent" sits on its own line (where it would leave the title under 90 dp beside it),
     * and its height.
     */
    private class Shape(val z: Float, val pad: Float, val titleLines: Int, val ownTag: Boolean, val sub: Boolean, val ring: Boolean, val h: Float)

    private fun shape(g: Geo, data: AppData, task: DayTask, bubbleW: Float, dense: Boolean, titles: Boolean): Shape {
        val z = if (dense) 13f else 15f
        val pad = if (dense) 6f else 8f
        val ring = titles
        val textW = bubbleW - 12f - if (ring) 4f + 38f else 12f
        val hot = task.priority == Priority.HIGH
        val tagW = 8f + g.wide("Urgent", z, 0.62f)
        val ownTag = hot && textW - tagW < 90f
        val title = if (titles) task.title else timeOnly(data, task)
        val cap = if (!dense && textW < 160f) 2 else 1
        val lines = min(cap, g.linesOf(title, z, if (hot && !ownTag) textW - tagW else textW))
        val sub = titles && subLine(data, task).isNotEmpty()
        val h = max(40f, 2 * pad + lines * g.lead(z) + (if (ownTag) 4f + g.lead(z) else 0f) + (if (sub) 4f + g.lead(z) else 0f))
        return Shape(z, pad, lines, ownTag, sub, ring, h)
    }

    /**
     * Adds full bubbles while they fit whole in [room], keeping room for a "+N more" bubble when
     * some are left out.
     */
    private fun fullRows(rv: RemoteViews, g: Geo, open: List<DayTask>, room: Float, dense: Boolean, heightOf: (DayTask) -> Float, make: (DayTask?, Int) -> RemoteViews) {
        rv.removeAllViews(R.id.w_rows)
        val gap = 8f
        val moreH = g.lineH(dense)
        val shown = ArrayList<DayTask>()
        var used = 0f
        for ((i, t) in open.withIndex()) {
            val th = heightOf(t)
            val left = open.size - i - 1
            if (used + th + (if (left > 0) gap + moreH else 0f) > room) break
            shown += t
            used += th + gap
        }
        if (shown.isEmpty() && open.isNotEmpty() && heightOf(open[0]) <= room) {
            shown += open[0]
            used += heightOf(open[0]) + gap
        }
        shown.forEach { rv.addView(R.id.w_rows, make(it, 0)) }
        val more = open.size - shown.size
        if (more > 0 && used + moreH <= room) rv.addView(R.id.w_rows, make(null, more))
    }

    // ---------------------------------------------------------------- the widget

    /** The widget for one size (dp). */
    fun buildFor(ctx: Context, data: AppData, today: LocalDate, widthDp: Float, heightDp: Float): RemoteViews {
        val s = data.settings
        val g = Geo(ctx)
        val mode = modeFor(widthDp, heightDp)
        val side = mode == Mode.WIDE || mode == Mode.FLAT
        val rv = RemoteViews(ctx.packageName, if (side) R.layout.widget_today_side else R.layout.widget_today)
        val c = Paint(rv, s.theme)
        val w = widthDp
        val h = heightDp
        val e = if (h < 130f) 16f else 20f
        val dp = TypedValue.COMPLEX_UNIT_DIP

        val index = CalendarIndex(data, today, today)
        val open = Today.widgetTasks(index, today)
        val total = Today.progress(index, today).total
        val n = open.size
        val urgent = open.count { it.priority == Priority.HIGH }
        val titles = s.widgetTitles

        c.tint(R.id.w_bg, GROUND)
        rv.setOnClickPendingIntent(R.id.w_content, openPending(ctx, today))
        listOf(R.id.w_label, R.id.w_noun).forEach { c.text(it, SOFT) }
        listOf(R.id.w_title, R.id.w_hero).forEach { c.text(it, INK) }
        c.text(R.id.w_hot, ACCENT)
        c.tint(R.id.w_icon, SOFT)

        // What the count says: what's left ("3 to go"), or that there was nothing to do.
        val heroLine = if (n == 0 && total == 0) "No tasks" else "$n to go"
        val heroSay = when {
            n == 0 && total == 0 -> "No tasks today"
            else -> "$n ${if (n == 1) "task" else "tasks"} to go" + if (urgent > 0) ", $urgent urgent" else ""
        }
        val hotLine = "$urgent urgent"
        val longLabel = "Today · " + Dates.shortDay(today)

        // The calm bubble when no task is left: peach with a tick once everything is done.
        val allDone = n == 0 && total > 0
        val calmTitle = if (allDone) "All done" else "Nothing to tick"
        val calmNote = if (allDone) "$total ${if (total == 1) "task" else "tasks"} ticked today" else Today.dayName(data, index, today)
        fun calm(regionW: Float, regionH: Float) {
            rv.setViewVisibility(R.id.w_rows, View.GONE)
            val fill = if (allDone) ACCENT else BOX
            val ink = if (allDone) ON_ACCENT else INK
            val icon = if (allDone) R.drawable.widget_ic_check else R.drawable.widget_ic_today
            if (regionH >= 160f && regionW >= 120f) {
                rv.setViewVisibility(R.id.w_calm, View.VISIBLE)
                c.tint(R.id.w_calm_bg, fill)
                rv.setImageViewResource(R.id.w_calm_icon, icon)
                c.tint(R.id.w_calm_icon, ink)
                rv.setTextViewText(R.id.w_calm_title, calmTitle)
                rv.setTextViewText(R.id.w_calm_note, calmNote)
                c.text(R.id.w_calm_title, ink)
                c.text(R.id.w_calm_note, ink)
            } else if (regionH >= 44f) {
                rv.setViewVisibility(R.id.w_calm_row, View.VISIBLE)
                c.tint(R.id.w_calmr_bg, fill)
                rv.setImageViewResource(R.id.w_calmr_icon, icon)
                c.tint(R.id.w_calmr_icon, ink)
                rv.setTextViewText(R.id.w_calmr_title, calmTitle)
                c.text(R.id.w_calmr_title, INK)
                if (regionH >= 2 * g.lead(15f) + 6f && calmNote.isNotBlank()) {
                    rv.setTextViewText(R.id.w_calmr_note, calmNote)
                    rv.setInt(R.id.w_calmr_note, "setMaxLines", if (regionH >= 3 * g.lead(15f) + 6f) 2 else 1)
                    c.text(R.id.w_calmr_note, SOFT)
                } else {
                    rv.setViewVisibility(R.id.w_calmr_note, View.GONE)
                }
            }
        }

        val headH = max(20f, g.lead(15f))
        when (mode) {
            // Small: the label, the count under it, then a hugging bubble for each task that fits.
            Mode.SMALL -> {
                rv.setViewPadding(R.id.w_content, g.px(16f), g.px(e), g.px(16f), g.px(e - 8f))
                rv.setViewPadding(R.id.w_head, g.px(e - 16f), 0, g.px(e - 16f), 0)
                rv.setViewPadding(R.id.w_left, g.px(e - 16f), 0, 0, 0)
                rv.setTextViewText(R.id.w_label, "Today")
                hero(rv, heroLine, heroSay, 28f)
                val room = h - e - headH - 6f - g.lead(28f) - 6f - (e - 8f)
                rv.setViewPadding(R.id.w_right, 0, g.px(6f), 0, 0)
                if (n == 0) calm(w - 32f, room)
                else rows(rv, open, fitCount(room, g.smallH, 4f)) { task, more ->
                    small(ctx, g, data, today, task, more, w - 32f, titles, s.theme)
                }
            }

            // Tall and large: a title row with the count, then the bubbles; with none left, the
            // label over the count and one calm bubble.
            Mode.TALL, Mode.LARGE -> {
                rv.setViewPadding(R.id.w_content, g.px(16f), g.px(e), g.px(16f), g.px(16f))
                rv.setViewPadding(R.id.w_head, g.px(e - 16f), 0, g.px(e - 16f), 0)
                rv.setViewPadding(R.id.w_left, g.px(e - 16f), 0, 0, 0)
                if (n > 0) {
                    val room = w - 2 * e
                    val options = listOf("$n to go today", "$n to go")
                    val head = options.firstOrNull { g.fits(it, 17f, room - 26f, 0.6f) } ?: options.firstOrNull { g.fits(it, 17f, room, 0.6f) } ?: options.last()
                    if (!g.fits(head, 17f, room - 26f, 0.6f)) rv.setViewVisibility(R.id.w_icon, View.GONE)
                    rv.setViewVisibility(R.id.w_label, View.GONE)
                    rv.setViewVisibility(R.id.w_title, View.VISIBLE)
                    rv.setTextViewText(R.id.w_title, head)
                    rv.setContentDescription(R.id.w_title, heroSay)
                    rv.setViewVisibility(R.id.w_left, View.GONE)
                    rv.setViewPadding(R.id.w_right, 0, g.px(12f), 0, 0)
                    val listH = h - e - max(20f, g.lead(17f)) - 12f - 16f
                    val bw = w - 32f
                    fullRows(rv, g, open, listH, false, { shape(g, data, it, bw, false, titles).h }) { task, more ->
                        full(ctx, g, data, today, task, more, bw, false, titles, s.theme)
                    }
                } else {
                    val z = if (mode == Mode.LARGE) 34f else 28f
                    rv.setTextViewText(R.id.w_label, if (mode == Mode.LARGE && g.fits(longLabel, 15f, w - 2 * e - 26f)) longLabel else "Today")
                    hero(rv, heroLine, heroSay, z)
                    rv.setViewPadding(R.id.w_right, 0, g.px(16f), 0, 0)
                    calm(w - 32f, h - e - headH - 6f - g.lead(z) - 16f - 16f)
                }
            }

            // Wide: the label along the top; under it the count over "to go" (and the urgent ones),
            // and beside it the bubbles, at 13 where three fit with air or two don't fit at 15.
            Mode.WIDE -> {
                rv.setViewPadding(R.id.w_content, g.px(e), g.px(e), g.px(16f), g.px(16f))
                rv.setTextViewText(R.id.w_label, if (g.fits(longLabel, 15f, w - e - 16f - 26f)) longLabel else "Today")
                val number = if (n == 0 && total == 0) "0" else "$n"
                val noun = if (n == 0 && total == 0) "tasks" else "to go"
                hero(rv, number, heroSay, 34f)
                rv.setViewVisibility(R.id.w_noun, View.VISIBLE)
                rv.setTextViewText(R.id.w_noun, noun)
                if (urgent > 0) {
                    rv.setViewVisibility(R.id.w_hot, View.VISIBLE)
                    rv.setTextViewText(R.id.w_hot, hotLine)
                }
                val heroW = min(120f, max(48f, maxOf(34f * 0.64f * g.fs * number.length, g.wide(noun, 15f), if (urgent > 0) g.wide(hotLine, 15f) else 0f)))
                rv.setViewLayoutWidth(R.id.w_left, heroW, dp)
                rv.setViewPadding(R.id.w_right, 0, g.px(16f), 0, 0)
                val lw = w - e - heroW - 12f - 16f
                val lh = h - e - headH - 16f - 16f
                if (n == 0) calm(lw, lh)
                else {
                    // 13 where three fit with air, or where two don't fit at 15.
                    fun tallest(d: Boolean) = open.take(3).maxOf { shape(g, data, it, lw, d, titles).h }
                    val dense = (n >= 3 && lh >= 3 * tallest(true) + 16f) || lh < 2 * tallest(false) + 8f
                    fullRows(rv, g, open, lh, dense, { shape(g, data, it, lw, dense, titles).h }) { task, more ->
                        full(ctx, g, data, today, task, more, lw, dense, titles, s.theme)
                    }
                }
            }

            // Flat (a short wide widget): the label over the count on the left, dense bubbles beside.
            Mode.FLAT -> {
                rv.setViewPadding(R.id.w_content, g.px(e), g.px(e), g.px(16f), g.px(e - 8f))
                rv.setViewVisibility(R.id.w_head, View.GONE)
                rv.setViewVisibility(R.id.w_head2, View.VISIBLE)
                rv.setTextViewText(R.id.w_label2, "Today")
                c.text(R.id.w_label2, SOFT)
                c.tint(R.id.w_icon2, SOFT)
                // The left column is as wide as the count needs (at most 45 % of the widget), the
                // rest goes to the bubbles.
                val need = maxOf(g.wide(heroLine, 28f, 0.56f), 26f + g.wide("Today", 15f), if (urgent > 0) g.wide(hotLine, 15f) else 0f) + 4f
                val sideW = need.coerceIn(80f, min(w * 0.45f, 180f) - e)
                rv.setViewLayoutWidth(R.id.w_left, sideW, dp)
                // The count and "to go" on one line: smaller where the column is narrow.
                val z = listOf(28f, 24f, 20f).firstOrNull { g.fits(heroLine, it, sideW, 0.56f) } ?: 17f
                hero(rv, heroLine, heroSay, z)
                val free = h - e - (e - 8f) - headH - 6f - g.lead(z)
                if (urgent > 0 && free >= 6f + g.lead(15f)) {
                    rv.setViewVisibility(R.id.w_hot, View.VISIBLE)
                    rv.setTextViewText(R.id.w_hot, hotLine)
                }
                val lw = w - e - sideW - 12f - 16f
                val lh = h - e - (e - 8f)
                if (n == 0) calm(lw, lh)
                else fullRows(rv, g, open, lh, true, { shape(g, data, it, lw, true, titles).h }) { task, more ->
                    full(ctx, g, data, today, task, more, lw, true, titles, s.theme)
                }
            }
        }
        return rv
    }

    private fun hero(rv: RemoteViews, text: String, say: String, size: Float) {
        rv.setTextViewText(R.id.w_hero, text)
        rv.setTextViewTextSize(R.id.w_hero, TypedValue.COMPLEX_UNIT_SP, size)
        rv.setContentDescription(R.id.w_hero, say)
    }

    /**
     * Adds the bubbles that fit: all of them, or all but one and then "+N more". [make] draws a task
     * (more = 0) or the "+N more" bubble (task = null).
     */
    private fun rows(rv: RemoteViews, open: List<DayTask>, fit: Int, make: (DayTask?, Int) -> RemoteViews) {
        rv.removeAllViews(R.id.w_rows)
        if (fit <= 0) return
        val shown = if (open.size > fit && fit >= 2) open.take(fit - 1) else open.take(fit)
        shown.forEach { rv.addView(R.id.w_rows, make(it, 0)) }
        val more = open.size - shown.size
        if (more > 0 && shown.size < fit) rv.addView(R.id.w_rows, make(null, more))
    }

    /** The line under a task's title: its time and its list (or category). */
    private fun subLine(data: AppData, task: DayTask): String {
        val time = task.time?.let { Dates.time(it, data.settings.use24h) }
        val place = task.listTitle ?: data.category(task.categoryId).name
        return listOfNotNull(time, place.takeIf { it.isNotBlank() }).joinToString(" · ")
    }

    /** With titles hidden, a bubble shows only when the task is. */
    private fun timeOnly(data: AppData, task: DayTask): String = task.time?.let { Dates.time(it, data.settings.use24h) } ?: "Any time"

    /**
     * A full bubble [bubbleW] wide: the title and "Urgent" (beside it, or under it where both don't
     * fit) over the time and list, and the tick ring at the end.
     */
    private fun full(ctx: Context, g: Geo, data: AppData, today: LocalDate, task: DayTask?, more: Int, bubbleW: Float, dense: Boolean, titles: Boolean, theme: ThemeMode): RemoteViews {
        val r = RemoteViews(ctx.packageName, R.layout.widget_bubble)
        val c = Paint(r, theme)
        val z = if (dense) 13f else 15f
        val pad = if (dense) 6f else 8f
        listOf(R.id.b_title, R.id.b_tag, R.id.b_tag2, R.id.b_sub).forEach { r.setTextViewTextSize(it, TypedValue.COMPLEX_UNIT_SP, z) }
        r.setOnClickPendingIntent(R.id.b_body, openPending(ctx, today))
        if (task == null) {
            r.setViewPadding(R.id.b_body, g.px(12f), g.px(pad), g.px(12f), g.px(pad))
            c.tint(R.id.b_bg, BOX)
            r.setTextViewText(R.id.b_title, "+$more more")
            c.text(R.id.b_title, SOFT)
            r.setContentDescription(R.id.b_body, "$more more, open Today")
            return r
        }
        val sh = shape(g, data, task, bubbleW, dense, titles)
        // Without the ring the words keep 12 from the bubble's end.
        r.setViewPadding(R.id.b_body, g.px(12f), g.px(pad), g.px(if (sh.ring) 4f else 12f), g.px(pad))
        val hot = task.priority == Priority.HIGH
        val ink = if (hot) ON_ACCENT else INK
        val soft = if (hot) ON_ACCENT else SOFT
        c.tint(R.id.b_bg, if (hot) ACCENT else BOX)
        val title = if (titles) task.title else timeOnly(data, task)
        r.setTextViewText(R.id.b_title, title)
        r.setInt(R.id.b_title, "setMaxLines", sh.titleLines)
        c.text(R.id.b_title, ink)
        if (hot) {
            val tag = if (sh.ownTag) R.id.b_tag2 else R.id.b_tag
            r.setViewVisibility(tag, View.VISIBLE)
            c.text(tag, ink)
        }
        val sub = if (titles) subLine(data, task) else ""
        if (sub.isNotEmpty()) {
            r.setViewVisibility(R.id.b_sub, View.VISIBLE)
            r.setTextViewText(R.id.b_sub, sub)
            c.text(R.id.b_sub, soft)
        }
        r.setContentDescription(R.id.b_body, listOf(title, sub, if (hot) "urgent" else "").filter { it.isNotEmpty() }.joinToString(", "))
        if (titles) {
            r.setViewVisibility(R.id.b_tick, View.VISIBLE)
            c.tint(R.id.b_tick, soft)
            r.setContentDescription(R.id.b_tick, "Tick " + task.title)
            r.setOnClickPendingIntent(R.id.b_tick, togglePending(ctx, task, today))
        }
        return r
    }

    /** A small widget's bubble: it hugs the title (and "Urgent" where it fits), the tick ring inside its end. */
    private fun small(ctx: Context, g: Geo, data: AppData, today: LocalDate, task: DayTask?, more: Int, rowW: Float, titles: Boolean, theme: ThemeMode): RemoteViews {
        val r = RemoteViews(ctx.packageName, R.layout.widget_bubble_small)
        val c = Paint(r, theme)
        r.setOnClickPendingIntent(R.id.b_body, openPending(ctx, today))
        if (task == null) {
            c.tint(R.id.b_bg, BOX)
            r.setTextViewText(R.id.b_title, "+$more more")
            c.text(R.id.b_title, SOFT)
            r.setContentDescription(R.id.b_body, "$more more, open Today")
            return r
        }
        val hot = task.priority == Priority.HIGH
        val ink = if (hot) ON_ACCENT else INK
        c.tint(R.id.b_bg, if (hot) ACCENT else BOX)
        val title = if (titles) task.title else timeOnly(data, task)
        r.setTextViewText(R.id.b_title, title)
        c.text(R.id.b_title, ink)
        // The body pads 12 each side; the ring takes 26 (28, pulled 6 in, 4 from the end).
        val ring = if (titles) 26f else 0f
        val tagW = 8f + g.wide("Urgent", 15f, 0.62f)
        val free = rowW - 24f - ring
        val tag = hot && free - tagW >= 48f
        if (tag) {
            r.setViewVisibility(R.id.b_tag, View.VISIBLE)
            c.text(R.id.b_tag, ink)
        }
        r.setInt(R.id.b_title, "setMaxWidth", g.px(max(24f, free - if (tag) tagW else 0f)))
        r.setContentDescription(R.id.b_body, title + if (hot) ", urgent" else "")
        if (titles) {
            r.setViewVisibility(R.id.b_tick, View.VISIBLE)
            c.tint(R.id.b_tick, if (hot) ON_ACCENT else SOFT)
            r.setContentDescription(R.id.b_tick, "Tick " + task.title)
            r.setOnClickPendingIntent(R.id.b_tick, togglePending(ctx, task, today))
        }
        return r
    }

    // ---------------------------------------------------------------- taps

    private fun openPending(ctx: Context, day: LocalDate): PendingIntent = PendingIntent.getActivity(
        ctx, 9001,
        Intent(ctx, MainActivity::class.java).putExtra("openToday", day.toString())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Each bubble gets its own intent (the data URI makes it unique) saying what the tick should become. */
    private fun togglePending(ctx: Context, task: DayTask, day: LocalDate): PendingIntent {
        val done = !task.done
        val intent = Intent(ctx, WidgetActionReceiver::class.java).setAction(ACTION_TOGGLE)
            .setData(Uri.parse("simplified-widget://tick/${Uri.encode(task.key)}/$day/${if (done) 1 else 0}"))
            .putExtra("key", task.key).putExtra("date", day.toString()).putExtra("done", done)
        return PendingIntent.getBroadcast(ctx, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    // ---------------------------------------------------------------- the new day

    /** Asks for a redraw just after midnight so the widget moves on to the new day. */
    fun scheduleMidnight(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val zone = ZoneId.systemDefault()
        val at = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() + 5_000
        val pi = PendingIntent.getBroadcast(ctx, 9002, Intent(ctx, WidgetActionReceiver::class.java).setAction(ACTION_MIDNIGHT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        try {
            if (am.canScheduleExactAlarms()) am.setExact(AlarmManager.RTC, at, pi) else am.set(AlarmManager.RTC, at, pi)
        } catch (e: SecurityException) {
            am.set(AlarmManager.RTC, at, pi)
        }
    }

    fun cancelMidnight(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(ctx, 9002, Intent(ctx, WidgetActionReceiver::class.java).setAction(ACTION_MIDNIGHT),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE) ?: return
        am.cancel(pi)
        pi.cancel()
    }

    /** Opens the launcher's "add widget" prompt. False when the launcher can't, so the app explains the long-press way. */
    fun requestPin(ctx: Context): Boolean {
        val mgr = AppWidgetManager.getInstance(ctx)
        if (!mgr.isRequestPinAppWidgetSupported) return false
        return runCatching { mgr.requestPinAppWidget(ComponentName(ctx, TodayWidgetProvider::class.java), null, null) }.getOrDefault(false)
    }
}

/** The widget itself, as the launcher sees it. */
class TodayWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        TodayWidget.refreshAll(context)
        TodayWidget.scheduleMidnight(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        TodayWidget.refreshAll(context)
    }

    override fun onEnabled(context: Context) = TodayWidget.scheduleMidnight(context)

    override fun onDisabled(context: Context) = TodayWidget.cancelMidnight(context)

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        // The clock or time zone changed: "today" may be a different day now.
        if (intent.action == Intent.ACTION_TIME_CHANGED || intent.action == Intent.ACTION_TIMEZONE_CHANGED) {
            TodayWidget.refreshAll(context)
            TodayWidget.scheduleMidnight(context)
        }
    }
}

/** Ticks from the widget and the midnight redraw. Not exported: only Simplified's own intents reach it. */
class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as SimplifiedApp
        when (intent.action) {
            TodayWidget.ACTION_TOGGLE -> {
                val key = intent.getStringExtra("key") ?: return
                val day = runCatching { LocalDate.parse(intent.getStringExtra("date")) }.getOrNull() ?: return
                val done = intent.getBooleanExtra("done", true)
                val pending = goAsync()
                app.appScope.launch {
                    try {
                        app.store.loadBlocking()
                        app.store.setDone(key, day, done)
                        app.store.saveNow()
                        TodayWidget.refreshAll(app)
                    } finally {
                        pending.finish()
                    }
                }
            }
            TodayWidget.ACTION_MIDNIGHT -> {
                TodayWidget.refreshAll(app)
                TodayWidget.scheduleMidnight(app)
            }
        }
    }
}
