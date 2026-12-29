@file:OptIn(ExperimentalLayoutApi::class)

package com.simplified.app.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.simplified.app.ui.Actions
import com.simplified.app.ui.LocalStore
import com.simplified.app.ui.Overlay
import com.simplified.app.ui.components.Chip
import com.simplified.app.ui.components.ConfirmDialog
import com.simplified.app.ui.components.DatePickDialog
import com.simplified.app.ui.components.EmojiDialog
import com.simplified.app.ui.components.Field
import com.simplified.app.ui.components.Ic
import com.simplified.app.ui.components.IconBtn
import com.simplified.app.ui.components.Label
import com.simplified.app.ui.components.Muted
import com.simplified.app.ui.components.Page
import com.simplified.app.ui.components.Panel
import com.simplified.app.ui.components.PillButton
import com.simplified.app.ui.components.Segmented
import com.simplified.app.ui.components.SwitchRow
import com.simplified.app.ui.components.Tag
import com.simplified.app.ui.components.TimePickDialog
import com.simplified.app.ui.theme.LocalTones
import com.simplified.app.ui.theme.LocalUi
import com.simplified.core.AppData
import com.simplified.core.CatKind
import com.simplified.core.Dates
import com.simplified.core.Defaults
import com.simplified.core.Freq
import com.simplified.core.HolidayRule
import com.simplified.core.Item
import com.simplified.core.ItemType
import com.simplified.core.Milestone
import com.simplified.core.MonthRule
import com.simplified.core.Recurrence
import com.simplified.core.Repeat
import com.simplified.core.SmartWords
import com.simplified.core.Source
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

private enum class Pick { START_DATE, START_TIME, END_DATE, END_TIME, UNTIL }

@Composable
fun ItemEditor(o: Overlay.EditItem, data: AppData, actions: Actions) {
    val t = LocalTones.current
    val ui = LocalUi.current
    val store = LocalStore.current
    val s = data.settings
    val existing = o.itemId?.let { data.item(it) }
    if (o.itemId != null && existing == null) {
        Page("Item", onBack = { actions.back() }) { Muted("This item is no longer on your calendar.") }
        return
    }
    val initial = remember(o) {
        existing ?: store.newItem(o.date, o.type).copy(
            time = o.time,
            endDate = if (o.multiDay) o.date.plusDays(1) else null,
        )
    }
    var d by remember(o) { mutableStateOf(initial) }
    var multi by remember(o) { mutableStateOf(initial.isMultiDay) }
    var pick by remember { mutableStateOf<Pick?>(null) }
    var dotPick by remember { mutableStateOf<Pair<String, Boolean>?>(null) } // milestone id, isTime
    var emoji by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val dirty = d != initial || multi != initial.isMultiDay

    fun close() { if (dirty) discard = true else actions.back() }

    fun save() {
        val title = d.title.trim()
        if (title.isEmpty()) { problem = "Give it a title first."; return }
        var x = d.copy(title = title)
        if (!multi) x = x.copy(endDate = null)
        if (multi) {
            val end = x.endDate ?: x.date.plusDays(1)
            if (end <= x.date) { problem = "The end needs to be after the start."; return }
            x = x.copy(endDate = end)
        } else if (x.time != null && x.endTime != null && x.endTime!! <= x.time!!) {
            problem = "The end time needs to be after the start."; return
        }
        if (x.time == null && !multi) x = x.copy(endTime = null)
        x = x.copy(milestones = x.milestones.filter { it.label.isNotBlank() || it.time != null })
        x = Recurrence.aligned(x, data.daysOff)
        store.upsertItem(x)
        actions.back()
        if (existing == null) actions.snack("Added to ${Dates.shortDay(x.date)}")
    }

    BackHandler(enabled = dirty) { discard = true }

    Page(
        title = if (existing == null) "New" else "Edit",
        onBack = { close() },
        backIcon = Ic.Close,
        actions = { PillButton("Save", { save() }, modifier = Modifier.padding(end = 2.dp)) },
    ) {
        // ---------- title
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
            Box(
                Modifier.size(52.dp).clip(CircleShape).background(t.surface).border(1.dp, t.line, CircleShape).clickable { emoji = true },
                contentAlignment = Alignment.Center,
            ) {
                if (d.emoji.isEmpty()) Icon(Ic.Emoji, "Sticker", tint = t.ink3) else Text(d.emoji, fontSize = 24.sp)
            }
            Spacer(Modifier.width(12.dp))
            BasicTextField(
                value = d.title,
                onValueChange = { d = d.copy(title = it); problem = null },
                textStyle = TextStyle(color = t.ink, fontSize = 24.sp, fontWeight = FontWeight.Bold, fontFamily = ui.wide),
                cursorBrush = SolidColor(t.accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    Box {
                        if (d.title.isEmpty()) Text(
                            when (d.type) { ItemType.TASK -> "What needs doing?"; ItemType.NOTE -> "Note title"; else -> "What's happening?" },
                            color = t.ink3, fontSize = 24.sp, fontWeight = FontWeight.Bold, fontFamily = ui.wide,
                        )
                        inner()
                    }
                },
            )
        }
        problem?.let { Text(it, color = t.danger, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }
        if (d.source == Source.CLAUDE || d.source == Source.PHONE) {
            Row(Modifier.padding(top = 8.dp)) { Tag(if (d.source == Source.CLAUDE) "Added via Claude" else "Added in the phone calendar", t.accent, t.accentSoft) }
        }
        Spacer(Modifier.height(16.dp))
        Segmented(listOf("Event", "Task", "Note"), d.type.ordinal, { d = d.copy(type = ItemType.entries[it]) })
        if (d.type == ItemType.TASK) {
            Label("Priority", Modifier.padding(top = 18.dp, bottom = 8.dp))
            com.simplified.app.ui.components.PriorityChips(d.priority, { d = d.copy(priority = it) })
        }

        // ---------- category
        Label("Category", Modifier.padding(top = 18.dp, bottom = 8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            data.categories.filter { !it.hidden || it.id == d.category }.forEach { c ->
                Chip(c.name, d.category == c.id, { d = d.copy(category = c.id) }, dot = t.cat(c.color), leading = c.emoji.takeIf { it.isNotEmpty() && d.category == c.id })
            }
        }
        if (data.category(d.category).kind == CatKind.LEAVE) Muted("Leave shows as a light orange tint on each day, weekends included.", Modifier.padding(top = 6.dp))

        // ---------- when
        Label("When", Modifier.padding(top = 20.dp, bottom = 8.dp))
        Panel {
            WhenRow(if (multi) "Starts" else "Date") {
                Chip(Dates.shortDay(d.date) + if (d.date.year != LocalDate.now().year) " ${d.date.year}" else "", true, { pick = Pick.START_DATE })
                Chip(d.time?.let { Dates.time(it, s.use24h) } ?: "Add time", d.time != null, { pick = Pick.START_TIME })
            }
            SwitchRow("Runs over several days", multi, { on ->
                multi = on
                if (on && (d.endDate == null || d.endDate!! <= d.date)) d = d.copy(endDate = d.date.plusDays(1))
            }, subtitle = "Shows as one line across the days")
            AnimatedVisibility(multi) {
                WhenRow("Ends") {
                    Chip(Dates.shortDay(d.endDate ?: d.date.plusDays(1)), true, { pick = Pick.END_DATE })
                    Chip(d.endTime?.let { Dates.time(it, s.use24h) } ?: "Add time", d.endTime != null, { pick = Pick.END_TIME })
                }
            }
            if (!multi && d.time != null) {
                WhenRow("Ends") { Chip(d.endTime?.let { Dates.time(it, s.use24h) } ?: "Add end time", d.endTime != null, { pick = Pick.END_TIME }) }
            }
            if (multi && s.cutLinesToHour) Muted("Times cut the line to the hour, so a trip that starts at noon starts mid-day.", Modifier.padding(top = 4.dp))
        }

        // ---------- repeat
        Label("Repeat", Modifier.padding(top = 20.dp, bottom = 8.dp))
        Panel {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Freq.NONE to "Never", Freq.DAILY to "Daily", Freq.WEEKLY to "Weekly", Freq.MONTHLY to "Monthly", Freq.YEARLY to "Yearly").forEach { (f, label) ->
                    Chip(label, d.repeat.freq == f, { d = d.copy(repeat = if (f == Freq.NONE) Repeat() else d.repeat.copy(freq = f,
                        byDays = if (f == d.repeat.freq) d.repeat.byDays else emptyList(), monthRule = if (f == d.repeat.freq) d.repeat.monthRule else MonthRule.DATE,
                        // a daily repeat can only skip days off: moving it would land on another of its days
                        holiday = if (f == Freq.DAILY && d.repeat.holiday != HolidayRule.KEEP) HolidayRule.SKIP else d.repeat.holiday)) })
                }
            }
            if (d.repeat.isRepeating) {
                if (d.repeat.freq == Freq.WEEKLY) {
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (1..7).forEach { dow ->
                            val days = d.repeat.byDays.ifEmpty { listOf(d.date.dayOfWeek.value) }
                            val on = dow in days
                            Box(
                                Modifier.weight(1f).heightIn(min = 38.dp).clip(RoundedCornerShape(10.dp)).background(if (on) t.ink else t.sunken)
                                    .clickable {
                                        val next = if (on) days - dow else days + dow
                                        d = d.copy(repeat = d.repeat.copy(byDays = next.ifEmpty { listOf(d.date.dayOfWeek.value) }.sorted()))
                                    },
                                contentAlignment = Alignment.Center,
                            ) { Text(Dates.dowNarrow(DayOfWeek.of(dow)), color = if (on) t.bg else t.ink, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
                if (d.repeat.freq == Freq.MONTHLY) MonthRules(d) { d = d.copy(repeat = it) }
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Every", color = t.ink2, fontSize = 14.sp)
                    IconBtn(Ic.Left, "Fewer", { d = d.copy(repeat = d.repeat.copy(interval = (d.repeat.interval - 1).coerceAtLeast(1))) }, size = 36.dp)
                    Text("${d.repeat.interval}", color = t.ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    IconBtn(Ic.Right, "More", { d = d.copy(repeat = d.repeat.copy(interval = (d.repeat.interval + 1).coerceAtMost(99))) }, size = 36.dp)
                    Text(
                        when (d.repeat.freq) { Freq.DAILY -> "day"; Freq.WEEKLY -> "week"; Freq.MONTHLY -> "month"; else -> "year" } + if (d.repeat.interval > 1) "s" else "",
                        color = t.ink2, fontSize = 14.sp, modifier = Modifier.weight(1f),
                    )
                    Chip(d.repeat.until?.let { "Until ${Dates.shortDay(it)}" } ?: "Forever", d.repeat.until != null, { pick = Pick.UNTIL })
                    if (d.repeat.until != null) IconBtn(Ic.Close, "Repeat forever", { d = d.copy(repeat = d.repeat.copy(until = null)) }, size = 36.dp)
                }
                if (!(d.repeat.freq == Freq.MONTHLY && d.repeat.monthRule == MonthRule.WORKDAY)) {
                    Label("On a day off", Modifier.padding(top = 12.dp, bottom = 8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        (listOf(HolidayRule.KEEP to "Keep it", HolidayRule.SKIP to "Skip it") +
                            if (d.repeat.freq == Freq.DAILY) emptyList() else listOf(HolidayRule.BEFORE to "Working day before", HolidayRule.AFTER to "Working day after")).forEach { (h, label) ->
                            Chip(label, d.repeat.holiday == h, { d = d.copy(repeat = d.repeat.copy(holiday = h)) })
                        }
                    }
                }
                Muted(Recurrence.describe(d.repeat, d.date).replaceFirstChar { it.uppercase() }, Modifier.padding(top = 10.dp))
                NextDays(d, data)
            }
        }

        // ---------- reminders
        Label("Remind me", Modifier.padding(top = 20.dp, bottom = 8.dp))
        Panel {
            val options = if (d.time != null) listOf(0, 10, 30, 60, 1440) else listOf(0, 1440, 2880, 10080)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { m ->
                    val on = m in d.reminders
                    val label = if (d.time != null) Dates.minutesLabel(m) else Dates.allDayReminderLabel(m, s.allDayReminderMin, s.use24h)
                    Chip(label, on, { d = d.copy(reminders = if (on) d.reminders - m else (d.reminders + m).sorted()) })
                }
            }
            if (d.reminders.isEmpty()) Muted("No reminder. Simplified only rings when you ask it to.", Modifier.padding(top = 8.dp))
        }

        // ---------- dots
        if (multi) {
            Label("Key moments (dots on the line)", Modifier.padding(top = 20.dp, bottom = 8.dp))
            Panel {
                LinePreview(d, t.cat(data.category(d.category).color))
                d.milestones.forEach { m ->
                    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Chip(Dates.shortDay(m.date), true, { dotPick = m.id to false })
                        Spacer(Modifier.width(6.dp))
                        Chip(m.time?.let { Dates.time(it, s.use24h) } ?: "Time", m.time != null, { dotPick = m.id to true })
                        Spacer(Modifier.width(6.dp))
                        Field(m.label, { v -> d = d.copy(milestones = d.milestones.map { if (it.id == m.id) it.copy(label = v) else it }) }, "e.g. Check-in", Modifier.weight(1f), size = 14)
                        IconBtn(Ic.Close, "Remove", { d = d.copy(milestones = d.milestones.filter { it.id != m.id }) }, size = 36.dp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                PillButton("Add a dot", {
                    val day = d.milestones.lastOrNull()?.date?.plusDays(1)?.takeIf { it <= (d.endDate ?: d.date) } ?: d.date
                    d = d.copy(milestones = d.milestones + Milestone(Defaults.newId(), day, null, ""))
                }, icon = Ic.Add, filled = false)
            }
        }

        // ---------- more
        Label("More", Modifier.padding(top = 20.dp, bottom = 8.dp))
        Panel {
            SwitchRow("Tentative", d.tentative, { d = d.copy(tentative = it) }, subtitle = "Dashed line, italic title")
            Spacer(Modifier.height(8.dp))
            Field(d.notes, { d = d.copy(notes = it) }, "Notes", singleLine = false, minLines = 3, size = 15)
        }
        if (existing != null) {
            Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Duplicate", {
                    val copy = store.duplicate(existing)
                    actions.back()
                    actions.openItem(copy.id, copy.date)
                }, icon = Ic.Copy, filled = false, color = t.ink)
                PillButton("Delete", {
                    val removed = store.deleteItem(existing.id)
                    actions.back()
                    if (removed != null) actions.snack("Deleted ${removed.title}") { store.restoreItem(removed) }
                }, icon = Ic.Delete, filled = false, color = t.danger)
            }
        }
        Spacer(Modifier.height(30.dp))
    }

    when (pick) {
        Pick.START_DATE -> DatePickDialog(d.date, { nd ->
            val shift = Dates.daysBetween(d.date, nd)
            d = d.copy(date = nd, endDate = d.endDate?.plusDays(shift), milestones = d.milestones.map { it.copy(date = it.date.plusDays(shift)) })
        }, { pick = null })
        Pick.END_DATE -> DatePickDialog(d.endDate ?: d.date.plusDays(1), { nd -> d = d.copy(endDate = nd) }, { pick = null })
        Pick.UNTIL -> DatePickDialog(d.repeat.until ?: d.date.plusMonths(3), { nd -> d = d.copy(repeat = d.repeat.copy(until = nd)) }, { pick = null })
        Pick.START_TIME -> TimePickDialog(d.time, s.use24h, { tm -> d = d.copy(time = tm) }, { d = d.copy(time = null, endTime = if (multi) d.endTime else null) }, { pick = null })
        Pick.END_TIME -> TimePickDialog(d.endTime, s.use24h, { tm -> d = d.copy(endTime = tm) }, { d = d.copy(endTime = null) }, { pick = null })
        null -> {}
    }
    val dp = dotPick
    if (dp != null) {
        val id = dp.first
        val m = d.milestones.firstOrNull { it.id == id }
        if (m != null) {
            if (dp.second) {
                TimePickDialog(m.time, s.use24h, { tm -> d = d.copy(milestones = d.milestones.map { if (it.id == id) it.copy(time = tm) else it }) },
                    { d = d.copy(milestones = d.milestones.map { if (it.id == id) it.copy(time = null) else it }) }, { dotPick = null })
            } else {
                DatePickDialog(m.date, { nd -> d = d.copy(milestones = d.milestones.map { if (it.id == id) it.copy(date = nd) else it }) }, { dotPick = null })
            }
        }
    }
    if (emoji) EmojiDialog(d.emoji, { d = d.copy(emoji = it) }, { emoji = false })
    if (discard) ConfirmDialog("Discard changes?", "What you changed here will be lost.", "Discard", { actions.back() }, { discard = false }, danger = true)
}

/** Same date, the 2nd Saturday, the last working day, or the last day. */
@Composable
private fun MonthRules(d: Item, set: (Repeat) -> Unit) {
    val t = LocalTones.current
    val r = d.repeat
    val dow = r.byDays.firstOrNull() ?: d.date.dayOfWeek.value
    // the week of the month the picked date is in; the 5th is offered as "last"
    val week = ((d.date.dayOfMonth - 1) / 7 + 1).let { if (it == 5) -1 else it }
    FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip("On the ${Recurrence.ordinal(d.date.dayOfMonth)}", r.monthRule == MonthRule.DATE, { set(r.copy(monthRule = MonthRule.DATE, nth = 0, byDays = emptyList())) })
        Chip("A weekday", r.monthRule == MonthRule.WEEKDAY, { if (r.monthRule != MonthRule.WEEKDAY) set(r.copy(monthRule = MonthRule.WEEKDAY, nth = week, byDays = listOf(d.date.dayOfWeek.value))) })
        Chip("A working day", r.monthRule == MonthRule.WORKDAY, { if (r.monthRule != MonthRule.WORKDAY) set(r.copy(monthRule = MonthRule.WORKDAY, nth = -1, byDays = emptyList(), holiday = HolidayRule.KEEP)) })
        Chip("The last day", r.monthRule == MonthRule.LAST_DAY, { set(r.copy(monthRule = MonthRule.LAST_DAY, nth = 0, byDays = emptyList())) })
    }
    if (r.monthRule == MonthRule.WEEKDAY || r.monthRule == MonthRule.WORKDAY) {
        FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(1, 2, 3, 4, -1).forEach { n -> Chip(SmartWords.nth(n).replaceFirstChar { it.uppercase() }, r.nth == n, { set(r.copy(nth = n)) }) }
        }
    }
    if (r.monthRule == MonthRule.WEEKDAY) {
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (1..7).forEach { x ->
                Box(
                    Modifier.weight(1f).heightIn(min = 38.dp).clip(RoundedCornerShape(10.dp)).background(if (x == dow) t.ink else t.sunken).clickable { set(r.copy(byDays = listOf(x))) },
                    contentAlignment = Alignment.Center,
                ) { Text(Dates.dowNarrow(DayOfWeek.of(x)), color = if (x == dow) t.bg else t.ink, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

/** The next days it really lands on, so a rule can be checked at a glance. */
@Composable
private fun NextDays(d: Item, data: AppData) {
    val r = d.repeat
    if (r.monthRule == MonthRule.DATE && r.holiday == HolidayRule.KEEP) return
    val from = maxOf(d.date, LocalDate.now())
    val days = remember(d.date, r, data.layers, data.settings.workDays) {
        val x = Recurrence.aligned(d, data.daysOff)
        Recurrence.startDates(x, minOf(from, x.date), from.plusYears(2), data.daysOff).filter { it >= from }.take(4)
    }
    Muted(if (days.isEmpty()) "No days match this in the next two years." else "Next: " + days.joinToString(", ") { Dates.shortDay(it) }, Modifier.padding(top = 4.dp))
    if (r.needsDaysOff) {
        val y = from.year
        Muted(if (y in data.daysOff.officeYears) "Days off are the days outside your work week and your office's $y list." else "Days off are the days outside your work week and the public holidays. Add your office's $y list in More, Layers, and it is used instead.",
            Modifier.padding(top = 4.dp), size = 12)
    }
}

@Composable
private fun WhenRow(label: String, content: @Composable () -> Unit) {
    val t = LocalTones.current
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = t.ink2, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(64.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

/** A small drawing of the line with its dots, so you can see the result while editing. */
@Composable
private fun LinePreview(item: Item, color: androidx.compose.ui.graphics.Color) {
    val t = LocalTones.current
    val end = item.endDate ?: item.date.plusDays(1)
    val days = (Dates.daysBetween(item.date, end) + 1).toInt().coerceIn(2, 31)
    Canvas(Modifier.fillMaxWidth().height(44.dp)) {
        val dw = size.width / days
        for (i in 0 until days) {
            val day = item.date.plusDays(i.toLong())
            if (day.dayOfWeek == DayOfWeek.SATURDAY || day.dayOfWeek == DayOfWeek.SUNDAY) drawRect(t.sunken, Offset(i * dw, 0f), Size(dw, size.height))
            drawLine(t.line, Offset(i * dw, 0f), Offset(i * dw, size.height), 1f)
        }
        val sf = (Dates.dayFraction(item.time) ?: 0f)
        val ef = (Dates.dayFraction(item.endTime)?.takeIf { it > 0f } ?: 1f)
        val left = sf * dw + 2.dp.toPx()
        val right = (days - 1 + ef) * dw - 2.dp.toPx()
        val h = 14.dp.toPx()
        val top = size.height / 2 - h / 2
        val dash = if (item.tentative) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())) else null
        drawRoundRect(color, Offset(left, top), Size((right - left).coerceAtLeast(4f), h), CornerRadius(h / 2), style = Stroke(1.8.dp.toPx(), pathEffect = dash))
        for (m in item.milestones) {
            val idx = Dates.daysBetween(item.date, m.date).toFloat()
            if (idx < 0 || idx > days - 1) continue
            val x = (idx + (Dates.dayFraction(m.time) ?: 0.5f)) * dw
            drawCircle(t.surface, 5.5.dp.toPx(), Offset(x, size.height / 2))
            drawCircle(color, 4.dp.toPx(), Offset(x, size.height / 2))
        }
    }
    Muted("${Dates.shortDay(item.date)}${item.time?.let { " " + Dates.time(it, false) } ?: ""} → ${Dates.shortDay(end)}${item.endTime?.let { " " + Dates.time(it, false) } ?: ""}", Modifier.padding(top = 4.dp), size = 12)
}
