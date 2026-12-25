@file:OptIn(ExperimentalLayoutApi::class)

package com.simplified.app.ui.more

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.simplified.app.BuildConfig
import com.simplified.app.reminders.ReminderReceiver
import com.simplified.app.reminders.ReminderScheduler
import com.simplified.app.security.AppLock
import com.simplified.app.ui.Actions
import com.simplified.app.ui.LocalStore
import com.simplified.app.ui.Overlay
import com.simplified.app.ui.components.Chip
import com.simplified.app.ui.components.ConfirmDialog
import com.simplified.app.ui.components.DatePickDialog
import com.simplified.app.ui.components.Dot
import com.simplified.app.ui.components.EmojiDialog
import com.simplified.app.ui.components.Field
import com.simplified.app.ui.components.Ic
import com.simplified.app.ui.components.IconBtn
import com.simplified.app.ui.components.Label
import com.simplified.app.ui.components.Muted
import com.simplified.app.ui.components.Page
import com.simplified.app.ui.components.Panel
import com.simplified.app.ui.components.PillButton
import com.simplified.app.ui.components.SectionTitle
import com.simplified.app.ui.components.Segmented
import com.simplified.app.ui.components.SettingRow
import com.simplified.app.ui.components.SwitchRow
import com.simplified.app.ui.components.Tag
import com.simplified.app.ui.components.TimePickDialog
import com.simplified.app.ui.lists.NameDialog
import com.simplified.app.ui.theme.LocalTones
import com.simplified.core.AppData
import com.simplified.core.Category
import com.simplified.core.Codec
import com.simplified.core.Dates
import com.simplified.core.Defaults
import com.simplified.core.HolidayPaste
import com.simplified.core.LayerEntry
import com.simplified.core.LayerKind
import com.simplified.app.data.BackupCodec
import com.simplified.app.data.BackupError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime

// ====================================================================== backup

@Composable
fun BackupScreen(data: AppData, actions: Actions) {
    val t = LocalTones.current
    val ctx = LocalContext.current
    val store = LocalStore.current
    val scope = rememberCoroutineScope()
    var pass by remember { mutableStateOf("") }
    var restoreBytes by remember { mutableStateOf<ByteArray?>(null) }
    var restorePass by remember { mutableStateOf("") }
    var restoreError by remember { mutableStateOf<String?>(null) }
    var confirmWipe by remember { mutableStateOf(false) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = BackupCodec.encode(Codec.toJson(store.data.value), pass.takeIf { it.length >= 8 }?.toCharArray())
                    ctx.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("could not open the file")
                }.isSuccess
            }
            actions.snack(if (ok) "Backup saved" else "Could not save the backup")
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            restoreBytes = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() }
            restoreError = null
            restorePass = ""
        }
    }
    Page("Backup and restore", onBack = { actions.back() }) {
        Panel {
            Text("Save a backup", color = t.ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Muted("Everything: items, lists, layers, categories and your look. Keep it somewhere safe, like your Drive or laptop.", Modifier.padding(top = 4.dp, bottom = 10.dp))
            Field(pass, { pass = it }, "Passphrase (8+ characters, recommended)", capitalize = false)
            Muted(if (pass.length >= 8) "The file will be encrypted. Without the passphrase it can't be opened, by anyone, including you." else "Without a passphrase the file is plain text that anyone with it can read.",
                Modifier.padding(top = 6.dp), size = 12)
            Spacer(Modifier.height(12.dp))
            PillButton("Save backup", { save.launch("simplified-backup-${LocalDate.now()}.json") }, icon = Ic.Download)
        }
        Spacer(Modifier.height(14.dp))
        Panel {
            Text("Restore", color = t.ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Muted("Replaces what's in Simplified now with the backup.", Modifier.padding(top = 4.dp, bottom = 10.dp))
            PillButton("Choose a backup file", { open.launch(arrayOf("application/json", "text/plain", "*/*")) }, icon = Ic.Upload, filled = false)
        }
        SectionTitle("Start over")
        Panel(padding = 8.dp) {
            SettingRow("Delete everything", "Removes all items, lists and layers. Holidays come back.", { confirmWipe = true }, Ic.Delete)
        }
    }
    val bytes = restoreBytes
    if (bytes != null) {
        val encrypted = remember(bytes) { runCatching { BackupCodec.isEncrypted(bytes) }.getOrDefault(false) }
        AlertDialog(
            onDismissRequest = { restoreBytes = null },
            title = { Text("Restore this backup?") },
            text = {
                Column {
                    Text("Everything in Simplified now will be replaced.")
                    if (encrypted) { Spacer(Modifier.height(10.dp)); Field(restorePass, { restorePass = it }, "Passphrase", capitalize = false) }
                    restoreError?.let { Text(it, color = t.danger, modifier = Modifier.padding(top = 8.dp)) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    try {
                        val json = BackupCodec.decode(bytes, restorePass.toCharArray())
                        store.replaceAll(Codec.fromJson(json))
                        restoreBytes = null
                        actions.snack("Backup restored")
                    } catch (e: BackupError) {
                        restoreError = e.message
                    } catch (e: Exception) {
                        restoreError = "The backup file is damaged."
                    }
                }) { Text("Restore", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { restoreBytes = null }) { Text("Cancel") } },
        )
    }
    if (confirmWipe) ConfirmDialog("Delete everything?", "This can't be undone unless you have a backup.", "Delete", { store.deleteEverything(); actions.snack("Simplified is empty again") }, { confirmWipe = false }, danger = true)
}

// ====================================================================== categories

@Composable
fun CategoriesScreen(data: AppData, actions: Actions) {
    val t = LocalTones.current
    val store = LocalStore.current
    var renaming by remember { mutableStateOf<Category?>(null) }
    var coloring by remember { mutableStateOf<Category?>(null) }
    var stickering by remember { mutableStateOf<Category?>(null) }
    var deleting by remember { mutableStateOf<Category?>(null) }
    var adding by remember { mutableStateOf(false) }
    Page("Categories", onBack = { actions.back() }, actions = { IconBtn(Ic.Add, "Add category", { adding = true }) }) {
        Muted("Tap the colour to change it, the name to rename. Hidden categories stay in the app but leave the calendar.", Modifier.padding(bottom = 10.dp))
        data.categories.forEachIndexed { i, c ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(t.cat(c.color)).clickable { coloring = c })
                Spacer(Modifier.width(8.dp))
                Box(Modifier.size(36.dp).clip(CircleShape).background(t.sunken).clickable { stickering = c }, contentAlignment = Alignment.Center) {
                    Text(c.emoji.ifEmpty { "·" }, fontSize = 17.sp)
                }
                Column(Modifier.weight(1f).padding(start = 10.dp).clickable { renaming = c }) {
                    Text(c.name, color = if (c.hidden) t.ink3 else t.ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    val n = data.items.count { it.category == c.id }
                    Muted("$n item${if (n == 1) "" else "s"}" + if (c.kind == com.simplified.core.CatKind.LEAVE) " · shows as a tint" else "", size = 12)
                }
                IconBtn(if (c.hidden) Ic.Hide else Ic.Show, if (c.hidden) "Show" else "Hide", { store.upsertCategory(c.copy(hidden = !c.hidden)) }, size = 38.dp, tint = if (c.hidden) t.ink3 else t.ink)
                IconBtn(Ic.Up, "Move up", { store.moveCategory(c.id, -1) }, size = 38.dp, tint = if (i == 0) t.ink3 else t.ink)
                IconBtn(Ic.Delete, "Delete", { deleting = c }, size = 38.dp, tint = t.ink2)
            }
        }
    }
    renaming?.let { c -> NameDialog("Rename", "Name", c.name) { n -> if (n.isNotBlank()) store.upsertCategory(c.copy(name = n.trim())); renaming = null } }
    stickering?.let { c -> EmojiDialog(c.emoji, { e -> store.upsertCategory(c.copy(emoji = e)) }, { stickering = null }) }
    coloring?.let { c ->
        AlertDialog(
            onDismissRequest = { coloring = null },
            confirmButton = { TextButton(onClick = { coloring = null }) { Text("Done") } },
            title = { Text("Colour for ${c.name}") },
            text = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Defaults.categoryColors.forEach { col ->
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(t.cat(col)).border(if (col == c.color) 3.dp else 0.dp, t.ink, CircleShape)
                                .clickable { store.upsertCategory(c.copy(color = col)); coloring = null },
                        )
                    }
                }
            },
        )
    }
    val del = deleting
    if (del != null) {
        val c = del
        val others = data.categories.filter { it.id != c.id }
        if (others.isNotEmpty()) {
            AlertDialog(
                onDismissRequest = { deleting = null },
                title = { Text("Delete ${c.name}?") },
                text = {
                    Column {
                        Text("Its items and lists move to:")
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            others.forEach { o -> Chip(o.name, false, { store.deleteCategory(c.id, o.id); deleting = null }, dot = t.cat(o.color)) }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
            )
        }
    }
    if (adding) NameDialog("New category", "e.g. Learning", "") { n ->
        if (n.isNotBlank()) {
            val used = data.categories.map { it.color }.toSet()
            store.upsertCategory(Category(Defaults.newId(), n.trim(), Defaults.categoryColors.firstOrNull { it !in used } ?: Defaults.categoryColors.first()))
        }
        adding = false
    }
}

// ====================================================================== layers

@Composable
fun LayersScreen(data: AppData, actions: Actions) {
    val t = LocalTones.current
    val store = LocalStore.current
    val s = data.settings
    val today = remember { LocalDate.now() }
    var pasting by remember { mutableStateOf(false) }
    Page("Layers", onBack = { actions.back() }) {
        Muted("Layers sit behind your plans: holidays and office days shade the date, seasons draw a thin band, goals add a small diamond.", Modifier.padding(bottom = 6.dp))
        listOf(
            Triple(LayerKind.HOLIDAY, "Public holidays and festivals", s.showHolidays),
            Triple(LayerKind.OFFICE, "Office holidays", s.showOffice),
            Triple(LayerKind.SEASON, "Seasons", s.showSeasons),
            Triple(LayerKind.GOAL, "Goals", s.showGoals),
        ).forEach { (kind, title, on) ->
            val entries = data.layers.filter { it.kind == kind }.sortedBy { it.date }
            SectionTitle(title, action = { IconBtn(Ic.Add, "Add", { actions.go(Overlay.EditLayer(null, kind, today)) }, size = 36.dp) })
            Panel(padding = 8.dp) {
                SwitchRow("Show on the calendar", on, { v ->
                    actions.settings {
                        when (kind) {
                            LayerKind.HOLIDAY -> it.copy(showHolidays = v); LayerKind.OFFICE -> it.copy(showOffice = v)
                            LayerKind.SEASON -> it.copy(showSeasons = v); LayerKind.GOAL -> it.copy(showGoals = v)
                        }
                    }
                })
                val upcoming = entries.filter { it.lastDate >= today }
                if (upcoming.isEmpty()) Muted(when (kind) {
                    LayerKind.OFFICE -> "Empty. Paste your office's holiday list below."
                    LayerKind.SEASON -> "e.g. Appraisal cycle, ITR season, wedding season, monsoon."
                    LayerKind.GOAL -> "e.g. Finish a course module, a savings milestone."
                    else -> "Nothing upcoming."
                }, Modifier.padding(4.dp))
                upcoming.take(if (kind == LayerKind.HOLIDAY) 8 else 30).forEach { l ->
                    Row(Modifier.fillMaxWidth().clickable { actions.go(Overlay.EditLayer(l.id, l.kind, l.date)) }.padding(vertical = 8.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(Dates.shortDay(l.date) + (if (l.endDate != null) " → ${Dates.shortDay(l.endDate!!)}" else ""), color = t.ink2, fontSize = 13.sp, modifier = Modifier.width(150.dp))
                        Text(l.title, color = t.ink, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        if (l.note.isNotEmpty()) Tag(l.note)
                    }
                }
                if (kind == LayerKind.HOLIDAY && upcoming.size > 8) Muted("+ ${upcoming.size - 8} more this year and next. 2027 dates marked est. are estimates until the state publishes its list.", Modifier.padding(4.dp), size = 12)
                if (kind == LayerKind.OFFICE) {
                    Spacer(Modifier.height(6.dp))
                    PillButton("Paste a holiday list", { pasting = true }, icon = Ic.Paste, filled = false)
                }
            }
        }
    }
    if (pasting) {
        var text by remember { mutableStateOf("") }
        val parsed = remember(text) { HolidayPaste.parse(text, LayerKind.OFFICE, LocalDate.now().plusMonths(1).year) }
        AlertDialog(
            onDismissRequest = { pasting = false },
            title = { Text("Paste office holidays") },
            text = {
                Column {
                    Muted("One per line, like \"26 Jan 2027 Republic Day\" or \"2027-03-22 Holi\".")
                    Spacer(Modifier.height(8.dp))
                    Field(text, { text = it }, "Paste the list", singleLine = false, minLines = 5, size = 13)
                    Muted("Found ${parsed.size}", Modifier.padding(top = 6.dp))
                }
            },
            confirmButton = { TextButton(onClick = { parsed.forEach { store.upsertLayer(it) }; pasting = false; actions.snack("Added ${parsed.size} office holidays") }, enabled = parsed.isNotEmpty()) { Text("Add ${parsed.size}") } },
            dismissButton = { TextButton(onClick = { pasting = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun LayerEditor(o: Overlay.EditLayer, data: AppData, actions: Actions) {
    val t = LocalTones.current
    val store = LocalStore.current
    val existing = o.layerId?.let { id -> data.layers.firstOrNull { it.id == id } }
    var kind by remember { mutableStateOf(existing?.kind ?: o.kind) }
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var date by remember { mutableStateOf(existing?.date ?: o.date) }
    var end by remember { mutableStateOf(existing?.endDate) }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var pickStart by remember { mutableStateOf(false) }
    var pickEnd by remember { mutableStateOf(false) }
    Page(if (existing == null) "New layer entry" else "Layer entry", onBack = { actions.back() }, actions = {
        PillButton("Save", {
            if (title.isNotBlank()) {
                store.upsertLayer(LayerEntry(existing?.id ?: Defaults.newId(), kind, title.trim(), date, end?.takeIf { it > date }, note.trim(), existing?.builtIn ?: false))
                actions.back()
            }
        }, enabled = title.isNotBlank())
    }) {
        Segmented(listOf("Holiday", "Office", "Season", "Goal"), kind.ordinal, { kind = LayerKind.entries[it] })
        Spacer(Modifier.height(14.dp))
        Field(title, { title = it }, when (kind) { LayerKind.SEASON -> "e.g. Appraisal cycle"; LayerKind.GOAL -> "e.g. Course module done"; else -> "e.g. Diwali" })
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Chip(Dates.shortDay(date) + " ${date.year}", true, { pickStart = true })
            Chip(end?.let { "until ${Dates.shortDay(it)}" } ?: "Add end date", end != null, { pickEnd = true })
            if (end != null) IconBtn(Ic.Close, "One day", { end = null }, size = 36.dp)
        }
        Spacer(Modifier.height(12.dp))
        Field(note, { note = it }, "Note (optional)")
        if (existing != null) {
            Spacer(Modifier.height(20.dp))
            PillButton("Delete", {
                store.deleteLayer(existing.id)
                actions.back()
                actions.snack("Deleted ${existing.title}") { store.upsertLayer(existing) }
            }, icon = Ic.Delete, filled = false, color = t.danger)
        }
    }
    if (pickStart) DatePickDialog(date, { date = it }, { pickStart = false })
    if (pickEnd) DatePickDialog(end ?: date.plusDays(1), { end = it }, { pickEnd = false })
}

// ====================================================================== reminders

@Composable
fun RemindersPage(data: AppData, actions: Actions) {
    val t = LocalTones.current
    val ctx = LocalContext.current
    val s = data.settings
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    var pickTime by remember { mutableStateOf(false) }
    val exact = remember { ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms() }
    Page("Reminders", onBack = { actions.back() }) {
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dot(if (granted) t.success else t.danger, 10.dp)
                Spacer(Modifier.width(10.dp))
                Text(if (granted) "Notifications are on" else "Notifications are off", color = t.ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            Muted(if (exact) "Reminders ring on the minute, even with the app closed." else "Android is holding back exact alarms; reminders may be a few minutes late.", Modifier.padding(top = 6.dp))
            if (!granted) {
                Spacer(Modifier.height(10.dp))
                PillButton("Turn on notifications", { ask.launch(Manifest.permission.POST_NOTIFICATIONS) }, icon = Ic.Bell)
            }
        }
        SectionTitle("Defaults")
        Panel(padding = 8.dp) {
            Text("New timed items", color = t.ink, fontWeight = FontWeight.SemiBold, fontSize = 15.5.sp, modifier = Modifier.padding(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(4.dp)) {
                listOf(emptyList<Int>() to "No reminder", listOf(0) to "At the time", listOf(15) to "15 min before", listOf(60) to "1 hr before").forEach { (v, label) ->
                    Chip(label, s.defaultReminders == v, { actions.settings { it.copy(defaultReminders = v) } })
                }
            }
            SettingRow("All-day reminders ring at", Dates.time(LocalTime.of(s.allDayReminderMin / 60, s.allDayReminderMin % 60), s.use24h), { pickTime = true }, Ic.Clock)
        }
        SectionTitle("On Samsung phones")
        Panel {
            Muted("To make sure reminders always ring: Settings → Battery → Background usage limits → Never sleeping apps → add Simplified.")
            Spacer(Modifier.height(10.dp))
            PillButton("Send a test reminder", {
                val am = ctx.getSystemService(AlarmManager::class.java)
                val pi = PendingIntent.getBroadcast(
                    ctx, 991, Intent(ctx, ReminderReceiver::class.java).setAction(ReminderScheduler.ACTION_FIRE)
                        .putExtra("key", "test").putExtra("title", "Test reminder").putExtra("text", "Reminders work. This came 5 seconds after you tapped.")
                        .putExtra("date", LocalDate.now().toString()),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 5_000, pi)
                actions.snack("A test reminder will ring in 5 seconds")
            }, icon = Ic.Bell, filled = false)
            Spacer(Modifier.height(8.dp))
            PillButton("Open notification settings", {
                ctx.startActivity(Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(AndroidSettings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }, filled = false, color = t.ink)
        }
    }
    if (pickTime) TimePickDialog(LocalTime.of(s.allDayReminderMin / 60, s.allDayReminderMin % 60), s.use24h, { tm -> actions.settings { it.copy(allDayReminderMin = tm.hour * 60 + tm.minute) } }, null, { pickTime = false })
}

// ====================================================================== privacy and about

@Composable
fun PrivacyPage(data: AppData, actions: Actions) {
    val t = LocalTones.current
    val ctx = LocalContext.current
    val s = data.settings
    val hasLock = remember { (ctx as? FragmentActivity)?.let { AppLock.phoneHasLock(it) } ?: false }
    Page("Privacy and lock", onBack = { actions.back() }) {
        Panel(padding = 8.dp) {
            SwitchRow("Fingerprint lock", s.appLock, { v -> if (!v || hasLock) actions.settings { it.copy(appLock = v) } else actions.snack("Set a screen lock on the phone first") },
                subtitle = if (hasLock) "Asks when Simplified opens, and after a minute away" else "Needs a screen lock on the phone", icon = Ic.Fingerprint)
            SwitchRow("Block screenshots", s.blockScreenshots, { v -> actions.settings { it.copy(blockScreenshots = v) } }, subtitle = "Also hides Simplified in the recent apps view", icon = Ic.Hide)
            SwitchRow("Task titles on the widget", s.widgetTitles, { v -> actions.settings { it.copy(widgetTitles = v) } },
                subtitle = if (s.widgetTitles) "The lock can't cover your home screen. Off shows only the count, like 2/4." else "Off: the widget shows only the count, like 2/4",
                icon = Ic.Widget)
        }
        SectionTitle("How your data is kept")
        Panel {
            Muted("• Simplified has no internet permission. It can't send anything anywhere.\n• Everything is stored on this phone, encrypted with a key held by the phone's security chip.\n• The Claude link only uses a calendar on this phone. Claude's app reads or writes it when you ask, in your chats.\n• Exports leave the phone only when you share them, with names and contact details hidden if you choose.\n• The Today widget shows today's tasks on your home screen; switch its titles off above to show only the count.\n• Speaking tasks uses this phone's own offline speech engine, only while that screen is open. The sound is never kept; the words become tasks only when you tap Add.\n• Phone backups to Google are switched off for Simplified; use Backup and restore instead.")
        }
    }
}

@Composable
fun AboutPage(actions: Actions) {
    val t = LocalTones.current
    Page("About", onBack = { actions.back() }) {
        Panel {
            Text("Simplified", color = t.ink, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp)
            Muted("Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            Spacer(Modifier.height(10.dp))
            Muted("A calendar for the plans that come out of your chats: lines for trips, tints for leave, lists with due dates, and a light timeline to see it all at once. Made for Shreyas.")
        }
        SectionTitle("Credits")
        Panel {
            Muted("Fonts: Archivo, Nunito and Fraunces, under the SIL Open Font License. Built with Kotlin and Jetpack Compose.")
        }
    }
}
