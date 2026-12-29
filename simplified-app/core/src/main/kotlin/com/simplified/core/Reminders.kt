package com.simplified.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

data class Trigger(
    val key: String,
    val at: Long,
    val itemId: String?,
    val listId: String?,
    val taskId: String?,
    val date: LocalDate,
    val title: String,
    val text: String,
    val isTask: Boolean,
)

object Reminders {
    /** The next reminders to schedule, earliest first. */
    fun upcoming(data: AppData, now: Long, zone: ZoneId, horizonDays: Int = 45, max: Int = 60): List<Trigger> {
        val s = data.settings
        val today = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(now), zone).toLocalDate()
        val from = today.minusDays(8) // a "1 week before" reminder for something 7 days out can still be ahead
        val to = today.plusDays(horizonDays.toLong())
        val allDayAt = LocalTime.of((s.allDayReminderMin / 60).coerceIn(0, 23), s.allDayReminderMin % 60)
        val out = ArrayList<Trigger>()
        for (item in data.items) {
            if (item.reminders.isEmpty()) continue
            val cat = data.category(item.category)
            for (occ in Recurrence.occurrences(item, from, to, data.daysOff)) {
                if (item.type == ItemType.TASK && item.isDoneOn(occ.start)) continue
                val base = LocalDateTime.of(occ.start, item.time ?: allDayAt)
                for (m in item.reminders) {
                    val at = base.minusMinutes(m.toLong()).atZone(zone).toInstant().toEpochMilli()
                    if (at <= now) continue
                    val whenText = if (item.time != null) {
                        val day = Dates.relativeLabel(occ.start, base.minusMinutes(m.toLong()).toLocalDate())
                        "${if (day == "Today") "" else "$day, "}${Dates.time(item.time, s.use24h)}"
                    } else {
                        val day = Dates.relativeLabel(occ.start, base.minusMinutes(m.toLong()).toLocalDate())
                        if (occ.isSpan) "$day to ${Dates.shortDay(occ.end)}" else "$day, all day"
                    }
                    out += Trigger(
                        key = "i:${item.id}:${occ.start}:$m", at = at, itemId = item.id, listId = null, taskId = null, date = occ.start,
                        title = (if (item.emoji.isNotEmpty()) item.emoji + " " else "") + item.title,
                        text = "$whenText · ${cat.name}", isTask = item.type == ItemType.TASK,
                    )
                }
            }
        }
        for (l in data.lists) for (t in l.tasks) {
            if (!t.remind || t.done || t.due == null) continue
            val at = LocalDateTime.of(t.due, t.dueTime ?: allDayAt).atZone(zone).toInstant().toEpochMilli()
            if (at <= now || t.due.isAfter(to)) continue
            out += Trigger("t:${l.id}:${t.id}", at, null, l.id, t.id, t.due, t.text, "Due today · ${l.title}", true)
        }
        return out.sortedBy { it.at }.take(max)
    }
}
