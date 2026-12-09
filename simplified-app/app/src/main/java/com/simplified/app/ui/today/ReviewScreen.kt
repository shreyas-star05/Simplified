@file:OptIn(ExperimentalLayoutApi::class)

package com.simplified.app.ui.today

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.simplified.app.ui.Actions
import com.simplified.app.ui.components.Chip
import com.simplified.app.ui.components.Ic
import com.simplified.app.ui.components.IconBtn
import com.simplified.app.ui.components.Muted
import com.simplified.app.ui.components.Page
import com.simplified.app.ui.components.Panel
import com.simplified.app.ui.components.PillButton
import com.simplified.app.ui.components.SectionTitle
import com.simplified.app.ui.components.Tag
import com.simplified.app.ui.components.priorityColor
import com.simplified.app.ui.components.softCard
import com.simplified.app.ui.more.copyText
import com.simplified.app.ui.more.shareText
import com.simplified.app.ui.theme.LocalTones
import com.simplified.app.ui.theme.LocalUi
import com.simplified.core.AppData
import com.simplified.core.Dates
import com.simplified.core.DayLoad
import com.simplified.core.Ops
import com.simplified.core.Progress
import com.simplified.core.Review
import com.simplified.core.ReviewTask
import java.time.LocalDate
import java.time.ZoneId

/** "7 – 13 Dec", or "28 Dec – 3 Jan" across months. */
internal fun weekLabel(a: LocalDate, b: LocalDate): String =
    "${a.dayOfMonth} ${if (a.month != b.month) Dates.monthShort(a.monthValue) + " " else ""}– ${b.dayOfMonth} ${Dates.monthShort(b.monthValue)}"

/**
 * The Friday review: what got done, what is still open, each day's focus, and how full next week
 * already is. "Send to Claude" shares it as text (names masked, contacts hidden).
 */
@Composable
fun ReviewScreen(initialStart: LocalDate, data: AppData, today: LocalDate, actions: Actions) {
    val t = LocalTones.current
    val ui = LocalUi.current
    val ctx = LocalContext.current
    var start by remember { mutableStateOf(initialStart) }
    val r = remember(data, start, today) { Review.build(data, start, today, ZoneId.systemDefault()) }
    val thisWeek = Dates.weekStartOf(today, data.settings.weekStart)
    var allDone by remember(start) { mutableStateOf(false) }
    var allOpen by remember(start) { mutableStateOf(false) }
    fun send() = shareText(ctx, Review.text(data, r, today), "Send your week to Claude")

    Page("Friday review", onBack = { actions.back() }, actions = { IconBtn(Ic.Share, "Send to Claude", { send() }) }) {
        Column(Modifier.testTag("review-screen")) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBtn(Ic.Left, "Previous week", { start = start.minusWeeks(1) }, size = 40.dp)
                Text(
                    weekLabel(r.start, r.end) + if (start == thisWeek) " · this week" else "", color = t.ink, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                    modifier = Modifier.weight(1f).padding(horizontal = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (start != thisWeek) Chip("This week", false, { start = thisWeek })
                IconBtn(Ic.Right, "Next week", { start = start.plusWeeks(1) }, size = 40.dp)
            }

            // ---------- the week in one card
            Column(Modifier.padding(top = 8.dp).fillMaxWidth().softCard(RoundedCornerShape(ui.corner + 6.dp)).padding(18.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("${r.doneCount}", color = if (r.doneCount > 0) t.success else t.ink3, fontFamily = ui.wide, fontWeight = FontWeight.ExtraBold, fontSize = 44.sp, lineHeight = 46.sp)
                    Text(" done", color = t.ink2, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
                    Spacer(Modifier.width(18.dp))
                    Text("${r.open.size}", color = if (r.open.isEmpty()) t.ink3 else t.danger, fontFamily = ui.wide, fontWeight = FontWeight.ExtraBold, fontSize = 30.sp, lineHeight = 32.sp)
                    Text(" still open", color = t.ink2, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 4.dp))
                }
                if (r.focus.isNotEmpty()) {
                    val kept = r.focus.count { it.done }
                    Muted("Focus kept on $kept of ${r.focus.size} day${if (r.focus.size > 1) "s" else ""}", Modifier.padding(top = 4.dp))
                }
                Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    r.days.forEach { (d, p) -> DayRing(d, p, d == today) }
                }
            }

            // ---------- done
            SectionTitle("Done · ${r.doneCount}")
            Panel(padding = 8.dp) {
                if (r.done.isEmpty()) Muted("Nothing ticked off this week yet.", Modifier.padding(8.dp))
                (if (allDone) r.done else r.done.take(8)).forEach { ReviewRow(it, data, today, done = true, actions) }
                if (r.done.size > 8 && !allDone) ShowMore(r.done.size - 8) { allDone = true }
            }

            // ---------- still open
            SectionTitle("Still open · ${r.open.size}")
            Panel(padding = 8.dp) {
                if (r.open.isEmpty()) Muted(if (r.start.isAfter(today)) "This week hasn't started yet." else "Nothing left open.", Modifier.padding(8.dp))
                (if (allOpen) r.open else r.open.take(8)).forEach { ReviewRow(it, data, today, done = false, actions) }
                if (r.open.size > 8 && !allOpen) ShowMore(r.open.size - 8) { allOpen = true }
            }

            // ---------- focus
            if (r.focus.isNotEmpty()) {
                SectionTitle("Focus each day")
                Panel(padding = 8.dp) {
                    r.focus.forEach { f ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(Dates.dowShort(f.date.dayOfWeek), color = t.ink2, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.width(44.dp))
                            Text(f.title, color = t.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            if (f.done) Tag("Done", t.success, t.sunken) else Tag("Not done")
                        }
                    }
                }
            }

            // ---------- next week
            SectionTitle("Next week · ${weekLabel(r.nextStart, r.nextEnd)}")
            Panel(padding = 8.dp) {
                val most = (r.next.maxOfOrNull { it.total } ?: 0).coerceAtLeast(1)
                val busiest = r.busiest
                r.next.forEach { l -> LoadRow(l, most, l == busiest) }
                if (busiest == null) Muted("Nothing planned yet.", Modifier.padding(8.dp))
            }

            Spacer(Modifier.height(18.dp))
            PillButton("Send to Claude", { send() }, Modifier.fillMaxWidth().testTag("review-send"), icon = Ic.Claude)
            PillButton("Copy", {
                copyText(ctx, Review.text(data, r, today))
                actions.snack("Copied. Paste it in a Claude chat.")
            }, Modifier.fillMaxWidth().padding(top = 8.dp).testTag("review-copy"), icon = Ic.Copy, filled = false)
            Muted("Names you've masked are swapped for codes, and phone numbers and emails are hidden.", Modifier.padding(top = 10.dp, start = 4.dp), size = 12)
        }
    }
}

@Composable
private fun DayRing(d: LocalDate, p: Progress, isToday: Boolean) {
    val t = LocalTones.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(Dates.dowNarrow(d.dayOfWeek), color = if (isToday) t.accent else t.ink2, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
            val arc = if (p.complete) t.success else t.accent
            Canvas(Modifier.size(32.dp)) {
                val stroke = 3.dp.toPx()
                val o = Offset(stroke / 2, stroke / 2)
                val sz = Size(size.width - stroke, size.height - stroke)
                drawArc(t.line, 0f, 360f, false, o, sz, style = Stroke(stroke))
                if (p.total > 0 && p.done > 0) drawArc(arc, -90f, 360f * p.fraction, false, o, sz, style = Stroke(stroke, cap = StrokeCap.Round))
            }
            Text(d.dayOfMonth.toString(), color = t.ink, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun ReviewRow(task: ReviewTask, data: AppData, today: LocalDate, done: Boolean, actions: Actions) {
    val t = LocalTones.current
    val color = t.cat(data.category(task.categoryId).color)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable {
            val (a, b) = Ops.parseKey(task.key) ?: return@clickable
            if (b == null) actions.openItem(a, task.date ?: today) else actions.openList(a)
        }.padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (done) {
            Box(Modifier.size(20.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
                Icon(Ic.Check, null, tint = Color.White, modifier = Modifier.size(14.dp))
            }
        } else {
            Box(Modifier.size(20.dp).clip(CircleShape).border(2.dp, color, CircleShape))
        }
        Spacer(Modifier.width(12.dp))
        val pc = if (done) null else priorityColor(task.priority)
        if (pc != null) { Box(Modifier.size(7.dp).clip(CircleShape).background(pc)); Spacer(Modifier.width(7.dp)) }
        Column(Modifier.weight(1f)) {
            Text(task.title, color = t.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val sub = buildList {
                if (task.times > 1) add("${task.times} days")
                else task.date?.let { add((if (done) "" else "from ") + Dates.relativeLabel(it, today)) }
                add(task.listTitle ?: data.category(task.categoryId).name)
            }.joinToString(" · ")
            Muted(sub, size = 12, maxLines = 1)
        }
    }
}

@Composable
private fun ShowMore(n: Int, onClick: () -> Unit) {
    val t = LocalTones.current
    Text("Show $n more", color = t.ink2, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp,
        modifier = Modifier.padding(start = 4.dp, top = 2.dp).clip(RoundedCornerShape(50)).clickable(onClick = onClick).padding(8.dp))
}

@Composable
private fun LoadRow(l: DayLoad, most: Int, busiest: Boolean) {
    val t = LocalTones.current
    val summary = listOfNotNull(
        if (l.tasks > 0) "${l.tasks} task${if (l.tasks > 1) "s" else ""}" else null,
        if (l.events > 0) "${l.events} event${if (l.events > 1) "s" else ""}" else null,
    ).joinToString(" · ").ifEmpty { if (l.onLeave) "On leave" else "Free" }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.width(52.dp)) {
            Text(Dates.dowShort(l.date.dayOfWeek), color = t.ink, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
            Text("${l.date.dayOfMonth} ${Dates.monthShort(l.date.monthValue)}", color = t.ink3, fontSize = 11.5.sp)
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(50)).background(if (l.onLeave) t.leave else t.sunken)) {
                    if (l.total > 0) Box(Modifier.fillMaxWidth(l.total / most.toFloat()).height(8.dp).clip(RoundedCornerShape(50)).background(if (busiest) t.accent else t.ink2))
                }
                Spacer(Modifier.width(10.dp))
                Text(summary, color = t.ink2, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            if (busiest || l.onLeave || l.marks.isNotEmpty()) {
                FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (busiest) Tag("Busiest", t.accent, t.accentSoft)
                    if (l.onLeave) Tag("On leave", t.leaveInk, t.leave)
                    l.marks.forEach { Tag(it, t.holidayInk, t.holiday) }
                }
            }
            if (l.titles.isNotEmpty()) Muted(l.titles.joinToString(" · "), Modifier.padding(top = 4.dp), size = 12, maxLines = 2)
        }
    }
}
