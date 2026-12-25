@file:OptIn(ExperimentalLayoutApi::class)

package com.simplified.app.ui.speak

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.simplified.app.speech.TaskMic
import com.simplified.app.ui.Actions
import com.simplified.app.ui.LocalStore
import com.simplified.app.ui.Overlay
import com.simplified.app.ui.calendar.CheckCircle
import com.simplified.app.ui.components.Chip
import com.simplified.app.ui.components.DatePickDialog
import com.simplified.app.ui.components.Field
import com.simplified.app.ui.components.Ic
import com.simplified.app.ui.components.IconBtn
import com.simplified.app.ui.components.Muted
import com.simplified.app.ui.components.Page
import com.simplified.app.ui.components.PillButton
import com.simplified.app.ui.components.PriorityChips
import com.simplified.app.ui.components.Tag
import com.simplified.app.ui.components.TimePickDialog
import com.simplified.app.ui.components.priorityColor
import com.simplified.app.ui.components.priorityName
import com.simplified.app.ui.components.rememberThud
import com.simplified.app.ui.components.rememberTick
import com.simplified.app.ui.components.softCard
import com.simplified.app.ui.theme.LocalTones
import com.simplified.app.ui.theme.LocalUi
import com.simplified.core.AppData
import com.simplified.core.Dates
import com.simplified.core.ItemType
import com.simplified.core.Priority
import com.simplified.core.Recurrence
import com.simplified.core.Repeat
import com.simplified.core.Speech
import com.simplified.core.SpokenTask
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** Tests switch this off so the phone's mic question doesn't cover the screen. */
object SpeakOptions { var askForMic = true }

private class Draft(val key: Int, task: SpokenTask, on: Boolean) {
    var task by mutableStateOf(task)
    var on by mutableStateOf(on)
    var open by mutableStateOf(false)
}

private enum class Phase { LISTEN, TYPE, CHECK }

/**
 * Say everything in one go: the words appear as you speak, Done tidies them into separate tasks, and nothing is
 * saved until Add is tapped. Typing works the same way.
 */
@Composable
fun SpeakScreen(o: Overlay.Speak, data: AppData, today: LocalDate, actions: Actions) {
    val ctx = LocalContext.current
    val store = LocalStore.current
    val view = LocalView.current
    val thud = rememberThud()
    val mic = remember { TaskMic(ctx) }
    val drafts = remember { mutableStateListOf<Draft>() }
    var counter by remember { mutableStateOf(0) }
    var phase by remember { mutableStateOf(if (o.text.isBlank()) Phase.LISTEN else Phase.CHECK) }
    var heard by remember { mutableStateOf("") }
    var typed by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }

    fun tidy(text: String, replace: Boolean = false) {
        val clean = text.trim()
        val found = Speech.parse(clean, LocalDateTime.now(), data, o.day)
        if (found.isEmpty()) {
            note = if (clean.isEmpty()) "I didn't hear anything. Tap the mic to try again." else "I couldn't find a task in that. Try again, or type it."
            phase = if (drafts.isNotEmpty()) Phase.CHECK else if (phase == Phase.TYPE) Phase.TYPE else Phase.LISTEN
            return
        }
        note = null
        if (replace) drafts.clear()
        heard = if (replace || heard.isBlank()) clean else heard + "\n" + clean
        found.forEach { drafts += Draft(counter++, it, on = !Speech.alreadyThere(data, it)) }
        phase = Phase.CHECK
    }

    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) { mic.start() } else { note = TaskMic.NEEDS_MIC }
    }
    fun listen() {
        note = null
        phase = Phase.LISTEN
        when {
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> mic.start()
            SpeakOptions.askForMic -> ask.launch(Manifest.permission.RECORD_AUDIO)
            else -> { note = TaskMic.NEEDS_MIC }
        }
    }
    fun done() { mic.finish { tidy(it) } }

    LaunchedEffect(Unit) {
        if (o.text.isBlank()) listen() else tidy(o.text)
    }
    DisposableEffect(mic.listening) {
        view.keepScreenOn = mic.listening
        onDispose { view.keepScreenOn = false }
    }
    DisposableEffect(Unit) { onDispose { mic.cancel() } }
    // Leaving the app ends the listening and keeps what was said.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (mic.listening) done() }
    BackHandler(enabled = phase != Phase.CHECK && drafts.isNotEmpty()) { mic.cancel(); phase = Phase.CHECK }

    Page(
        when (phase) { Phase.LISTEN -> "Speak your tasks"; Phase.TYPE -> "Type your tasks"; Phase.CHECK -> "Check and add" },
        onBack = { if (phase != Phase.CHECK && drafts.isNotEmpty()) { mic.cancel(); phase = Phase.CHECK } else actions.back() },
        modifier = Modifier.imePadding().testTag("speak"),
        backIcon = Ic.Close, scroll = false,
        actions = {
            if (phase == Phase.CHECK) {
                IconBtn(Ic.Keyboard, "Type more", { typed = ""; note = null; phase = Phase.TYPE })
                IconBtn(Ic.Mic, "Speak more", { listen() }, Modifier.testTag("speak-more"))
            }
        },
    ) {
        when (phase) {
            Phase.LISTEN -> Listening(mic, mic.problem ?: note, Modifier.weight(1f),
                onStart = { listen() }, onDone = { done() },
                onType = { val sofar = mic.words; mic.cancel(); typed = sofar; note = null; phase = Phase.TYPE })
            Phase.TYPE -> Typing(typed, { typed = it }, note, Modifier.weight(1f), onSpeak = { listen() }, onDone = { tidy(typed) })
            Phase.CHECK -> Checking(
                drafts, heard, data, today, Modifier.weight(1f),
                onAgain = { tidy(it, replace = true) },
                onAdd = {
                    val yes = drafts.filter { it.on && it.task.title.isNotBlank() }.map { it.task }
                    val undo = store.addSpoken(yes)
                    thud()
                    actions.back()
                    val one = yes.singleOrNull()
                    actions.snack(
                        if (one != null) "Added for ${where(one, data, today)}" else "Added ${yes.size} tasks",
                    ) { undo() }
                },
            )
        }
    }
}

private fun where(t: SpokenTask, data: AppData, today: LocalDate): String =
    t.listId?.let { data.list(it)?.title } ?: Dates.relativeLabel(t.date, today).let { if (it == "Today" || it == "Tomorrow") it.lowercase() else it }

// ------------------------------------------------------------------ listening

@Composable
private fun Listening(mic: TaskMic, note: String?, modifier: Modifier, onStart: () -> Unit, onDone: () -> Unit, onType: () -> Unit) {
    val t = LocalTones.current
    val tick = rememberTick()
    val scroll = rememberScrollState()
    val live = mic.listening
    LaunchedEffect(mic.words, mic.partial) { scroll.animateScrollTo(scroll.maxValue) }
    Column(modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(top = 8.dp)) {
            if (mic.words.isBlank() && mic.partial.isBlank()) {
                Text(if (live) "Say it all in one go." else "Tap the mic and talk.", color = t.ink, fontSize = 24.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold)
                Muted("Simplified splits it into tasks, cleans up the words and shows them to you before adding anything.", Modifier.padding(top = 8.dp), size = 15)
                Spacer(Modifier.height(18.dp))
                Muted("Try: “Tomorrow call the bank and buy milk. Gym every Monday at 7 AM. Remind me to pay the electricity bill on 28th, it's urgent.”", size = 15)
            } else {
                Text(
                    buildAnnotatedString {
                        append(mic.words)
                        if (mic.partial.isNotBlank()) {
                            if (mic.words.isNotBlank()) append("\n")
                            withStyle(SpanStyle(color = t.ink3)) { append(mic.partial) }
                        }
                    },
                    color = t.ink, fontSize = 21.sp, lineHeight = 30.sp, fontWeight = FontWeight.Medium, modifier = Modifier.testTag("speak-words"),
                )
            }
        }
        if (note != null) {
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(14.dp)).background(t.sunken).padding(12.dp).testTag("speak-note"), verticalAlignment = Alignment.CenterVertically) {
                Text(note, color = t.ink, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.weight(1f))
                if (mic.canGetPack) { Spacer(Modifier.width(10.dp)); Chip("Get it", true, { mic.getPack() }) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                IconBtn(Ic.Keyboard, "Type instead", onType, Modifier.testTag("speak-type"), size = 56.dp, background = t.sunken)
                Muted("Type", Modifier.padding(top = 4.dp), size = 12)
            }
            val ring by animateFloatAsState(if (live) 1f + mic.level * 0.5f else 1f, tween(120), label = "ring")
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(132.dp), contentAlignment = Alignment.Center) {
                    if (live) Box(Modifier.size(88.dp).scale(ring).clip(CircleShape).background(t.accent.copy(alpha = 0.22f)))
                    Box(
                        Modifier.size(84.dp).clip(CircleShape).background(if (live) t.accent else t.ink)
                            .clickable { tick(); if (live) onDone() else onStart() }.testTag("speak-mic"),
                        contentAlignment = Alignment.Center,
                    ) { Icon(if (live) Ic.Check else Ic.Mic, if (live) "Done speaking" else "Start speaking", tint = if (live) t.onAccent else t.bg, modifier = Modifier.size(36.dp)) }
                }
                Text(if (live) "Listening. Tap when done" else "Tap to speak", color = t.ink2, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                if (!live && mic.words.isNotBlank()) {
                    IconBtn(Ic.Forward, "Make tasks", onDone, Modifier.testTag("speak-done"), size = 56.dp, background = t.accent, tint = t.onAccent)
                    Muted("Make tasks", Modifier.padding(top = 4.dp), size = 12)
                }
            }
        }
    }
}

@Composable
private fun Typing(text: String, onText: (String) -> Unit, note: String?, modifier: Modifier, onSpeak: () -> Unit, onDone: () -> Unit) {
    Column(modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Field(text, onText, "Tomorrow call the bank and buy milk. Gym every Monday at 7 AM.", Modifier.fillMaxWidth().testTag("speak-field"), singleLine = false, size = 18, minLines = 5)
            Muted(note ?: "Write them any way you like, in one go. The mic on your keyboard works here too.", Modifier.padding(top = 10.dp), size = 14)
        }
        Row(Modifier.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Ic.Mic, "Speak instead", onSpeak, size = 48.dp, background = LocalTones.current.sunken)
            Spacer(Modifier.width(10.dp))
            PillButton("Make tasks", onDone, Modifier.weight(1f).testTag("speak-make"), enabled = text.isNotBlank())
        }
    }
}

// ------------------------------------------------------------------ checking

@Composable
private fun Checking(drafts: MutableList<Draft>, heard: String, data: AppData, today: LocalDate, modifier: Modifier, onAgain: (String) -> Unit, onAdd: () -> Unit) {
    val t = LocalTones.current
    val yes = drafts.count { it.on && it.task.title.isNotBlank() }
    val open = drafts.count { it.on && it.task.time == null && it.task.timeChoices.isNotEmpty() }
    Column(modifier.fillMaxWidth()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("speak-list"), contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(drafts, key = { _, d -> d.key }) { i, d ->
                DraftCard(d, data, today, i,
                    onRemove = { drafts.remove(d) },
                    onJoin = if (i == 0) null else ({ val above = drafts[i - 1]; above.task = Speech.join(above.task, d.task); drafts.remove(d) }))
            }
            item(key = "heard") { Heard(heard, onAgain) }
        }
        if (open > 0) Muted(if (open == 1) "One time still needs a morning or evening. Leave it and it's saved without a time." else "$open times still need a morning or evening. Leave them and they're saved without a time.", Modifier.padding(top = 8.dp), size = 13)
        PillButton(
            when { drafts.isEmpty() -> "Nothing to add"; yes == 0 -> "Tick what to add"; yes == 1 -> "Add this"; else -> "Add all $yes".let { if (yes < drafts.size) "Add $yes" else it } },
            onAdd, Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 14.dp).height(54.dp).testTag("speak-add"), icon = Ic.Add, enabled = yes > 0,
        )
    }
}

/** What was heard, to correct a wrong word and split it again. */
@Composable
private fun Heard(heard: String, onAgain: (String) -> Unit) {
    val t = LocalTones.current
    var open by remember { mutableStateOf(false) }
    var text by remember(heard) { mutableStateOf(heard) }
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Row(Modifier.clip(RoundedCornerShape(50)).clickable { open = !open }.padding(vertical = 8.dp, horizontal = 4.dp).testTag("speak-heard"), verticalAlignment = Alignment.CenterVertically) {
            Text("What I heard", color = t.ink2, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Icon(if (open) Ic.Up else Ic.Down, null, tint = t.ink2, modifier = Modifier.size(20.dp))
        }
        if (open) {
            Field(text, { text = it }, "", Modifier.fillMaxWidth().testTag("speak-heard-field"), singleLine = false, size = 15)
            PillButton("Split it again", { onAgain(text) }, Modifier.padding(top = 8.dp).testTag("speak-again"), filled = false, enabled = text.isNotBlank())
            Muted("Fix a wrong word, or put each task on its own line. Your changes above are replaced.", Modifier.padding(top = 6.dp), size = 12)
        }
    }
}

@Composable
private fun DraftCard(d: Draft, data: AppData, today: LocalDate, index: Int, onRemove: () -> Unit, onJoin: (() -> Unit)?) {
    val t = LocalTones.current
    val ui = LocalUi.current
    val x = d.task
    val h24 = data.settings.use24h
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    val list = x.listId?.let { data.list(it) }
    val color = t.cat(data.category(x.category ?: data.settings.defaultCategory).color)
    val there = remember(data, x) { Speech.alreadyThere(data, x) }

    Column(Modifier.fillMaxWidth().softCard(RoundedCornerShape(ui.corner)).padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 12.dp).testTag("draft-$index")) {
        Row(verticalAlignment = Alignment.Top) {
            CheckCircle(d.on, color) { d.on = !d.on }
            BasicTextField(
                value = x.title, onValueChange = { v -> d.task = d.task.copy(title = v) },
                textStyle = TextStyle(color = if (d.on) t.ink else t.ink3, fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold, fontFamily = ui.body),
                cursorBrush = SolidColor(t.accent), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.weight(1f).padding(top = 10.dp).testTag("draft-title-$index"),
            )
            IconBtn(Ic.Close, "Remove this task", onRemove, tint = t.ink3, size = 40.dp)
        }
        Column(Modifier.padding(start = 10.dp)) {
            FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (list != null) Chip("${list.title} list", true, { d.task = x.copy(listId = null) })
                if (list == null || x.dateHeard) {
                    if (x.dateChoices.size > 1) {
                        x.dateChoices.forEach { day -> Chip(Dates.relativeLabel(day, today), day == x.date, { d.task = x.copy(date = day, endDate = null) }, Modifier.testTag("draft-day-$index-$day")) }
                        if (x.date !in x.dateChoices) Chip(Dates.relativeLabel(x.date, today), true, { pickDate = true })
                    } else {
                        val label = Dates.relativeLabel(x.date, today) + (x.endDate?.let { " to " + Dates.shortDay(it) } ?: "")
                        Chip(label, false, { pickDate = true }, Modifier.testTag("draft-date-$index"))
                    }
                    if (x.time != null || x.timeChoices.isEmpty()) {
                        val label = x.time?.let { a -> Dates.time(a, h24) + (x.endTime?.let { " to " + Dates.time(it, h24) } ?: "") } ?: "Add time"
                        Chip(label, false, { pickTime = true }, Modifier.testTag("draft-time-$index"))
                    }
                }
                if (x.repeat.isRepeating) Chip(Recurrence.describe(x.repeat, x.date).replaceFirstChar { it.uppercase() } + "  ×", false, { d.task = x.copy(repeat = Repeat()) })
                if (x.priority != Priority.NONE && !d.open) Chip(priorityName(x.priority), false, { d.open = true }, dot = priorityColor(x.priority))
                if (x.reminders != null && list == null) Chip(remindLabel(x, data) + "  ×", false, { d.task = x.copy(reminders = null) })
                if (x.tentative) Chip("Maybe  ×", false, { d.task = x.copy(tentative = false) })
            }
            if (x.time == null && x.timeChoices.isNotEmpty()) {
                Text("You said “${x.timeWords}”. Which one?", color = t.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    x.timeChoices.forEachIndexed { k, c ->
                        Chip(Dates.time(c.time, h24) + (c.date?.let { " " + Dates.relativeLabel(it, today).lowercase() } ?: ""), false, {
                            d.task = x.copy(time = c.time, endTime = c.end, date = c.date ?: x.date, timeChoices = emptyList(), timeWords = "")
                        }, Modifier.testTag("draft-choice-$index-$k"))
                    }
                    Chip("Other time", false, { pickTime = true })
                }
            }
            if (x.note.isNotEmpty()) Muted(x.note, Modifier.padding(top = 8.dp), size = 13)
            if (there) Row(Modifier.padding(top = 8.dp)) { Tag(if (list != null) "Already on that list" else "Already on that day", t.danger, t.holiday) }
            Text(
                if (d.open) "Less" else "More", color = t.ink2, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 6.dp).clip(RoundedCornerShape(50)).clickable { d.open = !d.open }.padding(vertical = 6.dp, horizontal = 4.dp).testTag("draft-more-$index"),
            )
            if (d.open) More(d, data, onJoin)
        }
    }
    if (pickDate) DatePickDialog(x.date, { v -> d.task = d.task.let { it.copy(date = v, dateHeard = true, dateChoices = emptyList(), note = "", endDate = it.endDate?.let { e -> v.plusDays(ChronoUnit.DAYS.between(it.date, e)) }) } }, { pickDate = false })
    if (pickTime) TimePickDialog(x.time, h24, { v -> d.task = d.task.copy(time = v, endTime = null, timeChoices = emptyList(), timeWords = "") },
        { d.task = d.task.copy(time = null, endTime = null, timeChoices = emptyList(), timeWords = "") }, { pickTime = false })
}

@Composable
private fun More(d: Draft, data: AppData, onJoin: (() -> Unit)?) {
    val t = LocalTones.current
    val x = d.task
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
        if (x.listId == null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(ItemType.TASK to "Task", ItemType.EVENT to "Event", ItemType.NOTE to "Note").forEach { (k, name) -> Chip(name, x.type == k, { d.task = x.copy(type = k) }) }
                if (x.reminders == null) Chip("Remind me", false, { d.task = x.copy(reminders = listOf(0)) }, Modifier.testTag("draft-remind"))
            }
        }
        if (x.type == ItemType.TASK) PriorityChips(x.priority, { d.task = x.copy(priority = it) })
        if (x.listId == null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                data.categories.filter { !it.hidden }.forEach { c -> Chip(c.name, (x.category ?: data.settings.defaultCategory) == c.id, { d.task = x.copy(category = c.id) }, dot = t.cat(c.color)) }
            }
        }
        if (onJoin != null) PillButton("Join with the one above", onJoin, filled = false, icon = Ic.Up, modifier = Modifier.testTag("draft-join"))
    }
}

private fun remindLabel(x: SpokenTask, data: AppData): String {
    val m = x.reminders?.firstOrNull() ?: return "No reminder"
    return if (x.time != null) (if (m == 0) "Remind at the time" else "Remind " + Dates.minutesLabel(m)) else "Remind " + Dates.allDayReminderLabel(m, data.settings.allDayReminderMin, data.settings.use24h).replaceFirstChar { it.lowercase() }
}
