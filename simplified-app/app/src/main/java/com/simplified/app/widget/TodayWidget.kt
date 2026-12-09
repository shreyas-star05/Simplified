package com.simplified.app.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StrikethroughSpan
import android.util.Log
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.simplified.app.MainActivity
import com.simplified.app.R
import com.simplified.app.SimplifiedApp
import com.simplified.app.ui.theme.Tones
import com.simplified.app.ui.theme.accentFor
import com.simplified.app.ui.theme.dynamicScheme
import com.simplified.app.ui.theme.tonesFor
import com.simplified.core.AppData
import com.simplified.core.CalendarIndex
import com.simplified.core.Dates
import com.simplified.core.DayTask
import com.simplified.core.Look
import com.simplified.core.Priority
import com.simplified.core.Settings
import com.simplified.core.ThemeMode
import com.simplified.core.Today
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/**
 * The Today widget on the home screen: the day, "2/4" done with a thin bar that turns green when
 * everything's done, and the day's tasks with tick boxes. Ticking a box ticks the task without
 * opening the app; tapping anywhere else opens Simplified on Today. With titles switched off (for
 * privacy: the app lock can't cover the home screen) it shows only the count.
 */
object TodayWidget {
    const val ACTION_TOGGLE = "com.simplified.app.widget.TOGGLE"
    const val ACTION_MIDNIGHT = "com.simplified.app.widget.MIDNIGHT"

    /** One layout per height (dp); the launcher picks the biggest that fits the widget. */
    private val heights = listOf(110f, 150f, 190f, 230f, 280f, 340f, 420f, 520f)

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
        RemoteViews(heights.associate { h -> SizeF(180f, h) to buildFor(ctx, data, today, h) })

    /** Task rows that fit a widget this tall. The smallest size drops the bar and the "more" line. */
    fun rowsFor(heightDp: Float): Int = if (heightDp < 140f) 1 else ((heightDp - 95f) / 34f).toInt().coerceIn(1, 12)

    /** Day and night colours from Simplified's own look, so the widget matches the app. */
    fun palette(ctx: Context, s: Settings): Pair<Tones, Tones> {
        val acc = accentFor(s.accent)
        val soft = s.look == Look.SOFT
        fun tones(dark: Boolean): Tones {
            val dyn = if (s.accent == "wallpaper") runCatching { dynamicScheme(ctx, dark) }.getOrNull() else null
            return tonesFor(dark, dark && s.theme == ThemeMode.BLACK, if (dark) acc.dark else acc.light, dyn, soft)
        }
        return when (s.theme) {
            ThemeMode.SYSTEM -> tones(false) to tones(true)
            ThemeMode.LIGHT -> tones(false).let { it to it }
            ThemeMode.DARK, ThemeMode.BLACK -> tones(true).let { it to it }
        }
    }

    private fun RemoteViews.color(id: Int, method: String, day: Color, night: Color) = setColorInt(id, method, day.toArgb(), night.toArgb())

    private fun priorityColor(p: Priority, t: Tones): Color? = when (p) {
        Priority.HIGH -> t.danger
        Priority.MEDIUM -> if (t.dark) Color(0xFFF2BB4F) else Color(0xFFC98A12)
        Priority.LOW -> if (t.dark) Color(0xFF72B7FF) else Color(0xFF0B63B5)
        Priority.NONE -> null
    }

    fun buildFor(ctx: Context, data: AppData, today: LocalDate, heightDp: Float): RemoteViews {
        val s = data.settings
        val (day, night) = palette(ctx, s)
        val index = CalendarIndex(data, today, today)
        val tasks = Today.dayTasks(index, today)
        val p = Today.progress(index, today)
        val small = heightDp < 140f
        val rv = RemoteViews(ctx.packageName, R.layout.widget_today)
        rv.color(R.id.w_bg, "setColorFilter", day.surface, night.surface)
        rv.setOnClickPendingIntent(R.id.w_content, openPending(ctx, today))

        // ---------- head: the day, how it stands, and the count
        rv.setTextViewText(R.id.w_day, today.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH))
        rv.color(R.id.w_day, "setTextColor", day.ink, night.ink)
        val date = "${today.dayOfMonth} ${Dates.monthShort(today.monthValue)}"
        val sub = when {
            p.complete -> "$date · All done"
            p.total == 0 -> "$date · ${Today.dayName(data, index, today)}"
            else -> "$date · ${p.left} to go"
        }
        rv.setTextViewText(R.id.w_sub, sub)
        if (p.complete) rv.color(R.id.w_sub, "setTextColor", day.success, night.success) else rv.color(R.id.w_sub, "setTextColor", day.ink2, night.ink2)
        if (p.total > 0) {
            rv.setViewVisibility(R.id.w_count, View.VISIBLE)
            rv.setTextViewText(R.id.w_count, "${p.done}/${p.total}")
            rv.color(R.id.w_count, "setTextColor", lerp(day.ink, day.success, p.glow), lerp(night.ink, night.success, p.glow))
            rv.setContentDescription(R.id.w_count, "${p.done} of ${p.total} done")
        } else {
            rv.setViewVisibility(R.id.w_count, View.GONE)
        }

        // ---------- the bar
        if (p.total > 0 && !small) {
            rv.setViewVisibility(R.id.w_bar, View.VISIBLE)
            rv.setImageViewBitmap(R.id.w_bar, bar(p.fraction, if (p.complete) day.success else day.accent))
        } else {
            rv.setViewVisibility(R.id.w_bar, View.GONE)
        }

        // ---------- tasks, or a note
        rv.removeAllViews(R.id.w_rows)
        fun note(text: String) {
            rv.setViewVisibility(R.id.w_note, View.VISIBLE)
            rv.setTextViewText(R.id.w_note, text)
            rv.color(R.id.w_note, "setTextColor", day.ink2, night.ink2)
        }
        when {
            !s.widgetTitles -> note(if (p.total == 0) "Nothing to tick today" else if (p.complete) "All done for today" else "${p.done} of ${p.total} done · titles hidden")
            tasks.isEmpty() -> note("Nothing to tick today")
            else -> {
                rv.setViewVisibility(R.id.w_note, View.GONE)
                val n = rowsFor(heightDp)
                // When everything doesn't fit, keep a row's space for "+N more".
                val shown = if (tasks.size > n && n > 1) tasks.take(n - 1) else tasks.take(n)
                shown.forEach { task -> rv.addView(R.id.w_rows, row(ctx, data, task, today, day, night)) }
                val more = tasks.size - shown.size
                if (more > 0 && !small) {
                    rv.setViewVisibility(R.id.w_more, View.VISIBLE)
                    rv.setTextViewText(R.id.w_more, "+$more more · open Simplified")
                    rv.color(R.id.w_more, "setTextColor", day.ink2, night.ink2)
                    rv.setOnClickPendingIntent(R.id.w_more, openPending(ctx, today))
                } else {
                    rv.setViewVisibility(R.id.w_more, View.GONE)
                }
            }
        }
        return rv
    }

    private fun row(ctx: Context, data: AppData, task: DayTask, today: LocalDate, day: Tones, night: Tones): RemoteViews {
        val r = RemoteViews(ctx.packageName, R.layout.widget_row)
        val cat = data.category(task.categoryId).color
        r.setImageViewResource(R.id.r_check, if (task.done) R.drawable.widget_check_on else R.drawable.widget_check_off)
        if (task.done) r.color(R.id.r_check, "setColorFilter", day.cat(cat), night.cat(cat))
        else r.color(R.id.r_check, "setColorFilter", day.ink3, night.ink3)
        r.setContentDescription(R.id.r_check, (if (task.done) "Untick " else "Tick ") + task.title)
        r.setOnClickPendingIntent(R.id.r_check, togglePending(ctx, task, today))

        val title: CharSequence = if (task.done) SpannableString(task.title).apply { setSpan(StrikethroughSpan(), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) } else task.title
        r.setTextViewText(R.id.r_title, title)
        if (task.done) r.color(R.id.r_title, "setTextColor", day.ink3, night.ink3) else r.color(R.id.r_title, "setTextColor", day.ink, night.ink)
        val pd = if (task.done) null else priorityColor(task.priority, day)
        val pn = if (task.done) null else priorityColor(task.priority, night)
        if (pd != null && pn != null) {
            r.setViewVisibility(R.id.r_dot, View.VISIBLE)
            r.color(R.id.r_dot, "setColorFilter", pd, pn)
        }
        task.time?.let { tm ->
            r.setViewVisibility(R.id.r_time, View.VISIBLE)
            r.setTextViewText(R.id.r_time, Dates.time(tm, data.settings.use24h))
            r.color(R.id.r_time, "setTextColor", day.ink2, night.ink2)
        }
        r.setOnClickPendingIntent(R.id.r_body, openPending(ctx, today))
        return r
    }

    /** A thin rounded bar, drawn once per update (a bitmap scales cleanly at 5 dp tall). */
    private fun bar(fraction: Float, fill: Color): Bitmap {
        val w = 360
        val h = 10
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = 0x33808080
        c.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), h / 2f, h / 2f, paint)
        val fw = (w * fraction.coerceIn(0f, 1f))
        if (fw > 0f) {
            paint.color = fill.toArgb()
            c.drawRoundRect(RectF(0f, 0f, fw.coerceAtLeast(h.toFloat()), h.toFloat()), h / 2f, h / 2f, paint)
        }
        return bmp
    }

    private fun openPending(ctx: Context, day: LocalDate): PendingIntent = PendingIntent.getActivity(
        ctx, 9001,
        Intent(ctx, MainActivity::class.java).putExtra("openToday", day.toString())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Each row gets its own intent (the data URI makes it unique) saying what the tick should become. */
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
