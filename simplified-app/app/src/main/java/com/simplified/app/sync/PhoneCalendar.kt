package com.simplified.app.sync

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Reminders
import androidx.core.content.ContextCompat
import com.simplified.core.CalRow
import com.simplified.core.RowValues
import java.util.TimeZone

/**
 * Simplified's own calendar on the phone, in a local account that never syncs anywhere.
 * The app reads and writes it as the calendar's "sync adapter", so it can see what Claude (or any
 * other calendar app) added, changed or deleted, and clear those marks once it has taken them in.
 */
object PhoneCalendar {
    const val ACCOUNT_NAME = "Simplified"
    const val ACCOUNT_TYPE = CalendarContract.ACCOUNT_TYPE_LOCAL
    const val CALENDAR_NAME = "Simplified"
    private const val CLAUDE_PACKAGE = "com.anthropic.claude"

    fun hasPermission(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

    private fun asAdapter(uri: Uri): Uri = uri.buildUpon()
        .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
        .appendQueryParameter(Calendars.ACCOUNT_NAME, ACCOUNT_NAME)
        .appendQueryParameter(Calendars.ACCOUNT_TYPE, ACCOUNT_TYPE)
        .build()

    fun findCalendar(cr: ContentResolver): Long? {
        cr.query(
            Calendars.CONTENT_URI, arrayOf(Calendars._ID),
            "${Calendars.ACCOUNT_NAME}=? AND ${Calendars.ACCOUNT_TYPE}=?", arrayOf(ACCOUNT_NAME, ACCOUNT_TYPE), null,
        )?.use { c -> if (c.moveToFirst()) return c.getLong(0) }
        return null
    }

    fun ensureCalendar(cr: ContentResolver, color: Int): Long {
        findCalendar(cr)?.let { id ->
            val v = ContentValues().apply { put(Calendars.CALENDAR_COLOR, color) }
            cr.update(asAdapter(ContentUris.withAppendedId(Calendars.CONTENT_URI, id)), v, null, null)
            return id
        }
        val v = ContentValues().apply {
            put(Calendars.ACCOUNT_NAME, ACCOUNT_NAME)
            put(Calendars.ACCOUNT_TYPE, ACCOUNT_TYPE)
            put(Calendars.NAME, CALENDAR_NAME)
            put(Calendars.CALENDAR_DISPLAY_NAME, CALENDAR_NAME)
            put(Calendars.CALENDAR_COLOR, color)
            put(Calendars.CALENDAR_ACCESS_LEVEL, Calendars.CAL_ACCESS_OWNER)
            put(Calendars.OWNER_ACCOUNT, ACCOUNT_NAME)
            put(Calendars.VISIBLE, 1)
            put(Calendars.SYNC_EVENTS, 1)
            put(Calendars.CALENDAR_TIME_ZONE, TimeZone.getDefault().id)
        }
        val uri = cr.insert(asAdapter(Calendars.CONTENT_URI), v) ?: throw IllegalStateException("the phone refused to create the Simplified calendar")
        return ContentUris.parseId(uri)
    }

    fun removeCalendar(cr: ContentResolver) {
        val id = findCalendar(cr) ?: return
        cr.delete(asAdapter(ContentUris.withAppendedId(Calendars.CONTENT_URI, id)), null, null)
    }

    private val baseProjection = arrayOf(
        Events._ID, Events.TITLE, Events.DESCRIPTION, Events.DTSTART, Events.DTEND, Events.DURATION, Events.ALL_DAY,
        Events.RRULE, Events.EXDATE, Events.AVAILABILITY, Events.STATUS, Events.DIRTY, Events.DELETED, Events.SYNC_DATA1,
        Events.ORIGINAL_ID, Events.ORIGINAL_INSTANCE_TIME, Events.HAS_ALARM,
    )

    private fun Cursor.str(col: String): String? = getColumnIndex(col).let { if (it < 0 || isNull(it)) null else getString(it) }
    private fun Cursor.lng(col: String): Long? = getColumnIndex(col).let { if (it < 0 || isNull(it)) null else getLong(it) }
    private fun Cursor.int(col: String): Int? = getColumnIndex(col).let { if (it < 0 || isNull(it)) null else getInt(it) }

    fun readRows(cr: ContentResolver, calendarId: Long): List<CalRow> {
        val uri = asAdapter(Events.CONTENT_URI)
        val sel = "${Events.CALENDAR_ID}=?"
        val args = arrayOf(calendarId.toString())
        // "mutators" (Android 13+) lists the apps that changed an event, which tells us when Claude added it.
        val cursor = try {
            cr.query(uri, baseProjection + "mutators", sel, args, null)
        } catch (e: Exception) {
            null
        } ?: cr.query(uri, baseProjection, sel, args, null) ?: return emptyList()
        val rows = ArrayList<CalRow>()
        cursor.use { c ->
            while (c.moveToNext()) {
                val id = c.lng(Events._ID) ?: continue
                val hasAlarm = (c.int(Events.HAS_ALARM) ?: 0) == 1
                val mutators = c.str("mutators").orEmpty()
                rows += CalRow(
                    eventId = id,
                    title = c.str(Events.TITLE).orEmpty(),
                    description = c.str(Events.DESCRIPTION).orEmpty(),
                    dtStart = c.lng(Events.DTSTART) ?: 0L,
                    dtEnd = c.lng(Events.DTEND),
                    duration = c.str(Events.DURATION),
                    allDay = (c.int(Events.ALL_DAY) ?: 0) == 1,
                    rrule = c.str(Events.RRULE),
                    exdate = c.str(Events.EXDATE),
                    tentative = c.int(Events.AVAILABILITY) == Events.AVAILABILITY_TENTATIVE || c.int(Events.STATUS) == Events.STATUS_TENTATIVE,
                    dirty = (c.int(Events.DIRTY) ?: 0) == 1,
                    deleted = (c.int(Events.DELETED) ?: 0) == 1,
                    itemId = c.str(Events.SYNC_DATA1)?.takeIf { it.isNotEmpty() },
                    originalId = c.lng(Events.ORIGINAL_ID),
                    originalInstanceTime = c.lng(Events.ORIGINAL_INSTANCE_TIME),
                    cancelled = c.int(Events.STATUS) == Events.STATUS_CANCELED,
                    reminders = if (hasAlarm) readReminders(cr, id) else emptyList(),
                    fromClaude = mutators.contains(CLAUDE_PACKAGE) || mutators.contains("anthropic"),
                )
            }
        }
        return rows
    }

    private fun readReminders(cr: ContentResolver, eventId: Long): List<Int> {
        val out = ArrayList<Int>()
        cr.query(Reminders.CONTENT_URI, arrayOf(Reminders.MINUTES), "${Reminders.EVENT_ID}=?", arrayOf(eventId.toString()), null)?.use { c ->
            while (c.moveToNext()) { val m = c.getInt(0); if (m >= 0) out += m }
        }
        return out
    }

    /** Simplified rings its own reminders, so it removes the phone's copies to avoid a second alert. */
    fun dropReminders(cr: ContentResolver, eventId: Long) {
        cr.delete(asAdapter(Reminders.CONTENT_URI), "${Reminders.EVENT_ID}=?", arrayOf(eventId.toString()))
        cr.update(asAdapter(ContentUris.withAppendedId(Events.CONTENT_URI, eventId)), ContentValues().apply { put(Events.HAS_ALARM, 0) }, null, null)
    }

    private fun values(calendarId: Long?, itemId: String, r: RowValues, hash: String): ContentValues = ContentValues().apply {
        if (calendarId != null) put(Events.CALENDAR_ID, calendarId)
        put(Events.TITLE, r.title)
        put(Events.DESCRIPTION, r.description)
        put(Events.DTSTART, r.dtStart)
        if (r.dtEnd != null) put(Events.DTEND, r.dtEnd) else putNull(Events.DTEND)
        if (r.duration != null) put(Events.DURATION, r.duration) else putNull(Events.DURATION)
        put(Events.ALL_DAY, if (r.allDay) 1 else 0)
        put(Events.EVENT_TIMEZONE, r.timezone)
        if (r.rrule != null) put(Events.RRULE, r.rrule) else putNull(Events.RRULE)
        if (r.exdate != null) put(Events.EXDATE, r.exdate) else putNull(Events.EXDATE)
        if (r.rdate != null) put(Events.RDATE, r.rdate) else putNull(Events.RDATE)
        put(Events.AVAILABILITY, if (r.tentative) Events.AVAILABILITY_TENTATIVE else Events.AVAILABILITY_BUSY)
        put(Events.STATUS, if (r.tentative) Events.STATUS_TENTATIVE else Events.STATUS_CONFIRMED)
        put(Events.HAS_ALARM, 0)
        put(Events.SYNC_DATA1, itemId)
        put(Events.SYNC_DATA2, hash)
        // A sync id makes deletions by other apps leave a "deleted" mark for us instead of vanishing.
        put(Events._SYNC_ID, "s-$itemId")
        put(Events.DIRTY, 0)
    }

    fun insert(cr: ContentResolver, calendarId: Long, itemId: String, r: RowValues, hash: String): Long? {
        val uri = cr.insert(asAdapter(Events.CONTENT_URI), values(calendarId, itemId, r, hash)) ?: return null
        return ContentUris.parseId(uri)
    }

    fun update(cr: ContentResolver, calendarId: Long, eventId: Long, itemId: String, r: RowValues, hash: String): Boolean =
        cr.update(asAdapter(ContentUris.withAppendedId(Events.CONTENT_URI, eventId)), values(null, itemId, r, hash), null, null) > 0

    fun markClean(cr: ContentResolver, eventId: Long, itemId: String) {
        val v = ContentValues().apply {
            put(Events.DIRTY, 0)
            if (itemId.isNotEmpty()) {
                put(Events.SYNC_DATA1, itemId)
                put(Events._SYNC_ID, "s-$itemId")
            }
        }
        cr.update(asAdapter(ContentUris.withAppendedId(Events.CONTENT_URI, eventId)), v, null, null)
    }

    /** As the sync adapter, this removes the row for good (no "deleted" mark left behind). */
    fun delete(cr: ContentResolver, eventId: Long) {
        cr.delete(asAdapter(ContentUris.withAppendedId(Events.CONTENT_URI, eventId)), null, null)
    }
}
