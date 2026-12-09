@file:OptIn(ExperimentalLayoutApi::class)

package com.simplified.app.ui.today

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.simplified.app.ui.Actions
import com.simplified.app.ui.LocalStore
import com.simplified.app.ui.TodayState
import com.simplified.app.ui.calendar.CheckCircle
import com.simplified.app.ui.calendar.EntryRow
import com.simplified.app.ui.calendar.LayerChips
import com.simplified.app.ui.calendar.openRow
import com.simplified.app.ui.calendar.toggleRow
import com.simplified.app.ui.components.Chip
import com.simplified.app.ui.components.Field
import com.simplified.app.ui.components.Ic
import com.simplified.app.ui.components.IconBtn
import com.simplified.app.ui.components.Muted
import com.simplified.app.ui.components.PillButton
import com.simplified.app.ui.components.PriorityChips
import com.simplified.app.ui.components.SectionTitle
import com.simplified.app.ui.components.Tag
import com.simplified.app.ui.components.TimePickDialog
import com.simplified.app.ui.components.Title
import com.simplified.app.ui.components.priorityColor
import com.simplified.app.ui.components.rememberTick
import com.simplified.app.ui.components.softCard
import com.simplified.app.ui.theme.LocalTones
import com.simplified.app.ui.theme.LocalUi
import com.simplified.app.ui.theme.Tones
import com.simplified.core.AgendaRow
import com.simplified.core.AppData
import com.simplified.core.CalendarIndex
import com.simplified.core.Carried
import com.simplified.core.Dates
import com.simplified.core.ItemType
import com.simplified.core.Pebble
import com.simplified.core.Priority
import com.simplified.core.TaskList
import com.simplified.core.Today
import com.simplified.core.UpcomingDay
import java.time.LocalDate
import java.time.LocalTime

/**
 * The home screen: one day at a glance. A card with the day's name, a stack of pebbles (one per
 * category, filled as tasks get done) and the share done; a week strip with progress rings; list
 * progress; the day's schedule with a quick task box; tasks carried over from earlier days; and
 * what's coming in the next week.
 */
@Composable
fun TodayScreen(data: AppData, state: TodayState, today: LocalDate, actions: Actions) {
    val t = LocalTones.current
    val ui = LocalUi.current
    val store = LocalStore.current
    val s = data.settings
    val sel = state.selected
    val weekStart = Dates.weekStartOf(sel, s.weekStart)
    val from = if (weekStart < sel) weekStart else sel
    val to = maxOf(weekStart.plusDays(6), sel.plusDays(7))
    val index = remember(data, from, to) { CalendarIndex(data, from, to) }
    val progress = remember(index, sel) { Today.progress(index, sel) }
    val pebbles = remember(index, sel) { Today.pebbles(index, sel) }
    val carried = remember(data, today, sel) { if (sel == today) Today.carriedOver(data, today) else emptyList() }
    val coming = remember(index, sel) { Today.comingUp(index, sel, 7) }
    val rows = remember(index, sel) { Today.scheduleOrder(index.agendaRows(sel)) }
    val lists = remember(data) { data.lists.filter { it.tasks.isNotEmpty() }.sortedBy { it.doneCount == it.tasks.size } }
    var renaming by remember { mutableStateOf(false) }

    LazyColumn(
        Modifier.fillMaxSize().background(t.bg).testTag("today-screen"),
        contentPadding = PaddingValues(start = ui.pad, end = ui.pad, bottom = 120.dp),
    ) {
        item(key = "head") {
            Row(Modifier.statusBarsPadding().padding(top = 10.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Title(if (sel == today) "Today" else Dates.relativeLabel(sel, today), size = 30)
                    Muted(greeting(today, progress.total, progress.left, sel == today), maxLines = 1)
                }
                if (sel != today) Chip("Back to today", false, { state.selected = today }, Modifier.testTag("today-back"))
                IconBtn(Ic.Calendar, "Show on the calendar", { actions.showOnCalendar(sel) })
            }
        }
        item(key = "hero") { Hero(data, index, sel, progress, pebbles) { renaming = true } }
        item(key = "week") { WeekStrip(index, sel, today, weekStart, s.weekStart) { state.selected = it } }
        if (lists.isNotEmpty()) {
            item(key = "lists") {
                SectionTitle("Lists")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 6.dp)) {
                    items(lists, key = { it.id }) { l -> ListProgressCard(l, data, today) { actions.openList(l.id) } }
                }
            }
        }
        item(key = "schedule") {
            Schedule(data, sel, today, rows, progress.done to progress.total, actions) { text, time, priority ->
                val item = store.newItem(sel, ItemType.TASK).copy(title = text, time = time, priority = priority)
                store.upsertItem(item)
                val rel = Dates.relativeLabel(sel, today)
                val where = if (rel == "Today" || rel == "Tomorrow" || rel == "Yesterday") rel.lowercase() else rel
                actions.snack("Added to $where") { store.deleteItem(item.id) }
            }
        }
        if (carried.isNotEmpty()) {
            item(key = "carried") { CarriedOver(carried, data, today, actions) }
        }
        item(key = "coming") { ComingUp(coming, data, sel, today, actions) }
    }
    if (renaming) {
        val auto = remember(index, sel) { Today.autoName(data, index, sel) }
        DayNameDialog(sel, data.dayNames[sel], auto, onSave = { store.setDayName(sel, it) }, onDismiss = { renaming = false })
    }
}

private fun greeting(today: LocalDate, total: Int, left: Int, isToday: Boolean): String {
    val date = Dates.longDay(today).substringAfter(", ")
    if (!isToday) return "Planning ahead · today is $date"
    val hour = LocalTime.now().hour
    val part = when { hour < 12 -> "Good morning"; hour < 17 -> "Good afternoon"; else -> "Good evening" }
    return when {
        total == 0 -> "$part · $date"
        left == 0 -> "$part · all done for today"
        else -> "$part · $left to go"
    }
}

// ------------------------------------------------------------------ hero

@Composable
private fun Hero(data: AppData, index: CalendarIndex, day: LocalDate, progress: com.simplified.core.Progress, pebbles: List<Pebble>, onRename: () -> Unit) {
    val t = LocalTones.current
    val ui = LocalUi.current
    val info = index.day(day)
    val name = Today.dayName(data, index, day)
    val shape = RoundedCornerShape(ui.corner + 6.dp)
    Column(Modifier.fillMaxWidth().softCard(shape).padding(18.dp).testTag("today-hero")) {
        Text(
            day.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH), color = t.ink, fontFamily = ui.wide,
            fontWeight = FontWeight.ExtraBold, fontSize = 34.sp, lineHeight = 36.sp, maxLines = 1,
        )
        Row(
            Modifier.padding(top = 2.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onRename).padding(vertical = 4.dp).testTag("day-name"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("${day.dayOfMonth} ${Dates.monthShort(day.monthValue)} · ", color = t.ink2, fontSize = 14.5.sp)
            Text(name, color = t.ink2, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(6.dp))
            Icon(Ic.Edit, "Name this day", tint = t.ink3, modifier = Modifier.size(15.dp))
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val shown = pebbles.map { PebbleUi(t.cat(data.category(it.categoryId).color), if (it.progress.total == 0) 1f else it.progress.fraction) }
            PebbleStack(shown.ifEmpty { neutralPebbles(t) }, Modifier.width(118.dp).height(128.dp))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                if (progress.total > 0) {
                    Text("${progress.percent}%", color = t.ink, fontFamily = ui.wide, fontWeight = FontWeight.ExtraBold, fontSize = 44.sp, lineHeight = 46.sp, maxLines = 1)
                    Muted("${progress.done} of ${progress.total} done" + if (progress.left > 0) " · ${progress.left} left" else "", maxLines = 2)
                } else {
                    val plans = info.singles.size + info.spans.size
                    Text(if (plans == 0) "Clear" else "$plans", color = t.ink, fontFamily = ui.wide, fontWeight = FontWeight.ExtraBold, fontSize = 40.sp, lineHeight = 42.sp, maxLines = 1)
                    Muted(if (plans == 0) "Nothing planned" else "plan${if (plans == 1) "" else "s"}, nothing to tick", maxLines = 2)
                }
                Spacer(Modifier.height(10.dp))
                pebbles.forEach { p ->
                    val c = data.category(p.categoryId)
                    Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(t.cat(c.color)))
                        Spacer(Modifier.width(7.dp))
                        Text(c.name, color = t.ink2, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        if (p.progress.total > 0) Text("  ${p.progress.done}/${p.progress.total}", color = t.ink3, fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
        }
        val layers = info.holidays + info.office + info.seasons + info.goals
        if (layers.isNotEmpty() || info.onLeave) LayerChips(layers, info.onLeave) {}
    }
}

private data class PebbleUi(val color: Color, val fill: Float)

private fun neutralPebbles(t: Tones): List<PebbleUi> = List(3) { PebbleUi(t.ink3, 0f) }

/**
 * Stones stacked like a cairn, biggest at the bottom. Each one is a category: the coloured part is
 * what's done, the pale part what's left. Categories with only events are solid.
 */
@Composable
private fun PebbleStack(pebbles: List<PebbleUi>, modifier: Modifier) {
    val t = LocalTones.current
    val animations = LocalUi.current.animations
    val fills = pebbles.mapIndexed { i, p -> animateFloatAsState(p.fill, if (animations) tween(700, delayMillis = 80 * i) else tween(0), label = "pebble$i").value }
    Canvas(modifier.testTag("pebbles")) {
        val n = pebbles.size.coerceIn(1, 4)
        val ratios = listOf(1f, 0.8f, 0.64f, 0.5f)
        val nudges = listOf(0f, -5f, 4f, -2f)
        val pebbleH = (size.height / (n * 0.86f + 0.5f)).coerceAtMost(34.dp.toPx())
        val shadowH = 8.dp.toPx()
        val baseY = size.height - shadowH * 0.6f
        // a soft shadow under the stack
        drawOval(Color.Black.copy(alpha = if (t.dark) 0.35f else 0.10f), topLeft = Offset(size.width * 0.1f, baseY - shadowH * 0.4f), size = Size(size.width * 0.8f, shadowH))
        var bottom = baseY
        for (i in 0 until n) {
            val p = pebbles[i]
            val w = size.width * ratios[i] * 0.94f
            val h = pebbleH * (1f - i * 0.06f)
            val cx = size.width / 2 + nudges[i].dp.toPx()
            val top = bottom - h
            val rect = Rect(cx - w / 2, top, cx + w / 2, bottom)
            val path = Path().apply { addOval(rect) }
            val pale = if (t.dark) lerp(p.color, t.surface, 0.62f) else lerp(p.color, Color.White, 0.64f)
            clipPath(path) {
                drawRect(pale, topLeft = rect.topLeft, size = rect.size)
                if (fills[i] > 0f) drawRect(p.color, topLeft = rect.topLeft, size = Size(rect.width * fills[i], rect.height))
                drawRect(
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.Transparent, Color.Black.copy(alpha = 0.14f)), startY = rect.top, endY = rect.bottom),
                    topLeft = rect.topLeft, size = rect.size,
                )
            }
            // the light edge
            drawOval(Color.White.copy(alpha = if (t.dark) 0.16f else 0.4f), topLeft = Offset(rect.left + w * 0.16f, rect.top + h * 0.12f), size = Size(w * 0.34f, h * 0.2f))
            bottom = top + h * 0.12f
        }
    }
}

// ------------------------------------------------------------------ week strip

@Composable
private fun WeekStrip(index: CalendarIndex, sel: LocalDate, today: LocalDate, weekStart: LocalDate, weekStartDay: Int, onPick: (LocalDate) -> Unit) {
    val t = LocalTones.current
    val end = weekStart.plusDays(6)
    Column(Modifier.padding(top = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Ic.Left, "Previous week", { onPick(sel.minusWeeks(1)) }, size = 40.dp)
            Text(
                "${weekStart.dayOfMonth} ${if (weekStart.month != end.month) Dates.monthShort(weekStart.monthValue) + " " else ""}– ${end.dayOfMonth} ${Dates.monthShort(end.monthValue)}",
                color = t.ink, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
            )
            if (Dates.weekStartOf(today, weekStartDay) != weekStart) Chip("This week", false, { onPick(today) })
            IconBtn(Ic.Right, "Next week", { onPick(sel.plusWeeks(1)) }, size = 40.dp)
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (0..6).forEach { i ->
                val d = weekStart.plusDays(i.toLong())
                DayTile(d, index, d == sel, d == today, Modifier.weight(1f)) { onPick(d) }
            }
        }
    }
}

@Composable
private fun DayTile(d: LocalDate, index: CalendarIndex, selected: Boolean, isToday: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val t = LocalTones.current
    val ui = LocalUi.current
    val tick = rememberTick()
    val info = index.day(d)
    val p = Today.progress(index, d)
    val shape = RoundedCornerShape(ui.cornerSm + 4.dp)
    val bg = when { selected -> t.ink; info.onLeave -> t.leave; else -> t.surface }
    val fg = if (selected) t.bg else t.ink
    val sweep by animateFloatAsState(p.fraction, tween(500), label = "ring")
    Column(
        modifier.heightIn(min = 74.dp)
            .then(if (selected) Modifier.clip(shape).background(bg) else Modifier.softCard(shape, bg))
            .clickable { tick(); onClick() }
            .padding(vertical = 8.dp)
            .testTag("day-" + d),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(Dates.dowShort(d.dayOfWeek), color = if (selected) t.bg.copy(alpha = 0.75f) else t.ink2, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
            val track = if (selected) t.bg.copy(alpha = 0.25f) else t.line
            val arc = if (selected) t.bg else if (p.total > 0 && p.left == 0) t.success else t.accent
            Canvas(Modifier.size(34.dp)) {
                val stroke = 3.dp.toPx()
                val o = Offset(stroke / 2, stroke / 2)
                val sz = Size(size.width - stroke, size.height - stroke)
                drawArc(track, 0f, 360f, false, o, sz, style = Stroke(stroke))
                if (p.total > 0 && sweep > 0f) drawArc(arc, -90f, 360f * sweep, false, o, sz, style = Stroke(stroke, cap = StrokeCap.Round))
            }
            Text(
                d.dayOfMonth.toString(), fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, fontFamily = ui.wide,
                color = when { selected -> fg; info.isHoliday -> t.holidayInk; else -> fg },
            )
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.size(5.dp).clip(CircleShape).background(if (isToday && !selected) t.accent else Color.Transparent))
    }
}

// ------------------------------------------------------------------ lists

@Composable
private fun ListProgressCard(l: TaskList, data: AppData, today: LocalDate, onClick: () -> Unit) {
    val t = LocalTones.current
    val ui = LocalUi.current
    val c = t.cat(data.category(l.category).color)
    val total = l.tasks.size
    val done = l.doneCount
    val pct = if (total == 0) 0 else 100 * done / total
    val open = l.tasks.filter { !it.done }.sortedWith(compareBy({ it.due == null }, { it.due }, { -it.priority.ordinal })).take(3)
    Column(
        Modifier.width(236.dp).softCard(RoundedCornerShape(ui.corner)).clickable(onClick = onClick).padding(14.dp).testTag("list-card-" + l.id),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (l.emoji.isNotEmpty()) { Text(l.emoji, fontSize = 16.sp); Spacer(Modifier.width(6.dp)) }
            Text(l.title, color = t.ink, fontWeight = FontWeight.Bold, fontSize = 15.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text("$pct%", color = t.ink, fontFamily = ui.wide, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
        }
        Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(t.sunken)) {
            Box(Modifier.fillMaxWidth(if (total == 0) 0f else done / total.toFloat()).height(6.dp).clip(RoundedCornerShape(50)).background(c))
        }
        Muted("$done of $total done", Modifier.padding(top = 6.dp), size = 12)
        Spacer(Modifier.height(4.dp))
        if (open.isEmpty()) Muted("All done 🎉", size = 13)
        open.forEach { task ->
            Row(Modifier.padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(priorityColor(task.priority) ?: t.ink3))
                Spacer(Modifier.width(8.dp))
                Text(task.text, color = t.ink, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                task.due?.let { due ->
                    val late = due.isBefore(today)
                    val rel = Dates.relativeLabel(due, today)
                    val label = if (rel == "Today" || rel == "Tomorrow" || rel == "Yesterday") rel else "${due.dayOfMonth} ${Dates.monthShort(due.monthValue)}"
                    Text(" $label", color = if (late) t.danger else t.ink3, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
        Text("Open →", color = t.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
    }
}

// ------------------------------------------------------------------ schedule

@Composable
private fun Schedule(
    data: AppData,
    day: LocalDate,
    today: LocalDate,
    rows: List<AgendaRow>,
    tasks: Pair<Int, Int>,
    actions: Actions,
    onAddTask: (String, LocalTime?, Priority) -> Unit,
) {
    val t = LocalTones.current
    val ui = LocalUi.current
    val weekday = day.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)
    Column(Modifier.padding(top = 14.dp).fillMaxWidth().softCard(RoundedCornerShape(ui.corner)).padding(16.dp).testTag("today-schedule")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (day == today) "Today's schedule" else "$weekday schedule", color = t.ink, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
            if (tasks.second > 0) Text("${tasks.first}/${tasks.second}", color = t.ink3, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(8.dp))
            IconBtn(Ic.Add, "Add a plan on this day", { actions.newItem(day) }, size = 36.dp, tint = t.bg, background = t.ink)
        }
        QuickTask(day, data, onAddTask)
        if (rows.isEmpty()) {
            Muted("Nothing on this day yet. Type a task above, or tap + for an event.", Modifier.padding(top = 12.dp))
        } else {
            Spacer(Modifier.height(6.dp))
            rows.forEach { r -> EntryRow(r, data, onOpen = { openRow(r, actions) }, onToggle = { toggleRow(r, actions) }) }
        }
    }
}

/** A task box with a time and a priority, like a planner's "add a task" line. */
@Composable
private fun QuickTask(day: LocalDate, data: AppData, onAdd: (String, LocalTime?, Priority) -> Unit) {
    val t = LocalTones.current
    val ui = LocalUi.current
    var text by remember(day) { mutableStateOf("") }
    var time by remember(day) { mutableStateOf<LocalTime?>(null) }
    var priority by remember(day) { mutableStateOf(Priority.NONE) }
    var pickTime by remember { mutableStateOf(false) }
    val open = text.isNotBlank() || time != null || priority != Priority.NONE
    fun submit() {
        if (text.isBlank()) return
        onAdd(text.trim(), time, priority)
        text = ""; time = null; priority = Priority.NONE
    }
    Column(Modifier.padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                value = text, onValueChange = { text = it }, singleLine = true,
                textStyle = TextStyle(color = t.ink, fontSize = 15.sp, fontFamily = ui.body),
                cursorBrush = SolidColor(t.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, capitalization = KeyboardCapitalization.Sentences),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.weight(1f).testTag("quick-task"),
                decorationBox = { inner ->
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(ui.cornerSm)).background(t.sunken).padding(horizontal = 14.dp, vertical = 12.dp)) {
                        if (text.isEmpty()) Text("Add a task", color = t.ink3, fontSize = 15.sp)
                        inner()
                    }
                },
            )
            Spacer(Modifier.width(8.dp))
            Chip(time?.let { Dates.time(it, data.settings.use24h) } ?: "Time", time != null, { pickTime = true }, Modifier.testTag("quick-time"))
        }
        AnimatedVisibility(open) {
            Column {
                PriorityChips(priority, { priority = it }, Modifier.padding(top = 10.dp))
                PillButton("Add task", { submit() }, Modifier.fillMaxWidth().padding(top = 10.dp).testTag("quick-add"), icon = Ic.Add, enabled = text.isNotBlank())
            }
        }
    }
    if (pickTime) TimePickDialog(time, data.settings.use24h, { time = it }, { time = null }, { pickTime = false })
}

// ------------------------------------------------------------------ carried over

@Composable
private fun CarriedOver(carried: List<Carried>, data: AppData, today: LocalDate, actions: Actions) {
    val t = LocalTones.current
    val ui = LocalUi.current
    val store = LocalStore.current
    var showAll by remember { mutableStateOf(false) }
    Column(Modifier.padding(top = 14.dp).fillMaxWidth().softCard(RoundedCornerShape(ui.corner)).padding(16.dp).testTag("today-carried")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Carried over", color = t.ink, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Spacer(Modifier.width(8.dp))
            Tag("${carried.size}", t.danger, t.holiday)
            Spacer(Modifier.weight(1f))
            Text(
                "Move all to today", color = t.accent, fontWeight = FontWeight.Bold, fontSize = 13.5.sp,
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable {
                    val before = store.moveCarriedToToday(today)
                    actions.snack("Moved ${carried.size} to today") { store.restoreItemsAndLists(before) }
                }.padding(horizontal = 8.dp, vertical = 8.dp).testTag("move-all"),
            )
        }
        Muted("Unfinished from earlier days", size = 13)
        Spacer(Modifier.height(4.dp))
        (if (showAll) carried else carried.take(5)).forEach { c -> CarriedRow(c, data, today, actions) }
        if (carried.size > 5 && !showAll) {
            Text("Show ${carried.size - 5} more", color = t.ink2, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp,
                modifier = Modifier.padding(top = 6.dp).clip(RoundedCornerShape(50)).clickable { showAll = true }.padding(8.dp))
        }
    }
}

@Composable
private fun CarriedRow(c: Carried, data: AppData, today: LocalDate, actions: Actions) {
    val t = LocalTones.current
    val store = LocalStore.current
    val tick = rememberTick()
    val (color, sub) = when (c) {
        is Carried.ItemTask -> t.cat(data.category(c.item.category).color) to data.category(c.item.category).name
        is Carried.ListItem -> t.cat(data.category(c.list.category).color) to c.list.title
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable {
            when (c) {
                is Carried.ItemTask -> actions.openItem(c.item.id, c.item.date)
                is Carried.ListItem -> actions.openList(c.list.id)
            }
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CheckCircle(false, color) {
            tick()
            when (c) {
                is Carried.ItemTask -> actions.toggleItem(c.item.id, c.item.date)
                is Carried.ListItem -> actions.toggleTask(c.list.id, c.task.id)
            }
        }
        val pc = priorityColor(c.priority)
        if (pc != null) { Box(Modifier.size(8.dp).clip(CircleShape).background(pc)); Spacer(Modifier.width(8.dp)) }
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(c.title, color = t.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Muted("from ${Dates.relativeLabel(c.from, today)} · $sub", size = 12, maxLines = 1)
        }
        IconBtn(Ic.Forward, "Move to today", {
            when (c) {
                is Carried.ItemTask -> {
                    val item = c.item
                    val shift = Dates.daysBetween(item.date, today)
                    store.upsertItem(item.copy(date = today, endDate = item.endDate?.plusDays(shift), milestones = item.milestones.map { m -> m.copy(date = m.date.plusDays(shift)) }))
                    actions.snack("Moved to today") { store.upsertItem(item) }
                }
                is Carried.ListItem -> {
                    store.upsertTask(c.list.id, c.task.copy(due = today))
                    actions.snack("Moved to today") { store.upsertTask(c.list.id, c.task) }
                }
            }
        }, size = 40.dp, tint = t.ink2)
    }
}

// ------------------------------------------------------------------ coming up

@Composable
private fun ComingUp(days: List<UpcomingDay>, data: AppData, sel: LocalDate, today: LocalDate, actions: Actions) {
    val t = LocalTones.current
    val ui = LocalUi.current
    Column(Modifier.padding(top = 14.dp).fillMaxWidth().softCard(RoundedCornerShape(ui.corner)).padding(16.dp).testTag("today-coming")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Coming up", color = t.ink, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
            Text("Next 7 days", color = t.ink3, fontSize = 13.sp)
        }
        if (days.isEmpty()) Muted("Nothing in the next 7 days.", Modifier.padding(top = 10.dp))
        var shown = 0
        days.forEach { day ->
            if (shown >= 14) return@forEach
            FlowRow(Modifier.padding(top = 12.dp, bottom = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(Dates.relativeLabel(day.date, today), color = t.ink, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                if (day.onLeave) Tag("On leave", t.leaveInk, t.leave)
                day.marks.forEach { Tag(it, t.holidayInk, t.holiday) }
            }
            day.rows.take(4).forEach { r -> CompactRow(r, data, day.date, actions); shown++ }
            if (day.rows.size > 4) Muted("+${day.rows.size - 4} more", Modifier.padding(start = 64.dp, top = 2.dp), size = 12)
        }
        Text(
            "Open the calendar →", color = t.accent, fontWeight = FontWeight.Bold, fontSize = 13.5.sp,
            modifier = Modifier.padding(top = 10.dp).clip(RoundedCornerShape(50)).clickable { actions.showOnCalendar(sel.plusDays(1)) }.padding(vertical = 6.dp),
        )
    }
}

@Composable
private fun CompactRow(r: AgendaRow, data: AppData, day: LocalDate, actions: Actions) {
    val t = LocalTones.current
    val s = data.settings
    val (title, color, time, priority) = when (r) {
        is AgendaRow.Entry -> {
            val item = r.occ.item
            val ms = r.milestonesToday?.joinToString(", ") { m -> m.label }
            Quad(if (ms != null) "${item.title} · $ms" else item.title, t.cat(data.category(item.category).color), r.shownTime(), item.priority)
        }
        is AgendaRow.Task -> Quad(r.due.task.text, t.cat(data.category(r.due.list.category).color), r.due.task.dueTime, r.due.task.priority)
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { openRow(r, actions) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            time?.let { Dates.time(it, s.use24h) } ?: if (r is AgendaRow.Task) "Due" else "All day",
            color = t.ink2, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.width(64.dp),
        )
        Box(Modifier.width(3.dp).height(18.dp).clip(RoundedCornerShape(2.dp)).background(color))
        Spacer(Modifier.width(9.dp))
        val pc = priorityColor(priority)
        if (pc != null) { Box(Modifier.size(7.dp).clip(CircleShape).background(pc)); Spacer(Modifier.width(7.dp)) }
        Text(title, color = t.ink, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    }
}

private data class Quad(val title: String, val color: Color, val time: LocalTime?, val priority: Priority)

// ------------------------------------------------------------------ naming a day

@Composable
private fun DayNameDialog(day: LocalDate, current: String?, auto: String, onSave: (String?) -> Unit, onDismiss: () -> Unit) {
    val t = LocalTones.current
    var name by remember { mutableStateOf(current ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onSave(name); onDismiss() }) { Text("Save", fontWeight = FontWeight.Bold) } },
        dismissButton = {
            Row {
                if (current != null) TextButton(onClick = { onSave(null); onDismiss() }) { Text("Use automatic") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
        title = { Text("Name ${Dates.shortDay(day)}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Field(name, { name = it.take(40) }, auto, Modifier.testTag("day-name-field"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Today.suggestedNames.forEach { s -> Chip(s, name == s, { name = s }) }
                }
                Text("Empty uses the automatic name: $auto", color = t.ink2, fontSize = 12.5.sp)
            }
        },
    )
}
