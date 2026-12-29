package com.simplified.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/** One event row in the phone's "Simplified" calendar, as read from Android's calendar provider. */
data class CalRow(
    val eventId: Long,
    val title: String,
    val description: String,
    val dtStart: Long,
    val dtEnd: Long?,
    val duration: String?,
    val allDay: Boolean,
    val rrule: String?,
    val exdate: String? = null,
    val tentative: Boolean,
    val dirty: Boolean,
    val deleted: Boolean,
    val itemId: String?,
    val originalId: Long? = null,
    val originalInstanceTime: Long? = null,
    val cancelled: Boolean = false,
    val reminders: List<Int> = emptyList(),
    val fromClaude: Boolean = false,
)

/** What an item looks like as a calendar row (only the fields the phone calendar can hold). */
data class RowValues(
    val title: String,
    val description: String,
    val dtStart: Long,
    val dtEnd: Long?,
    val duration: String?,
    val allDay: Boolean,
    val timezone: String,
    val rrule: String?,
    val exdate: String?,
    val tentative: Boolean,
    /** Extra days, for repeats that a plain rule can't say. */
    val rdate: String? = null,
)

data class SyncPlan(
    val newItems: List<Pair<Long, Item>> = emptyList(),
    val changedItems: List<Item> = emptyList(),
    val removedItemIds: List<String> = emptyList(),
    val purgeRows: List<Long> = emptyList(),
    val markClean: List<Pair<Long, String>> = emptyList(),
    val insertRows: List<Item> = emptyList(),
    val updateRows: List<Pair<Long, Item>> = emptyList(),
    val deleteRows: List<Long> = emptyList(),
    val removeReminderRows: List<Long> = emptyList(),
    /** Days whose focus becomes an item, from a "focus: yes" line in the row's notes. */
    val focus: List<Pair<LocalDate, String>> = emptyList(),
) {
    val changesApp: Boolean get() = newItems.isNotEmpty() || changedItems.isNotEmpty() || removedItemIds.isNotEmpty() || focus.isNotEmpty()
    val isEmpty: Boolean get() = !changesApp && purgeRows.isEmpty() && markClean.isEmpty() && insertRows.isEmpty() &&
        updateRows.isEmpty() && deleteRows.isEmpty() && removeReminderRows.isEmpty()
    fun summary(): String {
        val parts = ArrayList<String>()
        if (newItems.isNotEmpty()) parts += "${newItems.size} new from phone"
        if (changedItems.isNotEmpty()) parts += "${changedItems.size} updated from phone"
        if (removedItemIds.isNotEmpty()) parts += "${removedItemIds.size} removed on phone"
        if (insertRows.isNotEmpty() || updateRows.isNotEmpty()) parts += "${insertRows.size + updateRows.size} sent to phone"
        if (deleteRows.isNotEmpty()) parts += "${deleteRows.size} deleted on phone"
        return if (parts.isEmpty()) "Up to date" else parts.joinToString(", ")
    }
}

object SyncLogic {

    /** Lines in a row's notes that set Simplified-only fields. Claude can write these when it adds an event. */
    data class Hints(
        val category: String? = null,
        val type: ItemType? = null,
        val emoji: String? = null,
        val tentative: Boolean = false,
        val dots: List<Milestone> = emptyList(),
        val fromClaude: Boolean = false,
        val notes: String = "",
        val priority: Priority? = null,
        /** "focus: yes" makes the item its day's one focus. */
        val focus: Boolean = false,
        /** "repeat: last working day of every month, skip holidays", for repeats a phone calendar can't hold. */
        val repeat: Repeat? = null,
    )

    fun parseHints(description: String, data: AppData): Hints {
        var category: String? = null
        var type: ItemType? = null
        var emoji: String? = null
        var tentative = false
        var claude = false
        var priority: Priority? = null
        var focus = false
        var repeat: Repeat? = null
        val dots = ArrayList<Milestone>()
        val keep = ArrayList<String>()
        val cats = data.categories
        for (line in description.lines()) {
            val t = line.trim()
            val m = Regex("^(category|type|emoji|dot|milestone|tentative|priority|focus|repeat|by|from)\\s*[:=]\\s*(.*)$", RegexOption.IGNORE_CASE).find(t)
            if (m == null) { keep += line; continue }
            val v = m.groupValues[2].trim()
            when (m.groupValues[1].lowercase()) {
                "category" -> category = cats.firstOrNull { it.id.equals(v, true) || it.name.equals(v, true) }?.id
                "type" -> type = when (v.lowercase()) { "task" -> ItemType.TASK; "note" -> ItemType.NOTE; "event" -> ItemType.EVENT; else -> null }
                "emoji" -> emoji = v.take(8)
                "tentative" -> tentative = v.lowercase() in setOf("yes", "true", "1", "y")
                "priority" -> priority = Priority.parse(v)
                "focus" -> focus = v.lowercase() in setOf("yes", "true", "1", "y")
                "repeat" -> SmartWords.read(v)?.let { repeat = it } ?: run { keep += line }
                "by", "from" -> claude = claude || v.contains("claude", ignoreCase = true)
                "dot", "milestone" -> {
                    // "2026-12-16 18:00 Admission" or "2026-12-16 Admission"
                    val dm = Regex("^(\\d{4}-\\d{2}-\\d{2})(?:\\s+(\\d{1,2}:\\d{2}(?:\\s*[ap]m)?|\\d{1,2}\\s*[ap]m))?\\s*(.*)$", RegexOption.IGNORE_CASE).find(v)
                    val d = dm?.let { Dates.parseDate(it.groupValues[1]) }
                    if (d != null) dots += Milestone(Defaults.newId(), d, Dates.parseTime(dm.groupValues[2]), dm.groupValues[3].trim())
                    else keep += line
                }
            }
        }
        return Hints(category, type, emoji, tentative, dots, claude, keep.joinToString("\n").trim(), priority, focus, repeat)
    }

    /** The fields of an item that live in the phone calendar, as one string. A change in it means the row needs rewriting. */
    fun signature(it: Item, off: DaysOff = DaysOff.NONE, until: LocalDate = it.date): String = (listOf(
        it.title, it.date, it.time, it.lastDate, it.endTime, Recurrence.toRRule(it.repeat), it.repeat.exDates.sorted(), it.notes.trim(), it.tentative,
    ) + if (it.repeat.needsDaysOff) Recurrence.phoneDates(it, off, until).toList() else emptyList()).joinToString("|")

    fun signatureHash(it: Item, off: DaysOff = DaysOff.NONE, until: LocalDate = it.date): String = Integer.toHexString(signature(it, off, until).hashCode())

    /** How far ahead days that depend on holidays are written out for the phone calendar: the end of next year. */
    fun until(today: LocalDate): LocalDate = LocalDate.of(today.year + 1, 12, 31)

    fun toRow(it: Item, zone: ZoneId, defaultDurationMin: Int, off: DaysOff = DaysOff.NONE, until: LocalDate = it.date): RowValues {
        val rrule = Recurrence.toRRule(it.repeat)
        val (leaveOut, add) = Recurrence.phoneDates(it, off, until)
        val repeats = rrule != null || add.isNotEmpty()
        fun dates(days: Collection<LocalDate>): String? = if (days.isEmpty()) null else days.sorted().joinToString(",") { d ->
            if (it.time == null) d.toString().replace("-", "") else LocalDateTime.of(d, it.time).atZone(zone).withZoneSameInstant(ZoneOffset.UTC)
                .toLocalDateTime().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")) + "Z"
        }
        val ex = dates(it.repeat.exDates + leaveOut)
        val extra = dates(add)
        if (it.time == null) {
            // Android stores all-day events at UTC midnight with an exclusive end.
            val start = it.date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            val endExclusive = it.lastDate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            val days = Dates.daysBetween(it.date, it.lastDate) + 1
            return RowValues(it.title, it.notes, start, if (!repeats) endExclusive else null, if (!repeats) null else "P${days}D", true, "UTC", rrule, ex, it.tentative, extra)
        }
        val startDt = LocalDateTime.of(it.date, it.time).atZone(zone)
        val endDt = when {
            it.isMultiDay -> LocalDateTime.of(it.lastDate, it.endTime ?: LocalTime.of(23, 59)).atZone(zone)
            it.endTime != null && it.endTime > it.time -> LocalDateTime.of(it.date, it.endTime).atZone(zone)
            else -> startDt.plusMinutes(defaultDurationMin.toLong())
        }
        val startMs = startDt.toInstant().toEpochMilli()
        val endMs = endDt.toInstant().toEpochMilli().coerceAtLeast(startMs + 60_000)
        val secs = (endMs - startMs) / 1000
        return RowValues(it.title, it.notes, startMs, if (!repeats) endMs else null, if (!repeats) null else "PT${secs}S", false, zone.id, rrule, ex, it.tentative, extra)
    }

    /** Reads a row into the calendar fields of an item, keeping everything else from [base]. */
    fun fromRow(row: CalRow, base: Item, zone: ZoneId, data: AppData, isNew: Boolean): Item {
        val hints = parseHints(row.description, data)
        // A smart repeat stays as it is when the phone still has the rule it was given: the row can't say it all.
        val same = !isNew && base.repeat.needsDaysOff && row.rrule.orEmpty().removePrefix("RRULE:") == Recurrence.toRRule(base.repeat).orEmpty()
        val repeat = hints.repeat ?: if (same) base.repeat else Recurrence.fromRRule(row.rrule) ?: Repeat()
        val exDates = if (same) base.repeat.exDates else parseExDates(row.exdate, row.allDay, zone)
        var date: LocalDate
        var time: LocalTime?
        var endDate: LocalDate?
        var endTime: LocalTime?
        val durSecs = Recurrence.durationSeconds(row.duration)
        val endMs = row.dtEnd ?: durSecs?.let { row.dtStart + it * 1000 }
        if (row.allDay) {
            date = Instant.ofEpochMilli(row.dtStart).atZone(ZoneOffset.UTC).toLocalDate()
            val last = endMs?.let { Instant.ofEpochMilli(it - 1).atZone(ZoneOffset.UTC).toLocalDate() } ?: date
            endDate = if (last > date) last else null
            time = null
            endTime = null
        } else {
            val st = Instant.ofEpochMilli(row.dtStart).atZone(zone).toLocalDateTime()
            val en = endMs?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime() }
            date = st.toLocalDate()
            time = st.toLocalTime().withSecond(0).withNano(0)
            if (en != null && en.toLocalDate() > date) {
                endDate = en.toLocalDate()
                endTime = en.toLocalTime().withSecond(0).withNano(0)
            } else {
                endDate = null
                endTime = en?.toLocalTime()?.withSecond(0)?.withNano(0)?.takeIf { e -> e > time!! }
            }
        }
        val type = hints.type ?: if (isNew) guessType(row.title) else base.type
        val category = hints.category ?: if (isNew) guessCategory(row.title, data) else base.category
        return Recurrence.aligned(base.copy(
            title = row.title.trim().ifEmpty { "(no title)" },
            notes = hints.notes,
            date = date, time = time, endDate = endDate, endTime = endTime,
            repeat = repeat.copy(exDates = exDates),
            tentative = row.tentative || hints.tentative,
            type = type,
            category = category,
            emoji = hints.emoji ?: base.emoji,
            priority = hints.priority ?: base.priority,
            milestones = if (hints.dots.isNotEmpty()) hints.dots else base.milestones,
            reminders = if (row.reminders.isNotEmpty()) row.reminders.distinct().sorted() else base.reminders,
        ), data.daysOff)
    }

    private fun guessType(title: String): ItemType {
        val t = title.trim().lowercase()
        return if (t.startsWith("task:") || t.startsWith("todo:") || t.startsWith("☐")) ItemType.TASK else ItemType.EVENT
    }

    private fun guessCategory(title: String, data: AppData): String {
        val t = title.lowercase()
        val leave = data.categories.firstOrNull { it.kind == CatKind.LEAVE }
        if (leave != null && Regex("\\b(on leave|leave|apl|day off|vacation)\\b").containsMatchIn(t)) return leave.id
        return data.settings.defaultCategory
    }

    private fun parseExDates(ex: String?, allDay: Boolean, zone: ZoneId): Set<LocalDate> {
        if (ex.isNullOrBlank()) return emptySet()
        return ex.split(',', ';').mapNotNull { raw ->
            val v = raw.substringAfter(':').trim()
            val digits = v.filter { it.isDigit() }
            if (digits.length < 8) return@mapNotNull null
            runCatching {
                val d = LocalDate.of(digits.substring(0, 4).toInt(), digits.substring(4, 6).toInt(), digits.substring(6, 8).toInt())
                if (!allDay && v.endsWith("Z") && digits.length >= 12) {
                    LocalDateTime.of(d, LocalTime.of(digits.substring(8, 10).toInt(), digits.substring(10, 12).toInt()))
                        .atOffset(ZoneOffset.UTC).atZoneSameInstant(zone).toLocalDate()
                } else d
            }.getOrNull()
        }.toSet()
    }

    /**
     * Works out what to change on each side. The phone calendar wins for fields it holds when a row was
     * edited outside the app (Claude, or another calendar app); otherwise the app's version is pushed.
     */
    fun plan(data: AppData, rows: List<CalRow>, zone: ZoneId, now: Long): SyncPlan {
        val off = data.daysOff
        val far = until(Instant.ofEpochMilli(now).atZone(zone).toLocalDate())
        val itemsById = data.items.associateBy { it.id }
        val rowsById = rows.associateBy { it.eventId }
        val newItems = ArrayList<Pair<Long, Item>>()
        val changed = ArrayList<Item>()
        val removed = ArrayList<String>()
        val purge = ArrayList<Long>()
        val clean = ArrayList<Pair<Long, String>>()
        val insert = ArrayList<Item>()
        val update = ArrayList<Pair<Long, Item>>()
        val delete = ArrayList<Long>()
        val dropReminders = ArrayList<Long>()
        val focus = ArrayList<Pair<LocalDate, String>>()
        val touched = HashSet<String>()

        for (row in rows) {
            val item = row.itemId?.let { itemsById[it] }
            when {
                row.deleted -> {
                    purge += row.eventId
                    if (item != null && item.sync.eventId == row.eventId && row.eventId !in data.pendingRowDeletes) {
                        removed += item.id
                        touched += item.id
                    }
                }
                row.eventId in data.pendingRowDeletes -> delete += row.eventId
                row.originalId != null && row.cancelled -> {
                    // A single repeat was removed on the phone: skip that date in the app.
                    val parent = rows.firstOrNull { it.eventId == row.originalId }?.itemId?.let { itemsById[it] }
                    if (parent != null && row.dirty) {
                        val d = Instant.ofEpochMilli(row.originalInstanceTime ?: row.dtStart).atZone(if (row.allDay) ZoneOffset.UTC else zone).toLocalDate()
                        val p = changed.firstOrNull { it.id == parent.id } ?: parent
                        changed.removeAll { it.id == parent.id }
                        changed += p.copy(repeat = p.repeat.copy(exDates = p.repeat.exDates + d), updatedAt = now)
                        touched += parent.id
                    }
                    if (row.dirty) clean += row.eventId to (row.itemId ?: "")
                }
                item == null -> {
                    // Added outside the app (or its item was lost): bring it in.
                    val base = Item(id = Defaults.newId(), title = row.title, date = LocalDate.now(zone), createdAt = now, updatedAt = now,
                        source = if (row.fromClaude) Source.CLAUDE else Source.PHONE)
                    var created = fromRow(row, base, zone, data, isNew = true)
                    val hints = parseHints(row.description, data)
                    if (hints.fromClaude) created = created.copy(source = Source.CLAUDE)
                    created = created.copy(sync = SyncMeta(row.eventId, signatureHash(created, off, far)))
                    newItems += row.eventId to created
                    if (hints.focus) focus += created.date to created.id
                    clean += row.eventId to created.id
                    if (row.reminders.isNotEmpty()) dropReminders += row.eventId
                    if (created.notes.trim() != row.description.trim()) update += row.eventId to created
                    // A single repeat edited on the phone: the parent skips that date, the edit stands alone.
                    if (row.originalId != null && row.originalInstanceTime != null) {
                        val parent = rows.firstOrNull { it.eventId == row.originalId }?.itemId?.let { itemsById[it] }
                        if (parent != null) {
                            val d = Instant.ofEpochMilli(row.originalInstanceTime).atZone(if (row.allDay) ZoneOffset.UTC else zone).toLocalDate()
                            val p = changed.firstOrNull { it.id == parent.id } ?: parent
                            changed.removeAll { it.id == parent.id }
                            changed += p.copy(repeat = p.repeat.copy(exDates = p.repeat.exDates + d), updatedAt = now)
                            touched += parent.id
                        }
                    }
                }
                row.dirty -> {
                    val updated = fromRow(row, item, zone, data, isNew = false)
                    val withMeta = updated.copy(updatedAt = now, sync = SyncMeta(row.eventId, signatureHash(updated, off, far)))
                    changed += withMeta
                    if (parseHints(row.description, data).focus) focus += withMeta.date to item.id
                    touched += item.id
                    clean += row.eventId to item.id
                    if (row.reminders.isNotEmpty()) dropReminders += row.eventId
                    // If the phone kept hint lines in the notes, rewrite the row without them.
                    if (withMeta.notes.trim() != row.description.trim()) update += row.eventId to withMeta
                }
                else -> {
                    if (item.sync.eventId != row.eventId) {
                        // Two rows point at one item (a copy made elsewhere): keep the item's own row only.
                        if (item.sync.eventId != null && rowsById.containsKey(item.sync.eventId)) delete += row.eventId
                        continue
                    }
                    if (signatureHash(item, off, far) != item.sync.pushedHash) update += row.eventId to item
                }
            }
        }
        for (item in data.items) {
            if (item.id in touched) continue
            val id = item.sync.eventId
            if (id == null || !rowsById.containsKey(id)) insert += item
        }
        // Rows queued for deletion that no longer exist need nothing more.
        return SyncPlan(newItems, changed, removed.distinct(), purge, clean, insert, update, delete.distinct(), dropReminders, focus)
    }

    /** Makes the items named by a plan's "focus: yes" lines their day's focus (after the items are in). */
    fun applyFocus(d: AppData, focus: List<Pair<LocalDate, String>>): AppData {
        if (focus.isEmpty()) return d
        val add = focus.mapNotNull { (day, id) -> d.item(id)?.let { day to DayFocus(it.title, "i/$id") } }
        return d.copy(focus = d.focus + add)
    }
}
