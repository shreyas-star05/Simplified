@file:OptIn(ExperimentalLayoutApi::class)

package com.simplified.app.ui.calendar

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.simplified.app.ui.components.Ic
import com.simplified.app.ui.components.Tag
import com.simplified.app.ui.components.priorityColor
import com.simplified.app.ui.components.rememberTick
import com.simplified.app.ui.theme.LocalTones
import com.simplified.app.ui.theme.LocalUi
import com.simplified.core.AgendaRow
import com.simplified.core.AppData
import com.simplified.core.Dates
import com.simplified.core.ItemType
import com.simplified.core.LayerEntry
import com.simplified.core.LayerKind
import com.simplified.core.Priority
import com.simplified.core.Recurrence
import com.simplified.core.Source
import java.time.LocalDate

/** One line in the day panel or the agenda: time on the left, the item, and a tick box for tasks. */
@Composable
fun EntryRow(row: AgendaRow, data: AppData, onOpen: () -> Unit, onToggle: () -> Unit) {
    val t = LocalTones.current
    val ui = LocalUi.current
    val s = data.settings
    val tick = rememberTick()
    val title: String
    val meta = ArrayList<String>()
    val color: Color
    var done = false
    var isTask = false
    var tentative = false
    var emoji = ""
    var timeText: Pair<String, String>? = null
    var sideLabel = ""
    var claude = false
    var priority = Priority.NONE
    when (row) {
        is AgendaRow.Entry -> {
            val it = row.occ.item
            val cat = data.category(it.category)
            title = it.title
            emoji = it.emoji
            color = t.cat(cat.color)
            isTask = it.type == ItemType.TASK
            done = isTask && it.isDoneOn(row.date)
            tentative = it.tentative
            claude = it.source == Source.CLAUDE
            priority = it.priority
            val shown = row.shownTime()
            if (shown != null) timeText = Dates.timeParts(shown, s.use24h)
            sideLabel = when {
                row.milestonesToday != null && shown == null -> "Today"
                row.occ.isSpan && row.date == row.occ.end && it.endTime != null -> "Till"
                row.occ.isSpan && row.date != row.occ.start -> "Ongoing"
                it.type == ItemType.NOTE -> "Note"
                else -> "All day"
            }
            if (row.occ.isSpan && row.date == row.occ.end && it.endTime != null) timeText = Dates.timeParts(it.endTime!!, s.use24h)
            row.milestonesToday?.let { ms -> meta += ms.joinToString(", ") { m -> (m.time?.let { tm -> Dates.time(tm, s.use24h) + " " } ?: "") + m.label } }
            meta += cat.name
            if (it.repeat.isRepeating) meta += Recurrence.describe(it.repeat, it.date)
            if (row.occ.isSpan) meta += "${Dates.shortDay(row.occ.start)} → ${Dates.shortDay(row.occ.end)}"
            else if (it.time != null && it.endTime != null) meta += "till ${Dates.time(it.endTime!!, s.use24h)}"
            if (it.reminders.isNotEmpty()) meta += "🔔"
        }
        is AgendaRow.Task -> {
            val l = row.due.list
            val task = row.due.task
            val cat = data.category(l.category)
            title = task.text
            color = t.cat(cat.color)
            isTask = true
            done = task.done
            priority = task.priority
            emoji = l.emoji
            sideLabel = "Due"
            task.dueTime?.let { timeText = Dates.timeParts(it, s.use24h) }
            meta += l.title
            if (task.section.isNotEmpty()) meta += task.section
        }
    }
    val overdue = isTask && !done && row.date.isBefore(LocalDate.now())
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(ui.cornerSm)).clickable(onClick = onOpen).padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.width(62.dp).padding(top = 1.dp)) {
            val tt = timeText
            if (tt != null) {
                Text(tt.first, color = t.ink, fontFamily = ui.wide, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, maxLines = 1)
                if (tt.second.isNotEmpty() || sideLabel == "Till") Text(if (sideLabel == "Till") "till ${tt.second}".trim() else tt.second, color = t.ink2, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            } else {
                Text(sideLabel, color = t.ink2, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 2.dp))
            }
        }
        Box(Modifier.padding(top = 3.dp).width(3.dp).height(36.dp).clip(RoundedCornerShape(2.dp)).background(color))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val pc = if (done) null else priorityColor(priority)
                if (pc != null) { Box(Modifier.size(8.dp).clip(CircleShape).background(pc)); Spacer(Modifier.width(7.dp)) }
                if (emoji.isNotEmpty()) { Text(emoji, fontSize = 15.sp); Spacer(Modifier.width(6.dp)) }
                Text(
                    title, color = if (done) t.ink3 else t.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    textDecoration = if (done) TextDecoration.LineThrough else null, fontStyle = if (tentative) FontStyle.Italic else null,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (overdue) Tag("Overdue", t.danger, t.holiday)
                if (tentative) Tag("Tentative")
                if (claude) Tag("via Claude", t.accent, t.accentSoft)
                Text(meta.joinToString(" · "), color = t.ink2, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (isTask) {
            Spacer(Modifier.width(6.dp))
            CheckCircle(done, color) { tick(); onToggle() }
        }
    }
}

@Composable
fun CheckCircle(done: Boolean, color: Color, onClick: () -> Unit) {
    val t = LocalTones.current
    val bg by animateColorAsState(if (done) color else Color.Transparent, label = "check")
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(24.dp).clip(CircleShape).background(bg).border(2.dp, if (done) color else t.ink3, CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (done) Icon(Ic.Check, "Done", tint = Color.White, modifier = Modifier.size(16.dp)) }
    }
}

/** Holiday, office holiday, season and goal labels for a day. */
@Composable
fun LayerChips(layers: List<LayerEntry>, onLeave: Boolean, onClick: (LayerEntry) -> Unit) {
    val t = LocalTones.current
    if (layers.isEmpty() && !onLeave) return
    FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        if (onLeave) LayerPill("On leave", t.leaveInk, t.leave) {}
        layers.forEach { l ->
            val (fg, bg) = when (l.kind) {
                LayerKind.HOLIDAY, LayerKind.OFFICE -> t.holidayInk to t.holiday
                LayerKind.SEASON -> t.ink2 to t.sunken
                LayerKind.GOAL -> t.ink to t.sunken
            }
            val prefix = when (l.kind) { LayerKind.GOAL -> "◆ "; LayerKind.SEASON -> "▬ "; LayerKind.OFFICE -> "Office · "; else -> "" }
            LayerPill(prefix + l.title + if (l.note.isNotEmpty()) " (${l.note})" else "", fg, bg) { onClick(l) }
        }
    }
}

@Composable
private fun LayerPill(text: String, fg: Color, bg: Color, onClick: () -> Unit) {
    Text(
        text, color = fg, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(end = 6.dp, bottom = 6.dp).clip(RoundedCornerShape(50)).background(bg).clickable(onClick = onClick)
            .heightIn(min = 28.dp).padding(horizontal = 11.dp, vertical = 5.dp),
    )
}
