package com.simplified.app.reminders

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.util.Log
import com.simplified.app.MainActivity
import com.simplified.app.R
import com.simplified.app.SimplifiedApp
import com.simplified.core.AppData
import com.simplified.core.Reminders
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/**
 * Simplified's own reminders. The next 60 are handed to Android's alarm clock and re-planned after
 * every change, after a restart and once a day.
 */
object ReminderScheduler {
    const val CHANNEL = "reminders"
    private const val PREFS = "reminders"
    private const val KEY_CODES = "codes"
    const val ACTION_FIRE = "com.simplified.app.REMINDER"
    const val ACTION_DONE = "com.simplified.app.DONE"
    const val ACTION_SNOOZE = "com.simplified.app.SNOOZE"
    const val ACTION_REFRESH = "com.simplified.app.REFRESH"

    fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Reminders you set on items and list tasks"
            })
        }
    }

    private fun code(key: String): Int = key.hashCode() and 0x3FFFFFFF

    private fun firePending(ctx: Context, key: String, title: String, text: String, date: String, itemId: String?, listId: String?, taskId: String?, isTask: Boolean): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, code(key),
            Intent(ctx, ReminderReceiver::class.java).setAction(ACTION_FIRE)
                .putExtra("key", key).putExtra("title", title).putExtra("text", text).putExtra("date", date)
                .putExtra("itemId", itemId).putExtra("listId", listId).putExtra("taskId", taskId).putExtra("isTask", isTask),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun reschedule(ctx: Context, data: AppData) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val triggers = Reminders.upcoming(data, now, ZoneId.systemDefault())
        val newCodes = triggers.map { code(it.key) }.toSet()
        // Cancel alarms that are no longer wanted.
        prefs.getStringSet(KEY_CODES, emptySet())!!.mapNotNull { it.toIntOrNull() }.filter { it !in newCodes }.forEach { c ->
            val pi = PendingIntent.getBroadcast(ctx, c, Intent(ctx, ReminderReceiver::class.java).setAction(ACTION_FIRE),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
            if (pi != null) { am.cancel(pi); pi.cancel() }
        }
        for (t in triggers) {
            val pi = firePending(ctx, t.key, t.title, t.text, t.date.toString(), t.itemId, t.listId, t.taskId, t.isTask)
            try {
                if (am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.at, pi)
                else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.at, pi)
            } catch (e: SecurityException) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.at, pi)
            }
        }
        prefs.edit().putStringSet(KEY_CODES, newCodes.map { it.toString() }.toSet()).apply()
        scheduleDailyRefresh(ctx)
        Log.i("Simplified", "reminders planned: ${triggers.size}")
    }

    private fun scheduleDailyRefresh(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(ctx, 77, Intent(ctx, ReminderReceiver::class.java).setAction(ACTION_REFRESH),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        am.setInexactRepeating(AlarmManager.RTC, System.currentTimeMillis() + AlarmManager.INTERVAL_HALF_DAY, AlarmManager.INTERVAL_DAY, pi)
    }

    fun show(ctx: Context, intent: Intent) {
        ensureChannel(ctx)
        val key = intent.getStringExtra("key") ?: return
        val title = intent.getStringExtra("title") ?: "Reminder"
        val text = intent.getStringExtra("text") ?: ""
        val date = intent.getStringExtra("date") ?: LocalDate.now().toString()
        val isTask = intent.getBooleanExtra("isTask", false)
        val id = code(key)
        val open = PendingIntent.getActivity(
            ctx, id, Intent(ctx, MainActivity::class.java).putExtra("openDate", date).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        fun action(act: String, label: String, req: Int): Notification.Action {
            val pi = PendingIntent.getBroadcast(
                ctx, req, Intent(intent).setClass(ctx, ReminderActionReceiver::class.java).setAction(act),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            return Notification.Action.Builder(null as Icon?, label, pi).build()
        }
        val b = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFFE4002B.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(action(ACTION_SNOOZE, "Snooze 10 min", id + 1))
        if (isTask) b.addAction(action(ACTION_DONE, "Done", id + 2))
        ctx.getSystemService(NotificationManager::class.java).notify(id, b.build())
    }

    fun snooze(ctx: Context, intent: Intent) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val key = (intent.getStringExtra("key") ?: return) + ":snooze"
        val pi = PendingIntent.getBroadcast(ctx, code(key), Intent(intent).setClass(ctx, ReminderReceiver::class.java).setAction(ACTION_FIRE).putExtra("key", key),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val at = System.currentTimeMillis() + 10 * 60_000L
        if (am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    fun cancelShown(ctx: Context, intent: Intent) {
        val key = intent.getStringExtra("key") ?: return
        ctx.getSystemService(NotificationManager::class.java).cancel(code(key))
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ReminderScheduler.ACTION_FIRE -> ReminderScheduler.show(context, intent)
            ReminderScheduler.ACTION_REFRESH -> replan(context)
        }
    }
}

class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ReminderScheduler.cancelShown(context, intent)
        when (intent.action) {
            ReminderScheduler.ACTION_SNOOZE -> ReminderScheduler.snooze(context, intent)
            ReminderScheduler.ACTION_DONE -> {
                val pending = goAsync()
                val app = context.applicationContext as SimplifiedApp
                app.appScope.launch {
                    try {
                        app.store.loadBlocking()
                        val itemId = intent.getStringExtra("itemId")
                        val listId = intent.getStringExtra("listId")
                        val taskId = intent.getStringExtra("taskId")
                        val date = runCatching { LocalDate.parse(intent.getStringExtra("date")) }.getOrNull() ?: LocalDate.now()
                        if (itemId != null) {
                            val item = app.store.data.value.item(itemId)
                            if (item != null && !item.isDoneOn(date)) app.store.toggleDone(itemId, date)
                        } else if (listId != null && taskId != null) {
                            val t = app.store.data.value.list(listId)?.tasks?.firstOrNull { it.id == taskId }
                            if (t != null && !t.done) app.store.toggleTask(listId, taskId)
                        }
                        app.store.saveNow()
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) replan(context)
    }
}

private fun replan(context: Context) {
    val app = context.applicationContext as SimplifiedApp
    app.appScope.launch {
        app.store.loadBlocking()
        ReminderScheduler.reschedule(app, app.store.data.value)
        if (app.store.data.value.settings.phoneLink) com.simplified.app.sync.CalendarChangeJob.schedule(app)
        // After a restart or an update the widget redraws with the new day (and the new layout).
        if (com.simplified.app.widget.TodayWidget.ids(app).isNotEmpty()) {
            runCatching { com.simplified.app.widget.TodayWidget.refreshAll(app) }
            com.simplified.app.widget.TodayWidget.scheduleMidnight(app)
        }
    }
}
