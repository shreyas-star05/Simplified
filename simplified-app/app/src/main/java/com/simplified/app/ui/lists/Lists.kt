@file:OptIn(ExperimentalLayoutApi::class)

package com.simplified.app.ui.lists

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.simplified.app.ui.Actions
import com.simplified.app.ui.LocalStore
import com.simplified.app.ui.calendar.CheckCircle
import com.simplified.app.ui.components.Chip
import com.simplified.app.ui.components.DatePickDialog
import com.simplified.app.ui.components.EmojiDialog
import com.simplified.app.ui.components.EmptyNote
import com.simplified.app.ui.components.Field
import com.simplified.app.ui.components.Ic
import com.simplified.app.ui.components.IconBtn
import com.simplified.app.ui.components.Label
import com.simplified.app.ui.components.Muted
import com.simplified.app.ui.components.Page
import com.simplified.app.ui.components.PillButton
import com.simplified.app.ui.components.PriorityChips
import com.simplified.app.ui.components.priorityColor
import com.simplified.app.ui.components.SwitchRow
import com.simplified.app.ui.components.Tag
import com.simplified.app.ui.components.TimePickDialog
import com.simplified.app.ui.components.Title
import com.simplified.app.ui.components.rememberTick
import com.simplified.app.ui.components.softCard
import com.simplified.app.ui.theme.LocalTones
import com.simplified.app.ui.theme.LocalUi
import com.simplified.core.AppData
import com.simplified.core.Dates
import com.simplified.core.Defaults
import com.simplified.core.ListTask
import com.simplified.core.TaskList
import java.time.LocalDate

@Composable
fun ListsScreen(data: AppData, today: LocalDate, actions: Actions) {
    val t = LocalTones.current
    val ui = LocalUi.current
    LazyColumn(Modifier.fillMaxSize().background(t.bg), contentPadding = PaddingValues(start = ui.pad, end = ui.pad, bottom = 120.dp)) {
        item {
            Row(Modifier.statusBarsPadding().padding(top = 10.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Title("Lists", size = 30)
                    val open = data.lists.sumOf { l -> l.tasks.count { !it.done } }
                    Muted(if (data.lists.isEmpty()) "Checklists for trips, projects and errands" else "$open open across ${data.lists.size} list${if (data.lists.size == 1) "" else "s"}")
                }
                IconBtn(Ic.Add, "New list", { actions.newList() }, background = t.surface)
            }
        }
        if (data.lists.isEmpty()) {
            item {
                EmptyNote("No lists yet", "Make one for a trip, a project or an errand run. Tasks with due dates show on the calendar and the timeline.")
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { PillButton("New list", { actions.newList() }, icon = Ic.Add) }
            }
        }
        items(data.lists, key = { it.id }) { l -> ListCard(l, data, today) { actions.openList(l.id) } }
    }
}

@Composable
private fun ListCard(l: TaskList, data: AppData, today: LocalDate, onClick: () -> Unit) {
    val t = LocalTones.current
    val ui = LocalUi.current
    val c = t.cat(data.category(l.category).color)
    val total = l.tasks.size
    val done = l.doneCount
    val next = l.tasks.filter { !it.done && it.due != null }.minByOrNull { it.due!! }
    val overdue = l.tasks.count { !it.done && it.due?.isBefore(today) == true }
    Row(
        Modifier.padding(bottom = 10.dp).fillMaxWidth().softCard(RoundedCornerShape(ui.corner))
            .clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(52.dp)) {
                val stroke = 5.dp.toPx()
                drawArc(t.sunken, 0f, 360f, false, Offset(stroke / 2, stroke / 2), Size(size.width - stroke, size.height - stroke), style = Stroke(stroke))
                if (total > 0) drawArc(c, -90f, 360f * done / total, false, Offset(stroke / 2, stroke / 2), Size(size.width - stroke, size.height - stroke), style = Stroke(stroke, cap = StrokeCap.Round))
            }
            Text(l.emoji.ifEmpty { "${if (total == 0) 0 else 100 * done / total}%" }, fontSize = if (l.emoji.isEmpty()) 11.sp else 20.sp, fontWeight = FontWeight.Bold, color = t.ink)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(l.title, color = t.ink, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Muted("$done of $total done" + (next?.let { " · next: ${it.text} (${Dates.relativeLabel(it.due!!, today)})" } ?: ""), maxLines = 2)
        }
        if (overdue > 0) Tag("$overdue overdue", t.danger, t.holiday)
    }
}

@Composable
fun ListDetail(listId: String, data: AppData, today: LocalDate, actions: Actions) {
    val t = LocalTones.current
    val store = LocalStore.current
    val l = data.list(listId)
    if (l == null) {
        Page("List", onBack = { actions.back() }) { Muted("This list was deleted.") }
        return
    }
    var editTask by remember { mutableStateOf<ListTask?>(null) }
    var editList by remember { mutableStateOf(false) }
    var newSection by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val c = t.cat(data.category(l.category).color)
    Page(
        title = (if (l.emoji.isNotEmpty()) l.emoji + "  " else "") + l.title,
        onBack = { actions.back() },
        actions = {
            Box {
                IconBtn(Ic.Menu, "List options", { menu = true })
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Edit list") }, onClick = { menu = false; editList = true })
                    DropdownMenuItem(text = { Text("New section") }, onClick = { menu = false; newSection = true })
                    DropdownMenuItem(text = { Text("Clear done tasks") }, onClick = {
                        menu = false
                        val before = l
                        store.upsertList(l.copy(tasks = l.tasks.filter { !it.done }))
                        actions.snack("Cleared done tasks") { store.upsertList(before) }
                    })
                    DropdownMenuItem(text = { Text("Delete list", color = t.danger) }, onClick = {
                        menu = false
                        val removed = store.deleteList(l.id)
                        actions.back()
                        if (removed != null) actions.snack("Deleted ${removed.title}") { store.restoreList(removed) }
                    })
                }
            }
        },
    ) {
        val total = l.tasks.size
        Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(50)).background(t.sunken)) {
                Box(Modifier.fillMaxWidth(if (total == 0) 0f else l.doneCount / total.toFloat()).height(8.dp).clip(RoundedCornerShape(50)).background(c))
            }
            Spacer(Modifier.width(10.dp))
            Text("${l.doneCount}/$total", color = t.ink2, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
        l.orderedSections().forEach { sec ->
            val tasks = l.tasks.filter { it.section == sec }
            Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Label(sec.ifEmpty { "Tasks" }, Modifier.weight(1f))
                Text("${tasks.count { it.done }}/${tasks.size}", color = t.ink3, fontSize = 12.sp)
            }
            tasks.forEach { task -> TaskRow(task, l, today, c, { store.toggleTask(l.id, task.id) }, { editTask = task }) }
            QuickAdd("Add to ${sec.ifEmpty { "tasks" }}") { text -> store.upsertTask(l.id, ListTask(Defaults.newId(), text, sec)) }
        }
        if (l.orderedSections().isEmpty()) {
            Spacer(Modifier.height(12.dp))
            QuickAdd("Add a task") { text -> store.upsertTask(l.id, ListTask(Defaults.newId(), text)) }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton("New section", { newSection = true }, icon = Ic.Add, filled = false)
        }
        Spacer(Modifier.height(18.dp))
        SwitchRow("Show dated tasks on the calendar", l.showOnCalendar, { store.upsertList(l.copy(showOnCalendar = it)) }, subtitle = "Also shows this list on the timeline")
    }
    editTask?.let { task -> TaskDialog(task, l, data, onDismiss = { editTask = null }) }
    if (editList) ListDialog(l, data, onDismiss = { editList = false }) { store.upsertList(it) }
    if (newSection) NameDialog("New section", "e.g. Bookings", "") { name -> if (name.isNotBlank()) store.upsertList(l.copy(sections = l.sections + name.trim())); newSection = false }
}

@Composable
private fun TaskRow(task: ListTask, l: TaskList, today: LocalDate, color: androidx.compose.ui.graphics.Color, onToggle: () -> Unit, onOpen: () -> Unit) {
    val t = LocalTones.current
    val tick = rememberTick()
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onOpen).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        CheckCircle(task.done, color) { tick(); onToggle() }
        val pc = if (task.done) null else priorityColor(task.priority)
        if (pc != null) { Box(Modifier.size(8.dp).clip(CircleShape).background(pc)); Spacer(Modifier.width(8.dp)) }
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(task.text, color = if (task.done) t.ink3 else t.ink, fontSize = 15.5.sp, fontWeight = FontWeight.Medium,
                textDecoration = if (task.done) TextDecoration.LineThrough else null)
            val bits = ArrayList<String>()
            if (task.notes.isNotBlank()) bits += task.notes.lines().first()
            if (bits.isNotEmpty()) Muted(bits.joinToString(" · "), maxLines = 1, size = 12)
        }
        if (task.remind) Text("🔔", fontSize = 12.sp, modifier = Modifier.padding(end = 6.dp))
        task.due?.let { due ->
            val late = !task.done && due.isBefore(today)
            Tag(Dates.relativeLabel(due, today), if (late) t.danger else t.ink2, if (late) t.holiday else t.sunken)
        }
    }
}

@Composable
private fun QuickAdd(placeholder: String, onAdd: (String) -> Unit) {
    val t = LocalTones.current
    var text by remember { mutableStateOf("") }
    Row(Modifier.fillMaxWidth().padding(start = 10.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("+", color = t.ink3, fontSize = 20.sp, modifier = Modifier.padding(end = 12.dp, start = 4.dp))
        BasicTextField(
            value = text, onValueChange = { text = it }, singleLine = true,
            textStyle = TextStyle(color = t.ink, fontSize = 15.sp),
            cursorBrush = SolidColor(t.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, capitalization = KeyboardCapitalization.Sentences),
            keyboardActions = KeyboardActions(onDone = { if (text.isNotBlank()) { onAdd(text.trim()); text = "" } }),
            modifier = Modifier.weight(1f).heightIn(min = 40.dp).padding(vertical = 10.dp),
            decorationBox = { inner -> Box { if (text.isEmpty()) Text(placeholder, color = t.ink3, fontSize = 15.sp); inner() } },
        )
        if (text.isNotBlank()) TextButton(onClick = { onAdd(text.trim()); text = "" }) { Text("Add") }
    }
}

@Composable
fun TaskDialog(task: ListTask, l: TaskList, data: AppData, onDismiss: () -> Unit) {
    val t = LocalTones.current
    val store = LocalStore.current
    var text by remember { mutableStateOf(task.text) }
    var section by remember { mutableStateOf(task.section) }
    var due by remember { mutableStateOf(task.due) }
    var dueTime by remember { mutableStateOf(task.dueTime) }
    var notes by remember { mutableStateOf(task.notes) }
    var remind by remember { mutableStateOf(task.remind) }
    var priority by remember { mutableStateOf(task.priority) }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                if (text.isNotBlank()) store.upsertTask(l.id, task.copy(text = text.trim(), section = section.trim(), due = due, dueTime = if (due == null) null else dueTime, notes = notes, remind = remind && due != null, priority = priority))
                onDismiss()
            }) { Text("Save", fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = { store.deleteTask(l.id, task.id); onDismiss() }) { Text("Delete", color = t.danger) }
        },
        title = { Text("Task") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Field(text, { text = it }, "What needs doing", singleLine = false)
                if (l.orderedSections().any { it.isNotEmpty() }) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Chip("No section", section.isEmpty(), { section = "" })
                        l.orderedSections().filter { it.isNotEmpty() }.forEach { s -> Chip(s, section == s, { section = s }) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Chip(due?.let { "Due ${Dates.shortDay(it)}" } ?: "Add due date", due != null, { pickDate = true })
                    if (due != null) Chip(dueTime?.let { Dates.time(it, data.settings.use24h) } ?: "Time", dueTime != null, { pickTime = true })
                    if (due != null) IconBtn(Ic.Close, "Remove date", { due = null; dueTime = null; remind = false }, size = 36.dp)
                }
                Label("Priority")
                PriorityChips(priority, { priority = it })
                if (due != null) SwitchRow("Remind me", remind, { remind = it }, subtitle = if (dueTime == null) "On the day at the all-day reminder time" else "At the due time")
                Field(notes, { notes = it }, "Notes", singleLine = false, size = 14)
            }
        },
    )
    if (pickDate) DatePickDialog(due ?: LocalDate.now(), { due = it }, { pickDate = false })
    if (pickTime) TimePickDialog(dueTime, data.settings.use24h, { dueTime = it }, { dueTime = null }, { pickTime = false })
}

@Composable
fun ListDialog(l: TaskList?, data: AppData, onDismiss: () -> Unit, onSave: (TaskList) -> Unit) {
    val t = LocalTones.current
    var title by remember { mutableStateOf(l?.title ?: "") }
    var cat by remember { mutableStateOf(l?.category ?: data.settings.defaultCategory) }
    var emoji by remember { mutableStateOf(l?.emoji ?: "") }
    var pickEmoji by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                if (title.isNotBlank()) {
                    onSave((l ?: TaskList(Defaults.newId(), title.trim())).copy(title = title.trim(), category = cat, emoji = emoji))
                    onDismiss()
                }
            }) { Text(if (l == null) "Create" else "Save", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text(if (l == null) "New list" else "Edit list") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).clip(CircleShape).background(t.sunken).clickable { pickEmoji = true }, contentAlignment = Alignment.Center) {
                        if (emoji.isEmpty()) androidx.compose.material3.Icon(Ic.Emoji, "Sticker", tint = t.ink2) else Text(emoji, fontSize = 22.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                    Field(title, { title = it }, "e.g. December tasks", Modifier.weight(1f))
                }
                Label("Colour")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    data.categories.forEach { c -> Chip(c.name, cat == c.id, { cat = c.id }, dot = t.cat(c.color)) }
                }
            }
        },
    )
    if (pickEmoji) EmojiDialog(emoji, { emoji = it }, { pickEmoji = false })
}

@Composable
fun NameDialog(title: String, placeholder: String, initial: String, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = { onDone("") },
        confirmButton = { TextButton(onClick = { onDone(name) }) { Text("Save", fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = { onDone("") }) { Text("Cancel") } },
        title = { Text(title) },
        text = { Field(name, { name = it }, placeholder) },
    )
}
