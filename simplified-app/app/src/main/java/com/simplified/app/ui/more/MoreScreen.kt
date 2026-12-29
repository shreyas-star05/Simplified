@file:OptIn(ExperimentalLayoutApi::class)

package com.simplified.app.ui.more

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.simplified.app.BuildConfig
import com.simplified.app.SimplifiedApp
import com.simplified.app.ui.Actions
import com.simplified.app.ui.Overlay
import com.simplified.app.ui.calendar.MonthPage
import com.simplified.app.ui.components.Chip
import com.simplified.app.ui.components.ChoiceRow
import com.simplified.app.ui.components.Divider
import com.simplified.app.ui.components.Field
import com.simplified.app.ui.components.Ic
import com.simplified.app.ui.components.Label
import com.simplified.app.ui.components.Muted
import com.simplified.app.ui.components.Page
import com.simplified.app.ui.components.Panel
import com.simplified.app.ui.components.PillButton
import com.simplified.app.ui.components.SectionTitle
import com.simplified.app.ui.components.SettingRow
import com.simplified.app.ui.components.SliderRow
import com.simplified.app.ui.components.SwitchRow
import com.simplified.app.ui.components.Title
import com.simplified.app.ui.theme.Accents
import com.simplified.app.ui.theme.Fonts
import com.simplified.app.ui.theme.LocalTones
import com.simplified.app.ui.theme.LocalUi
import com.simplified.core.AppData
import com.simplified.core.CalView
import com.simplified.core.Dates
import com.simplified.core.Density
import com.simplified.core.LineStyle
import com.simplified.core.Look
import com.simplified.core.StartScreen
import com.simplified.core.MonthStyle
import com.simplified.core.Roundness
import com.simplified.core.Samples
import com.simplified.core.Settings
import com.simplified.core.Today
import com.simplified.core.ThemeMode
import com.simplified.core.TimelineGroup
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun MoreScreen(data: AppData, app: SimplifiedApp, actions: Actions) {
    val t = LocalTones.current
    val ui = LocalUi.current
    val s = data.settings
    val scope = rememberCoroutineScope()
    val running by app.sync.running.collectAsState()
    var naming by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(t.bg).verticalScroll(rememberScrollState()).padding(horizontal = ui.pad).padding(bottom = 120.dp)) {
        Column(Modifier.statusBarsPadding().padding(top = 10.dp, bottom = 12.dp)) {
            Title("More", size = 30)
            Muted("Simplified ${BuildConfig.VERSION_NAME} · no internet permission, encrypted on this phone")
        }
        // ---------- Claude status card
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(ui.corner))
                .background(Brush.linearGradient(listOf(t.accentSoft, t.surface)))
                .border(1.dp, t.line, RoundedCornerShape(ui.corner))
                .clickable { actions.go(Overlay.ClaudeLink) }
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(t.accent), contentAlignment = Alignment.Center) {
                Icon(Ic.Claude, null, tint = t.onAccent)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(if (s.phoneLink) "Linked with Claude" else "Link with Claude", color = t.ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Muted(
                    when {
                        !s.phoneLink -> "Let Claude add and read plans through your phone's calendar, asking you first."
                        running -> "Syncing…"
                        data.sync.lastSyncAt > 0 -> "${data.sync.lastResult} · ${ago(data.sync.lastSyncAt)}"
                        else -> "Waiting for the first sync"
                    },
                    maxLines = 2,
                )
            }
            if (s.phoneLink) PillButton("Sync", { scope.launch { app.sync.syncNow("sync button") } }, filled = false, icon = Ic.Sync)
        }
        SectionTitle("Claude")
        Panel(padding = 8.dp) {
            SettingRow("Phone calendar link", if (s.phoneLink) "On · Claude can reach the Simplified calendar" else "Off", { actions.go(Overlay.ClaudeLink) }, Ic.Link)
            SettingRow("Paste from Claude", "Add plans from a code Claude gave you", { actions.go(Overlay.Import()) }, Ic.Paste)
            SettingRow("Export for Claude", "A masked summary for analysis, or a code to edit", { actions.go(Overlay.Export) }, Ic.Share)
        }
        SectionTitle("Make it yours")
        Panel(padding = 8.dp) {
            SettingRow("Your name", if (s.name.isBlank()) "Today greets you without a name" else "Today says \"${Today.greeting(9, s.name)}\"", { naming = true }, Ic.Person)
            SettingRow("Today widget", if (s.widgetTitles) "Today's tasks on your home screen, with tick boxes" else "On your home screen · count only", { actions.go(Overlay.WidgetPage) }, Ic.Widget)
            SettingRow("Look and feel", if (s.look == Look.SOFT) "Soft look · colours, font, spacing, every view" else "Theme, colours, font, spacing, every view", { actions.go(Overlay.Customize) }, Ic.Palette)
            SettingRow("Categories", "${data.categories.size} categories, colours and stickers", { actions.go(Overlay.Categories) }, Ic.Category)
            SettingRow("Layers", "Holidays, office days, seasons and goals", { actions.go(Overlay.Layers) }, Ic.Layers)
        }
        SectionTitle("Everything else")
        Panel(padding = 8.dp) {
            SettingRow("Life grid", if (data.life.birth == null) "Your life in weeks, with its chapters" else "Your life in weeks · ${data.life.chapters.size} chapter${if (data.life.chapters.size == 1) "" else "s"}", { actions.go(Overlay.LifeGrid) }, Ic.Year)
            SettingRow("Friday review", "Your week: what got done, what's still open, what's next", {
                actions.go(Overlay.Review(Dates.weekStartOf(LocalDate.now(), s.weekStart)))
            }, Ic.Review)
            SettingRow("Reminders", "How and when Simplified rings", { actions.go(Overlay.RemindersPage) }, Ic.Bell)
            SettingRow("Privacy and lock", if (s.appLock) "Fingerprint lock on" else "Fingerprint lock off", { actions.go(Overlay.Privacy) }, Ic.Lock)
            SettingRow("Backup and restore", "Save everything to a file you keep", { actions.go(Overlay.Backup) }, Ic.Backup)
            SettingRow("About Simplified", null, { actions.go(Overlay.About) }, Ic.Info)
        }
    }
    if (naming) NameDialog(s.name, { v -> actions.settings { it.copy(name = v) } }) { naming = false }
}

/** The name in the Today greeting. Empty greets without a name. */
@Composable
private fun NameDialog(current: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    val t = LocalTones.current
    var name by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onSave(name.trim().take(com.simplified.core.Codec.NAME_MAX)); onDismiss() }, modifier = Modifier.testTag("name-save")) { Text("Save", fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text("Your name") },
        text = {
            Column {
                Field(name, { name = it.take(com.simplified.core.Codec.NAME_MAX) }, "Your name", Modifier.testTag("name-field"))
                Spacer(Modifier.height(10.dp))
                Text(Today.greeting(java.time.LocalTime.now().hour, name), color = t.ink2, fontSize = 13.sp)
                Text("Leave it empty to be greeted without a name.", color = t.ink3, fontSize = 12.sp)
            }
        },
    )
}

fun ago(ms: Long): String {
    val m = (System.currentTimeMillis() - ms) / 60_000
    return when {
        m < 1 -> "just now"
        m < 60 -> "$m min ago"
        m < 1440 -> "${m / 60} hr ago"
        else -> "${m / 1440} days ago"
    }
}

// ====================================================================== customize

@Composable
fun CustomizeScreen(data: AppData, actions: Actions) {
    val t = LocalTones.current
    val ui = LocalUi.current
    val s = data.settings
    val today = remember { LocalDate.now() }
    val preview = remember(s) { Samples.data(today).copy(settings = s.copy(hiddenCategories = emptySet())) }
    fun set(f: (Settings) -> Settings) = actions.settings(f)
    Page("Look and feel", onBack = { actions.back() }) {
        // ---------- live preview
        Panel(padding = 0.dp) {
            Text("Preview", color = t.ink2, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 14.dp, top = 10.dp, bottom = 4.dp))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val cellW = (maxWidth - ui.pad * 2) / 7
                val ym = YearMonth.from(today.plusDays(9))
                val row = ((today.plusDays(9).dayOfMonth + ym.atDay(1).dayOfWeek.value - s.weekStart + 6) / 7).coerceAtLeast(0)
                MonthPage(ym, preview, today, today, cellW, 0.dp, {}, {}, maxRows = 2, firstRow = (row - 1).coerceAtLeast(0))
            }
            Spacer(Modifier.height(8.dp))
        }

        SectionTitle("Theme")
        Panel {
            ChoiceRow("Look", listOf("Classic", "Soft"), s.look.ordinal, { i ->
                // Soft looks best with round corners, so picking it rounds them (change them below if you like).
                set { st -> st.copy(look = Look.entries[i], roundness = if (Look.entries[i] == Look.SOFT && st.roundness == Roundness.SOFT) Roundness.ROUND else st.roundness) }
            }, subtitle = "Soft: warm paper tones and floating cards")
            ChoiceRow("Mode", listOf("System", "Light", "Dark", "Pure black"), s.theme.ordinal, { set { st -> st.copy(theme = ThemeMode.entries[it]) } })
            Label("Accent colour", Modifier.padding(top = 12.dp, bottom = 10.dp, start = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(start = 4.dp)) {
                Accents.forEach { a ->
                    Swatch(Brush.linearGradient(listOf(Color(if (t.dark) a.dark else a.light), Color(if (t.dark) a.dark else a.light))), s.accent == a.id) { set { it.copy(accent = a.id) } }
                }
                Swatch(Brush.sweepGradient(listOf(Color(0xFFE4002B), Color(0xFFF2BB4F), Color(0xFF2E9E5B), Color(0xFF0B63B5), Color(0xFF8E3BB7), Color(0xFFE4002B))), s.accent == "wallpaper") { set { it.copy(accent = "wallpaper") } }
            }
            Muted(if (s.accent == "wallpaper") "Colours from your wallpaper (Material You)." else Accents.firstOrNull { it.id == s.accent }?.name ?: "", Modifier.padding(start = 4.dp, top = 8.dp))
            Label("Font", Modifier.padding(top = 16.dp, bottom = 10.dp, start = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(start = 4.dp)) {
                Fonts.forEach { f -> Chip(f.name, s.font == f.id, { set { it.copy(font = f.id) } }) }
            }
            SliderRow("Text size", s.textScale, 0.8f..1.4f, 11, "${(s.textScale * 100).toInt()}%") { v -> set { it.copy(textScale = (v * 20).toInt() / 20f) } }
            ChoiceRow("Corners", listOf("Sharp", "Soft", "Round"), s.roundness.ordinal, { set { st -> st.copy(roundness = Roundness.entries[it]) } })
            ChoiceRow("Spacing", listOf("Compact", "Comfortable", "Spacious"), s.density.ordinal, { set { st -> st.copy(density = Density.entries[it]) } })
        }

        SectionTitle("Month view")
        Panel {
            ChoiceRow("Items in a day", listOf("Auto", "Titles", "Dots"), s.monthStyle.ordinal, { set { st -> st.copy(monthStyle = MonthStyle.entries[it]) } })
            SliderRow("Items shown per day", s.monthMaxItems.toFloat(), 1f..6f, 4, "${s.monthMaxItems}") { v -> set { it.copy(monthMaxItems = v.toInt()) } }
            SwitchRow("Multi-day plans as lines", s.multiDayAsLines, { v -> set { it.copy(multiDayAsLines = v) } }, subtitle = "One continuous line across the days")
            SwitchRow("Cut lines to the hour", s.cutLinesToHour, { v -> set { it.copy(cutLinesToHour = v) } }, subtitle = "A noon start begins mid-day")
            ChoiceRow("Line style", listOf("Outline", "Filled", "Soft"), s.lineStyle.ordinal, { set { st -> st.copy(lineStyle = LineStyle.entries[it]) } })
            SwitchRow("Holiday names in cells", s.showHolidayNames, { v -> set { it.copy(showHolidayNames = v) } })
            SwitchRow("Muted weekends", s.tintWeekends, { v -> set { it.copy(tintWeekends = v) } })
            SwitchRow("Busy heatmap", s.busyHeatmap, { v -> set { it.copy(busyHeatmap = v) } }, subtitle = "Shade days by how much is on")
            SwitchRow("Week numbers", s.showWeekNumbers, { v -> set { it.copy(showWeekNumbers = v) } })
        }

        SectionTitle("Week and day view")
        Panel {
            SliderRow("Days shown", s.weekDays.toFloat(), 1f..14f, 12, if (s.weekDays == 7) "Week" else "${s.weekDays} days") { v -> set { it.copy(weekDays = v.toInt()) } }
            SliderRow("Day starts", s.dayStartHour.toFloat(), 0f..12f, 11, hour(s.dayStartHour, s.use24h)) { v -> set { it.copy(dayStartHour = v.toInt()) } }
            SliderRow("Day ends", s.dayEndHour.toFloat(), 14f..24f, 9, hour(s.dayEndHour, s.use24h)) { v -> set { it.copy(dayEndHour = v.toInt()) } }
            SliderRow("Hour height", s.hourHeight.toFloat(), 28f..140f, 0, "${s.hourHeight} dp") { v -> set { it.copy(hourHeight = v.toInt()) } }
            Muted("Tip: pinch the week view with two fingers to zoom.", Modifier.padding(start = 4.dp, bottom = 6.dp))
            SwitchRow("Work hours band", s.showWorkBand, { v -> set { it.copy(showWorkBand = v) } }, subtitle = "${hour(s.workStartMin / 60, s.use24h)} to ${hour(s.workEndMin / 60, s.use24h)}")
            if (s.showWorkBand) {
                SliderRow("Work starts", s.workStartMin / 60f, 0f..23f, 22, hour(s.workStartMin / 60, s.use24h)) { v -> set { it.copy(workStartMin = v.toInt() * 60) } }
                SliderRow("Work ends", s.workEndMin / 60f, 1f..24f, 22, hour(s.workEndMin / 60, s.use24h)) { v -> set { it.copy(workEndMin = v.toInt() * 60) } }
                Label("Work days", Modifier.padding(top = 8.dp, bottom = 8.dp, start = 4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(start = 4.dp)) {
                    (1..7).forEach { dow ->
                        Chip(Dates.dowNarrow(DayOfWeek.of(dow)), dow in s.workDays, { set { st -> st.copy(workDays = if (dow in st.workDays) st.workDays - dow else st.workDays + dow) } })
                    }
                }
            }
            SwitchRow("Line at the current time", s.showNowLine, { v -> set { it.copy(showNowLine = v) } })
        }

        SectionTitle("General")
        Panel {
            ChoiceRow("Week starts on", listOf("Monday", "Sunday", "Saturday"), listOf(1, 7, 6).indexOf(s.weekStart).coerceAtLeast(0), { i -> set { it.copy(weekStart = listOf(1, 7, 6)[i]) } })
            ChoiceRow("Home screen", listOf("Today", "Calendar"), s.startScreen.ordinal, { set { st -> st.copy(startScreen = StartScreen.entries[it]) } }, subtitle = "Where Simplified opens")
            ChoiceRow("Calendar opens on", listOf("Month", "Week", "Agenda", "Year"), s.defaultView.ordinal, { set { st -> st.copy(defaultView = CalView.entries[it]) } })
            SwitchRow("24-hour clock", s.use24h, { v -> set { it.copy(use24h = v) } })
            SliderRow("Default length of an event", s.defaultDurationMin.toFloat(), 15f..180f, 10, "${s.defaultDurationMin} min") { v -> set { it.copy(defaultDurationMin = ((v / 15).toInt() * 15).coerceAtLeast(15)) } }
            Label("New items go in", Modifier.padding(top = 10.dp, bottom = 8.dp, start = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(start = 4.dp)) {
                data.categories.forEach { c -> Chip(c.name, s.defaultCategory == c.id, { set { it.copy(defaultCategory = c.id) } }, dot = t.cat(c.color)) }
            }
            SwitchRow("Haptic ticks", s.haptics, { v -> set { it.copy(haptics = v) } })
            SwitchRow("Animations", s.animations, { v -> set { it.copy(animations = v) } })
        }

        SectionTitle("Timeline")
        Panel {
            ChoiceRow("Opens at", listOf("2 weeks", "Month", "Quarter"), s.timelineZoom, { i -> set { it.copy(timelineZoom = i) } })
            ChoiceRow("Group by", listOf("Category", "List", "None"), s.timelineGroup.ordinal, { set { st -> st.copy(timelineGroup = TimelineGroup.entries[it]) } })
            SwitchRow("Single-day items as dots", s.timelineSingles, { v -> set { it.copy(timelineSingles = v) } }, subtitle = "Off keeps the timeline to multi-day plans")
            SwitchRow("Lists with due dates", s.timelineTasks, { v -> set { it.copy(timelineTasks = v) } })
            SwitchRow("Seasons and goals", s.timelineLayers, { v -> set { it.copy(timelineLayers = v) } })
        }
        Spacer(Modifier.height(18.dp))
        PillButton("Reset look and views", {
            val before = s
            set { cur -> Settings().copy(phoneLink = cur.phoneLink, onboarded = true, appLock = cur.appLock, blockScreenshots = cur.blockScreenshots,
                hiddenCategories = cur.hiddenCategories, defaultCategory = cur.defaultCategory, name = cur.name, widgetTitles = cur.widgetTitles) }
            actions.snack("Back to the defaults") { set { before } }
        }, filled = false, color = t.ink)
    }
}

private fun hour(h: Int, use24h: Boolean): String = when {
    use24h -> "%02d:00".format(h % 24)
    h % 24 == 0 -> "12 AM"
    h == 12 -> "12 PM"
    h < 12 -> "$h AM"
    else -> "${h - 12} PM"
}

@Composable
private fun Swatch(brush: Brush, selected: Boolean, onClick: () -> Unit) {
    val t = LocalTones.current
    Box(
        Modifier.size(40.dp).clip(CircleShape).border(if (selected) 3.dp else 0.dp, t.ink, CircleShape).padding(if (selected) 5.dp else 0.dp)
            .clip(CircleShape).background(brush).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { if (selected) Icon(Ic.Check, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
}
