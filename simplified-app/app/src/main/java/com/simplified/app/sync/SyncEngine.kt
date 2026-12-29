package com.simplified.app.sync

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.provider.CalendarContract
import android.util.Log
import com.simplified.app.SimplifiedApp
import com.simplified.app.data.Store
import com.simplified.core.SyncLogic
import com.simplified.core.SyncMeta
import com.simplified.core.SyncPlan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.ZoneId

/** Keeps the app and the phone's "Simplified" calendar in step, in both directions. */
class SyncEngine(private val ctx: Context, private val store: Store, private val scope: CoroutineScope) {
    private val mutex = Mutex()
    private var pending: Job? = null
    val running = MutableStateFlow(false)

    fun requestSync(reason: String, delayMs: Long = 1200) {
        if (!store.data.value.settings.phoneLink) return
        pending?.cancel()
        pending = scope.launch {
            delay(delayMs)
            syncNow(reason)
        }
    }

    suspend fun syncNow(reason: String): String = withContext(Dispatchers.IO) {
        store.loaded.first { it }
        mutex.withLock {
            val s = store.data.value.settings
            if (!s.phoneLink) return@withLock "The phone calendar link is off."
            if (!PhoneCalendar.hasPermission(ctx)) {
                record("Calendar permission is off. Turn it on to sync with Claude.")
                return@withLock "Calendar permission is off."
            }
            running.value = true
            try {
                var summary = "Up to date"
                var passes = 0
                while (passes < 3) {
                    val plan = onePass()
                    if (passes == 0) summary = plan.summary()
                    passes++
                    if (plan.isEmpty || !plan.changesApp) break
                }
                Log.i("Simplified", "sync ($reason): $summary")
                record(summary)
                summary
            } catch (e: Exception) {
                Log.e("Simplified", "sync failed", e)
                val msg = "Sync failed: ${e.message ?: e.javaClass.simpleName}"
                record(msg)
                msg
            } finally {
                running.value = false
            }
        }
    }

    private fun record(msg: String) {
        store.updateFromSync { d -> d.copy(sync = d.sync.copy(lastSyncAt = System.currentTimeMillis(), lastResult = msg)) }
    }

    private fun onePass(): SyncPlan {
        val cr = ctx.contentResolver
        val zone = ZoneId.systemDefault()
        val calId = PhoneCalendar.ensureCalendar(cr, BRAND)
        val rows = PhoneCalendar.readRows(cr, calId)
        val data = store.data.value
        val plan = SyncLogic.plan(data, rows, zone, System.currentTimeMillis())
        if (plan.isEmpty) {
            if (data.sync.calendarId != calId) store.updateFromSync { d -> d.copy(sync = d.sync.copy(calendarId = calId)) }
            return plan
        }
        plan.purgeRows.forEach { PhoneCalendar.delete(cr, it) }
        plan.deleteRows.forEach { PhoneCalendar.delete(cr, it) }
        plan.markClean.forEach { (ev, id) -> PhoneCalendar.markClean(cr, ev, id) }
        plan.removeReminderRows.forEach { PhoneCalendar.dropReminders(cr, it) }
        val dur = data.settings.defaultDurationMin
        val off = data.daysOff
        val far = SyncLogic.until(java.time.LocalDate.now(zone))
        val pushed = HashMap<String, SyncMeta>()
        for ((ev, item) in plan.updateRows) {
            val h = SyncLogic.signatureHash(item, off, far)
            if (PhoneCalendar.update(cr, calId, ev, item.id, SyncLogic.toRow(item, zone, dur, off, far), h)) pushed[item.id] = SyncMeta(ev, h)
        }
        for (item in plan.insertRows) {
            val h = SyncLogic.signatureHash(item, off, far)
            PhoneCalendar.insert(cr, calId, item.id, SyncLogic.toRow(item, zone, dur, off, far), h)?.let { pushed[item.id] = SyncMeta(it, h) }
        }
        val newItems = plan.newItems.map { it.second }
        val changed = plan.changedItems.associateBy { it.id }
        val removed = plan.removedItemIds.toSet()
        val finished = plan.deleteRows.toSet() + plan.purgeRows.toSet()
        store.updateFromSync { d ->
            val kept = d.items.filter { it.id !in removed }.map { cur ->
                val base = changed[cur.id] ?: cur
                pushed[base.id]?.let { base.copy(sync = it) } ?: base
            }
            val added = newItems.filter { n -> kept.none { it.id == n.id } }.map { n -> pushed[n.id]?.let { n.copy(sync = it) } ?: n }
            SyncLogic.applyFocus(d.copy(items = kept + added, pendingRowDeletes = d.pendingRowDeletes - finished, sync = d.sync.copy(calendarId = calId)), plan.focus)
        }
        return plan
    }

    /** Turns the link off. With [removeFromPhone] the Simplified calendar and its rows are deleted from the phone too. */
    suspend fun unlink(removeFromPhone: Boolean) = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (removeFromPhone && PhoneCalendar.hasPermission(ctx)) runCatching { PhoneCalendar.removeCalendar(ctx.contentResolver) }
            store.update { d ->
                d.copy(
                    items = d.items.map { it.copy(sync = SyncMeta()) },
                    pendingRowDeletes = emptySet(),
                    settings = d.settings.copy(phoneLink = false),
                    sync = d.sync.copy(calendarId = null, lastResult = "Link turned off", lastSyncAt = System.currentTimeMillis()),
                )
            }
            CalendarChangeJob.cancel(ctx)
        }
    }

    companion object {
        const val BRAND = 0xFFE4002B.toInt()
    }
}

/** Wakes the app when anything changes in the phone's calendars, even while Simplified is closed. */
class CalendarChangeJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext as SimplifiedApp
        app.appScope.launch {
            try {
                app.store.loadBlocking()
                app.sync.syncNow("phone calendar changed")
            } finally {
                jobFinished(params, false)
                schedule(applicationContext)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    companion object {
        private const val JOB_ID = 4201

        fun schedule(ctx: Context) {
            val js = ctx.getSystemService(JobScheduler::class.java) ?: return
            val job = JobInfo.Builder(JOB_ID, ComponentName(ctx, CalendarChangeJob::class.java))
                .addTriggerContentUri(JobInfo.TriggerContentUri(CalendarContract.Events.CONTENT_URI, JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS))
                .setTriggerContentUpdateDelay(3_000)
                .setTriggerContentMaxDelay(20_000)
                .build()
            runCatching { js.schedule(job) }
        }

        fun cancel(ctx: Context) {
            ctx.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID)
        }
    }
}
