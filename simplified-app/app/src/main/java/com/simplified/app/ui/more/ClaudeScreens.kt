@file:OptIn(ExperimentalLayoutApi::class)

package com.simplified.app.ui.more

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.simplified.app.SimplifiedApp
import com.simplified.app.sync.CalendarChangeJob
import com.simplified.app.sync.PhoneCalendar
import com.simplified.app.ui.Actions
import com.simplified.app.ui.LocalStore
import com.simplified.app.ui.Overlay
import com.simplified.app.ui.components.Chip
import com.simplified.app.ui.components.DatePickDialog
import com.simplified.app.ui.components.Field
import com.simplified.app.ui.components.Ic
import com.simplified.app.ui.components.IconBtn
import com.simplified.app.ui.components.Label
import com.simplified.app.ui.components.Muted
import com.simplified.app.ui.components.Page
import com.simplified.app.ui.components.Panel
import com.simplified.app.ui.components.PillButton
import com.simplified.app.ui.components.SectionTitle
import com.simplified.app.ui.components.SwitchRow
import com.simplified.app.ui.components.Tag
import com.simplified.app.ui.theme.LocalTones
import com.simplified.core.AppData
import com.simplified.core.Dates
import com.simplified.core.Exporter
import com.simplified.core.ImportCode
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

fun copyText(ctx: Context, text: String) {
    ctx.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Simplified", text))
}

fun pasteText(ctx: Context): String =
    ctx.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()

fun shareText(ctx: Context, text: String, title: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    ctx.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** What Claude needs to know to add things the way Simplified reads them. */
fun claudeNote(data: AppData): String {
    val cats = data.categories.joinToString(" | ") { it.id }
    return """
Simplified is my calendar app on Android. It keeps a calendar on my phone named "Simplified".
When something in our chat looks calendar-worthy, ask me "Add to Simplified?" first, and confirm any times with me. Never guess a time.
On my phone: create the event in the calendar named "Simplified" (find its id by listing calendars). Put extra details as their own lines in the event notes:
  category: $cats
  type: task   (or note; leave out for events)
  dot: YYYY-MM-DD HH:MM Label   (one line per key moment on a multi-day plan)
  tentative: yes
  priority: high   (or medium / low; for tasks)
  focus: yes   (makes it that day's one focus, shown at the top of Today)
  repeat: last working day of every month   (also: 1st working day, 2nd Saturday, last day, every working day; add "skip holidays" if I want that)
  from: Claude
Multi-day plans: an all-day event across the days, or one timed event from the start time to the end time.
On a computer: give me a Simplified code to paste into the app instead:
```simplified
{"v":1,"items":[{"title":"...","date":"YYYY-MM-DD","time":"HH:MM","end":"YYYY-MM-DD","endTime":"HH:MM","category":"work","type":"task","priority":"high","focus":true,"repeat":"weekly","dots":[{"date":"YYYY-MM-DD","time":"HH:MM","label":"..."}],"remind":[15]},{"title":"...","date":"YYYY-MM-DD","repeat":"monthly","on":"last working day","holidays":"skip | before | after"}],"lists":[{"title":"...","category":"family","tasks":[{"text":"...","section":"...","due":"YYYY-MM-DD"}]}],"focus":[{"date":"YYYY-MM-DD","text":"The one thing that matters that day"}]}
```
""".trim()
}

@Composable
fun ClaudeLinkScreen(data: AppData, app: SimplifiedApp, actions: Actions) {
    val t = LocalTones.current
    val ctx = LocalContext.current
    val s = data.settings
    val scope = rememberCoroutineScope()
    val running by app.sync.running.collectAsState()
    var confirmOff by remember { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.all { it }) {
            denied = false
            actions.settings { it.copy(phoneLink = true) }
            CalendarChangeJob.schedule(ctx)
            scope.launch { app.sync.syncNow("link turned on") }
        } else denied = true
    }
    Page("Claude link", onBack = { actions.back() }) {
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (s.phoneLink) "On" else "Off", color = if (s.phoneLink) t.success else t.ink2, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
                Spacer(Modifier.width(10.dp))
                if (s.phoneLink && !PhoneCalendar.hasPermission(ctx)) Tag("Calendar permission is off", t.danger, t.holiday)
            }
            Muted(
                if (s.phoneLink) "Simplified keeps a calendar called \"Simplified\" on this phone. When you chat in the Claude app, Claude can add plans there or read them, after asking you. Changes flow into the app within seconds, even while it's closed."
                else "Turn this on and Simplified keeps a calendar called \"Simplified\" on this phone. Claude's phone app can then add plans to it or read them, after asking you. Nothing goes online: the calendar never leaves the phone.",
                Modifier.padding(top = 6.dp),
            )
            if (s.phoneLink) {
                Spacer(Modifier.height(10.dp))
                Muted(if (running) "Syncing…" else if (data.sync.lastSyncAt > 0) "Last sync ${ago(data.sync.lastSyncAt)}: ${data.sync.lastResult}" else "Not synced yet", size = 13)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton("Sync now", { scope.launch { app.sync.syncNow("sync now") } }, icon = Ic.Sync)
                    PillButton("Turn off", { confirmOff = true }, filled = false, color = t.ink)
                }
            } else {
                Spacer(Modifier.height(14.dp))
                PillButton("Link with Claude", { launcher.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)) }, icon = Ic.Link)
                if (denied) Muted("Calendar permission was refused. Allow it in Settings → Apps → Simplified → Permissions.", Modifier.padding(top = 8.dp))
            }
        }
        SectionTitle("Talking to Claude")
        Panel {
            listOf(
                "\"Add the Terumo cadence to Simplified, every Friday 9 PM.\"",
                "\"Put my Pune trip on Simplified: 15 Dec noon to 20 Dec 10 AM, with a dot for admission on the 16th at 6 PM.\"",
                "\"What's on Simplified next week?\"",
            ).forEach { ex -> Text(ex, color = t.ink, fontSize = 14.5.sp, modifier = Modifier.padding(vertical = 5.dp)) }
            Muted("Claude reads the notes for a few extra lines (category, type, dots), so items land in the right colour with their dots. Copy the note below into a chat, or ask Claude to remember it.", Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Copy note for Claude", { copyText(ctx, claudeNote(data)); actions.snack("Copied. Paste it into a Claude chat.") }, icon = Ic.Copy, filled = false)
            }
        }
        SectionTitle("From a computer")
        Panel {
            Muted("Claude on your laptop can't reach your phone's calendar. Ask it for a Simplified code, copy it, and paste it here. Or share the reply straight to Simplified from the Claude app.")
            Spacer(Modifier.height(12.dp))
            PillButton("Paste a code", { actions.go(Overlay.Import()) }, icon = Ic.Paste, filled = false)
        }
        SectionTitle("Good to know")
        Panel {
            Muted("• Samsung Calendar and other calendar apps can show the Simplified calendar too. Hide it there if you don't want to see it twice.\n• Simplified rings its own reminders, so it removes the phone's copy of any reminder Claude adds, to avoid double alerts.\n• Only items sync. Lists, layers and settings stay inside the app.")
        }
    }
    if (confirmOff) {
        AlertDialog(
            onDismissRequest = { confirmOff = false },
            title = { Text("Turn off the Claude link?") },
            text = { Text("Your items stay in Simplified. You can also remove the Simplified calendar from the phone.") },
            confirmButton = { TextButton(onClick = { confirmOff = false; scope.launch { app.sync.unlink(removeFromPhone = true) } }) { Text("Turn off and remove", color = t.danger) } },
            dismissButton = { TextButton(onClick = { confirmOff = false; scope.launch { app.sync.unlink(removeFromPhone = false) } }) { Text("Turn off only") } },
        )
    }
}

// ====================================================================== export

private enum class Range(val label: String) { TODAY("Today"), LAST7("Last 7 days"), WEEK("This week"), LAST_MONTH("Last month"), NEXT30("Next 30 days"), CUSTOM("Custom") }

@Composable
fun ExportScreen(data: AppData, actions: Actions) {
    val t = LocalTones.current
    val ctx = LocalContext.current
    val store = LocalStore.current
    val today = remember { LocalDate.now() }
    var range by remember { mutableStateOf(Range.LAST7) }
    var from by remember { mutableStateOf(today.minusDays(6)) }
    var to by remember { mutableStateOf(today) }
    var lists by remember { mutableStateOf(true) }
    var layers by remember { mutableStateOf(true) }
    var mask by remember { mutableStateOf(true) }
    var asCode by remember { mutableStateOf(false) }
    var newMask by remember { mutableStateOf("") }
    var pickFrom by remember { mutableStateOf(false) }
    var pickTo by remember { mutableStateOf(false) }
    fun apply(r: Range) {
        range = r
        when (r) {
            Range.TODAY -> { from = today; to = today }
            Range.LAST7 -> { from = today.minusDays(6); to = today }
            Range.WEEK -> { from = Dates.weekStartOf(today, data.settings.weekStart); to = from.plusDays(6) }
            Range.LAST_MONTH -> { from = today.minusMonths(1).withDayOfMonth(1); to = from.with(TemporalAdjusters.lastDayOfMonth()) }
            Range.NEXT30 -> { from = today; to = today.plusDays(29) }
            Range.CUSTOM -> {}
        }
    }
    val text = remember(data, from, to, lists, layers, mask, asCode) {
        if (asCode) Exporter.code(data, from, to)
        else Exporter.text(data, Exporter.Options(from, to, lists, layers, mask, mask), today)
    }
    Page("Export for Claude", onBack = { actions.back() }) {
        Label("Period", Modifier.padding(top = 4.dp, bottom = 8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Range.entries.forEach { r -> Chip(r.label, range == r, { apply(r) }) }
        }
        if (range == Range.CUSTOM) {
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Chip("From ${Dates.shortDay(from)}", true, { pickFrom = true })
                Chip("To ${Dates.shortDay(to)}", true, { pickTo = true })
            }
        }
        Spacer(Modifier.height(10.dp))
        Panel(padding = 8.dp) {
            SwitchRow("Code Claude can edit", asCode, { asCode = it }, subtitle = "Claude changes it and gives it back for you to paste")
            if (!asCode) {
                SwitchRow("Include lists", lists, { lists = it })
                SwitchRow("Include holidays and seasons", layers, { layers = it })
                SwitchRow("Hide names and contact details", mask, { mask = it }, subtitle = "Names below become P1, P2…; phones, emails, PAN and UPI are hidden")
            }
        }
        if (mask && !asCode) {
            SectionTitle("Names to hide")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                data.masks.forEach { m -> Chip("${m.real} → ${m.code}", true, { store.removeMask(m.real) }) }
            }
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Field(newMask, { newMask = it }, "Add a name, e.g. a doctor", Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                PillButton("Add", { store.addMask(newMask); newMask = "" }, enabled = newMask.isNotBlank())
            }
            Muted("Check the preview before you share: an unusual name can slip through.", Modifier.padding(top = 6.dp))
        }
        SectionTitle("Preview")
        Box(
            Modifier.fillMaxWidth().heightIn(max = 340.dp).clip(RoundedCornerShape(12.dp)).background(t.sunken).border(1.dp, t.line, RoundedCornerShape(12.dp))
                .verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(12.dp),
        ) { Text(text, color = t.ink, fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, lineHeight = 16.sp) }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton("Share", { shareText(ctx, text, "Send to Claude") }, icon = Ic.Share)
            PillButton("Copy", { copyText(ctx, text); actions.snack("Copied") }, icon = Ic.Copy, filled = false)
        }
    }
    if (pickFrom) DatePickDialog(from, { from = it; if (to < it) to = it }, { pickFrom = false })
    if (pickTo) DatePickDialog(to, { to = it; if (from > it) from = it }, { pickTo = false })
}

// ====================================================================== import

@Composable
fun ImportScreen(initial: String, data: AppData, actions: Actions) {
    val t = LocalTones.current
    val ctx = LocalContext.current
    val store = LocalStore.current
    var text by remember { mutableStateOf(initial) }
    val bundle = remember(text) { if (text.isBlank()) null else ImportCode.parse(text, data, System.currentTimeMillis()) }
    var skipped by remember(bundle) { mutableStateOf(bundle?.items?.filter { ImportCode.isDuplicate(it, data) }?.map { it.id }?.toSet() ?: emptySet()) }
    Page("Paste from Claude", onBack = { actions.back() }) {
        Muted("Ask Claude for a Simplified code (copy the note from Claude link so it knows the format), then paste it here. Nothing is added until you tap Add.")
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.Top) {
            Field(text, { text = it }, "Paste the code or the whole reply", Modifier.weight(1f), singleLine = false, minLines = 4, size = 13, capitalize = false)
            Spacer(Modifier.width(6.dp))
            IconBtn(Ic.Paste, "Paste", { text = pasteText(ctx) })
        }
        val b = bundle
        if (b != null) {
            b.warnings.forEach { w -> Text("• $w", color = t.danger, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }
            if (b.items.isNotEmpty()) {
                SectionTitle("Items · ${b.items.size}")
                Panel(padding = 6.dp) {
                    b.items.forEach { it ->
                        val dup = ImportCode.isDuplicate(it, data)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = it.id !in skipped, onCheckedChange = { on -> skipped = if (on) skipped - it.id else skipped + it.id })
                            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                                Text(it.title, color = t.ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                val whenText = Dates.shortDay(it.date) + (it.time?.let { tm -> " " + Dates.time(tm, data.settings.use24h) } ?: "") +
                                    (it.endDate?.let { e -> " → " + Dates.shortDay(e) } ?: "")
                                Muted("$whenText · ${data.category(it.category).name}" + if (it.milestones.isNotEmpty()) " · ${it.milestones.size} dots" else "", size = 12)
                            }
                            if (dup) Tag("Already there")
                        }
                    }
                }
            }
            if (b.lists.isNotEmpty()) {
                SectionTitle("Lists · ${b.lists.size}")
                Panel { b.lists.forEach { l -> Text("${l.title} · ${l.tasks.size} tasks", color = t.ink, modifier = Modifier.padding(vertical = 4.dp)) } }
            }
            if (b.layers.isNotEmpty()) {
                SectionTitle("Layers · ${b.layers.size}")
                Panel { b.layers.forEach { l -> Text("${l.title} · ${Dates.shortDay(l.date)}", color = t.ink, modifier = Modifier.padding(vertical = 4.dp)) } }
            }
            if (b.focus.isNotEmpty()) {
                SectionTitle("Focus · ${b.focus.size}")
                Panel {
                    b.focus.entries.sortedBy { it.key }.forEach { (d, f) ->
                        val replaces = data.focus[d]?.let { old -> " (replaces \"${old.text}\")" } ?: ""
                        Text("${Dates.shortDay(d)}: ${f.text}$replaces", color = t.ink, modifier = Modifier.padding(vertical = 4.dp))
                    }
                }
            }
            b.life?.let { l ->
                SectionTitle("Life grid")
                Panel {
                    if (l.birth != null) Text("Birth date, ${Dates.shortDay(l.birth!!)} ${l.birth!!.year}", color = t.ink, modifier = Modifier.padding(vertical = 4.dp))
                    l.chapters.forEach { c -> Text("${c.name} · ${Dates.monthShort(c.start.monthValue)} ${c.start.year} to ${c.end?.let { e -> "${Dates.monthShort(e.monthValue)} ${e.year}" } ?: "now"}", color = t.ink, modifier = Modifier.padding(vertical = 4.dp)) }
                }
            }
            val count = b.items.count { it.id !in skipped } + b.lists.size + b.layers.size + b.focus.size + (if (b.life != null) 1 else 0)
            Spacer(Modifier.height(16.dp))
            PillButton(if (count == 0) "Nothing to add" else "Add $count to Simplified", {
                store.importBundle(b, skipped)
                actions.back()
                actions.snack("Added $count from Claude")
            }, enabled = count > 0, icon = Ic.Add)
        }
    }
}
