@file:OptIn(ExperimentalLayoutApi::class)

package com.simplified.app.ui.more

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.simplified.app.ui.Actions
import com.simplified.app.ui.LocalStore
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
import com.simplified.app.ui.theme.LocalTones
import com.simplified.app.ui.theme.LocalUi
import com.simplified.core.AppData
import com.simplified.core.Chapter
import com.simplified.core.Dates
import com.simplified.core.Defaults
import com.simplified.core.Life
import com.simplified.core.LifeGrid
import java.time.LocalDate

private fun dayYear(d: LocalDate) = "${d.dayOfMonth} ${Dates.monthName(d.monthValue).take(3)} ${d.year}"

/** Your life in weeks: a row for each year of age, a box for each week, coloured by chapter. */
@Composable
fun LifeScreen(data: AppData, today: LocalDate, actions: Actions) {
    val t = LocalTones.current
    val ui = LocalUi.current
    val store = LocalStore.current
    val life = data.life
    fun save(f: (Life) -> Life) = store.update { d -> d.copy(life = f(d.life)) }
    var pickBirth by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Chapter?>(null) }
    var picked by remember { mutableStateOf<LifeGrid.Box?>(null) }
    val birth = life.birth

    Page("Life grid", onBack = { actions.back() }) {
        if (birth == null) {
            Panel {
                Text("Your life in weeks", color = t.ink, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Muted("One small box for every week, a row for every year. Add chapters like school, a job or a city, and see your goals and trips on it.", Modifier.padding(top = 6.dp, bottom = 14.dp))
                PillButton("Pick your birth date", { pickBirth = true }, icon = Ic.Event, modifier = Modifier.testTag("life-birth"))
                Muted("It stays encrypted on this phone and is never part of an export.", Modifier.padding(top = 12.dp), size = 12)
            }
        } else {
            val stats = remember(life, today) { LifeGrid.stats(life, today) }
            val now = remember(birth, today) { LifeGrid.boxOf(birth, today) }
            if (stats != null) Panel {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("%,d".format(stats.weeksLived), color = t.ink, fontFamily = ui.wide, fontWeight = FontWeight.ExtraBold, fontSize = 30.sp)
                    Text(" weeks so far", color = t.ink2, fontSize = 15.sp, modifier = Modifier.padding(bottom = 4.dp))
                }
                Muted("%,d more to ${life.years}. You turn ${stats.age + 1} in ${stats.weeksToBirthday} week${if (stats.weeksToBirthday == 1) "" else "s"}.".format(stats.weeksLeft))
            }
            Spacer(Modifier.height(14.dp))
            val sel = picked ?: now
            if (sel != null) PickedWeek(data, birth, sel, today, isNow = sel == now, onOpen = { actions.showOnCalendar(it) })
            Spacer(Modifier.height(12.dp))
            Grid(data, birth, now, sel, today) { picked = it }
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Born ${dayYear(birth)}", false, { pickBirth = true })
                listOf(80, 90, 100).forEach { y -> Chip("$y years", life.years == y, { save { it.copy(years = y) }; picked = null }) }
            }
        }

        SectionTitle("Chapters")
        Panel {
            if (life.chapters.isEmpty()) Muted("None yet. A chapter colours its weeks: school, college, a job, a city.")
            life.chapters.forEach { c ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).clickable { editing = c }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(16.dp).clip(RoundedCornerShape(5.dp)).background(t.cat(c.color)))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.name, color = t.ink, fontWeight = FontWeight.SemiBold, fontSize = 15.5.sp)
                        Muted("${dayYear(c.start)} to ${c.end?.let { dayYear(it) } ?: "now"}", size = 12)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            PillButton("Add a chapter", {
                val start = life.chapters.mapNotNull { it.end }.maxOrNull()?.plusDays(1) ?: birth ?: today
                editing = Chapter("", "", minOf(start, today), null, LifeGrid.COLORS[life.chapters.size % LifeGrid.COLORS.size])
            }, icon = Ic.Add, filled = false, modifier = Modifier.testTag("life-add"))
        }
        Spacer(Modifier.height(30.dp))
    }

    if (pickBirth) DatePickDialog(birth ?: LocalDate.of(2000, 1, 1), { d -> if (!d.isAfter(today)) save { it.copy(birth = d) } else actions.snack("Pick a day that has already been"); picked = null }, { pickBirth = false }, typed = true)
    editing?.let { c ->
        ChapterDialog(c, onSave = { n -> save { l -> l.copy(chapters = (l.chapters.filter { it.id != n.id } + n).sortedBy { it.start }) } }, onDelete = if (c.id.isEmpty()) null else {
            { save { l -> l.copy(chapters = l.chapters.filter { it.id != c.id }) }; actions.snack("Removed ${c.name}") { save { l -> l.copy(chapters = (l.chapters + c).sortedBy { it.start }) } } }
        }) { editing = null }
    }
}

/** What the tapped week was, or will be. */
@Composable
private fun PickedWeek(data: AppData, birth: LocalDate, b: LifeGrid.Box, today: LocalDate, isNow: Boolean, onOpen: (LocalDate) -> Unit) {
    val t = LocalTones.current
    val from = LifeGrid.first(birth, b)
    val chapter = LifeGrid.chapterOf(data.life, b, today)
    val on = remember(data) { LifeGrid.marks(data) }[b].orEmpty()
    Row(Modifier.fillMaxWidth().testTag("life-week"), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).clip(RoundedCornerShape(4.dp)).background(chapter?.let { t.cat(it.color) } ?: t.line))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(if (isNow) "This week, age ${b.age}" else "Week of ${dayYear(from)}, age ${b.age}", color = t.ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Muted((listOfNotNull(chapter?.name) + on).joinToString(" · ").ifEmpty { if (from > today) "Still open" else "No chapter" }, maxLines = 2)
        }
        IconBtn(Ic.Calendar, "Show this week on the calendar", { onOpen(if (isNow) today else from) }, size = 40.dp)
    }
}

@Composable
private fun Grid(data: AppData, birth: LocalDate, now: LifeGrid.Box?, sel: LifeGrid.Box?, today: LocalDate, onPick: (LifeGrid.Box) -> Unit) {
    val t = LocalTones.current
    val years = data.life.years
    val marks = remember(data) { LifeGrid.marks(data).keys }
    // colours worked out once: every box asks which chapter it is in
    val colors = remember(data.life, t.dark, today) {
        val now0 = LifeGrid.boxOf(birth, today)
        Array(years) { y -> Array(LifeGrid.COLS) { w ->
            val b = LifeGrid.Box(y, w)
            val c = LifeGrid.chapterOf(data.life, b, today)?.let { t.cat(it.color) }
            val past = now0 != null && (y < now0.age || (y == now0.age && w <= now0.week))
            when { c != null -> if (past) c else c.copy(alpha = 0.35f); past -> t.ink3.copy(alpha = 0.55f); else -> t.ink3.copy(alpha = 0.2f) }
        } }
    }
    val tm = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gutter = 22.dp
        val cell = (maxWidth - gutter) / LifeGrid.COLS
        Canvas(
            Modifier.fillMaxWidth().height(cell * years + 2.dp).testTag("life-grid")
                .semantics { contentDescription = "Your life in weeks, ${now?.let { "now at age ${it.age}, week ${it.week + 1}" } ?: ""}" }
                .pointerInput(birth, years) {
                    detectTapGestures { p ->
                        val c = (size.width - gutter.toPx()) / LifeGrid.COLS
                        val w = ((p.x - gutter.toPx()) / c).toInt().coerceIn(0, LifeGrid.COLS - 1)
                        val y = (p.y / c).toInt()
                        if (y in 0 until years) onPick(LifeGrid.Box(y, w))
                    }
                },
        ) {
            val g = gutter.toPx()
            val c = (size.width - g) / LifeGrid.COLS
            val gap = (c * 0.16f).coerceAtLeast(0.8f)
            val s = Size(c - gap, c - gap)
            val r = CornerRadius(c * 0.2f)
            for (y in 0 until years) {
                if (y % 10 == 0) {
                    val l = tm.measure("$y", TextStyle(color = t.ink3, fontSize = 9.sp, fontWeight = FontWeight.Bold))
                    drawText(l, topLeft = Offset(0f, y * c - (l.size.height - c) / 2))
                }
                for (w in 0 until LifeGrid.COLS) drawRoundRect(colors[y][w], Offset(g + w * c, y * c), s, r)
            }
            for (b in marks) drawCircle(t.ink, c * 0.24f, Offset(g + b.week * c + s.width / 2, b.age * c + s.height / 2))
            if (now != null && now.age < years) drawRoundRect(t.accent, Offset(g + now.week * c - gap, now.age * c - gap), Size(c + gap, c + gap), r)
            if (sel != null && sel != now) drawRoundRect(t.ink, Offset(g + sel.week * c - gap, sel.age * c - gap), Size(c + gap, c + gap), r, style = Stroke(1.6.dp.toPx()))
        }
    }
}

@Composable
private fun ChapterDialog(c: Chapter, onSave: (Chapter) -> Unit, onDelete: (() -> Unit)?, onDismiss: () -> Unit) {
    val t = LocalTones.current
    var d by remember(c) { mutableStateOf(c) }
    var pick by remember { mutableStateOf(0) }
    val end = d.end
    val bad = end != null && end < d.start
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { onSave(d.copy(id = d.id.ifEmpty { Defaults.newId() }, name = d.name.trim())); onDismiss() }, enabled = d.name.isNotBlank() && !bad, modifier = Modifier.testTag("chapter-save")) { Text("Save", fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = { onDelete(); onDismiss() }) { Text("Remove", color = t.danger) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
        title = { Text(if (c.id.isEmpty()) "New chapter" else "Chapter") },
        text = {
            Column {
                Field(d.name, { d = d.copy(name = it.take(40)) }, "School, a job, a city…", Modifier.testTag("chapter-name"))
                Spacer(Modifier.height(12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("From ${dayYear(d.start)}", true, { pick = 1 })
                    Chip(end?.let { "To ${dayYear(it)}" } ?: "Still going", end != null, { pick = 2 })
                    if (end != null) Chip("Still going", false, { d = d.copy(end = null) })
                }
                if (bad) Text("It ends before it starts.", color = t.danger, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                Label("Colour", Modifier.padding(top = 16.dp, bottom = 8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LifeGrid.COLORS.forEach { col ->
                        val on = d.color == col
                        Box(Modifier.size(34.dp).clip(CircleShape).border(if (on) 3.dp else 0.dp, if (on) t.ink else Color.Transparent, CircleShape).padding(if (on) 5.dp else 0.dp).clip(CircleShape).background(t.cat(col)).clickable { d = d.copy(color = col) })
                    }
                }
            }
        },
    )
    if (pick == 1) DatePickDialog(d.start, { d = d.copy(start = it) }, { pick = 0 }, typed = true)
    if (pick == 2) DatePickDialog(end ?: maxOf(d.start, LocalDate.now()), { d = d.copy(end = it) }, { pick = 0 }, typed = true)
}
