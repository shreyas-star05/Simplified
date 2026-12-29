@file:OptIn(ExperimentalFoundationApi::class)

package com.simplified.app.ui.calendar

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.simplified.app.ui.Actions
import com.simplified.app.ui.CalState
import com.simplified.app.ui.components.Ic
import com.simplified.app.ui.components.IconBtn
import com.simplified.app.ui.components.Label
import com.simplified.app.ui.components.Tag
import com.simplified.app.ui.components.Title
import com.simplified.app.ui.components.rememberTick
import com.simplified.app.ui.theme.LocalTones
import com.simplified.app.ui.theme.LocalUi
import com.simplified.core.AgendaRow
import com.simplified.core.AppData
import com.simplified.core.CalendarIndex
import com.simplified.core.Dates
import com.simplified.core.ItemType
import com.simplified.core.MonthLayout
import com.simplified.core.WeekLayout
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

// ====================================================================== week / N days

@Composable
fun WeekView(data: AppData, cal: CalState, today: LocalDate, actions: Actions) {
    val s = data.settings
    val start = weekBlockStart(cal.selected, s)
    val density = LocalDensity.current
    val tick = rememberTick()
    var dragX by remember { mutableFloatStateOf(0f) }
    val swipeStep = s.weekDays.toLong()
    Box(
        Modifier.fillMaxSize().pointerInput(start, swipeStep) {
            detectHorizontalDragGestures(
                onDragEnd = {
                    val limit = with(density) { 70.dp.toPx() }
                    if (dragX < -limit) { tick(); cal.selected = cal.selected.plusDays(swipeStep) }
                    if (dragX > limit) { tick(); cal.selected = cal.selected.minusDays(swipeStep) }
                    dragX = 0f
                },
                onDragCancel = { dragX = 0f },
                onHorizontalDrag = { change, dx -> dragX += dx; change.consume() },
            )
        },
    ) {
        AnimatedContent(
            targetState = start,
            transitionSpec = {
                val forward = targetState > initialState
                (slideInHorizontally { w -> if (forward) w / 3 else -w / 3 } + fadeIn()) togetherWith (slideOutHorizontally { w -> if (forward) -w / 3 else w / 3 } + fadeOut())
            },
            label = "week",
        ) { st -> WeekBlock(data, st, cal, today, actions) }
    }
}

@Composable
private fun WeekBlock(data: AppData, start: LocalDate, cal: CalState, today: LocalDate, actions: Actions) {
    val t = LocalTones.current
    val ui = LocalUi.current
    val s = data.settings
    val n = s.weekDays
    val days = remember(start, n) { (0 until n).map { start.plusDays(it.toLong()) } }
    val index = remember(data, start, n) { CalendarIndex(data, start, start.plusDays(n - 1L)) }
    val strip = remember(index) { MonthLayout.row(start, n, index) }
    val allDay = remember(index) { WeekLayout.allDay(days, index) }
    val blocks = remember(index) { WeekLayout.blocks(days, index) }
    val gutter = 46.dp
    var hourH by remember(s.hourHeight) { mutableFloatStateOf(s.hourHeight.toFloat()) }
    val latestHourH by rememberUpdatedState(hourH)
    val startHour = s.dayStartHour.coerceIn(0, 22)
    val endHour = s.dayEndHour.coerceIn(startHour + 2, 24)
    val tm = rememberTextMeasurer()
    val scroll = rememberScrollState()
    val density = LocalDensity.current

    LaunchedEffect(start) {
        // Open near "now" on today's block, else at the start of the work band (or 8 AM).
        val focusMin = if (today in days) (java.time.LocalTime.now().hour - 1) * 60 else if (s.showWorkBand) s.workStartMin - 60 else 8 * 60
        val y = ((focusMin - startHour * 60).coerceAtLeast(0) / 60f) * with(density) { hourH.dp.toPx() }
        scroll.scrollTo(y.toInt())
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val colW = (maxWidth - gutter - 8.dp) / n
        Column(Modifier.fillMaxSize()) {
            // ---- day header
            Row(Modifier.fillMaxWidth().padding(end = 8.dp)) {
                Spacer(Modifier.width(gutter))
                days.forEach { d ->
                    val info = index.day(d)
                    val isToday = d == today
                    Column(
                        Modifier.width(colW).clip(RoundedCornerShape(10.dp)).clickable { cal.selected = d }.padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(Dates.dowShort(d.dayOfWeek).take(if (n > 7) 1 else 3), color = t.ink2, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Box(Modifier.size(28.dp).clip(CircleShape).background(if (isToday) t.accent else if (d == cal.selected) t.sunken else Color.Transparent), contentAlignment = Alignment.Center) {
                            Text(d.dayOfMonth.toString(), color = if (isToday) t.onAccent else if (info.isHoliday) t.holidayInk else t.ink,
                                fontFamily = ui.wide, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                        }
                    }
                }
            }
            // ---- all-day strip: holidays, leave, multi-day lines and all-day items
            val chipRows = allDay.maxOfOrNull { it.size.coerceAtMost(2) } ?: 0
            val stripH = (ui.laneH * strip.lanes + 17.dp * chipRows + 6.dp).coerceAtLeast(10.dp)
            Box(Modifier.fillMaxWidth().padding(start = gutter, end = 8.dp).height(stripH)) {
                Row(Modifier.fillMaxSize()) {
                    days.forEachIndexed { i, d ->
                        val info = index.day(d)
                        Column(
                            Modifier.width(colW).height(stripH).background(if (info.isHoliday) t.holiday else if (info.onLeave) t.leave else Color.Transparent)
                                .clickable { cal.selected = d },
                        ) {
                            Spacer(Modifier.height(ui.laneH * strip.lanes + 2.dp))
                            allDay[i].take(2).forEach { o ->
                                Text(
                                    o.item.title, color = t.ink, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 1.dp, vertical = 1.dp).fillMaxWidth().clip(RoundedCornerShape(4.dp))
                                        .background(t.catSoft(data.category(o.item.category).color)).clickable { actions.openItem(o.item.id, o.start) }
                                        .padding(horizontal = 3.dp, vertical = 1.dp),
                                )
                            }
                            if (allDay[i].size > 2) Text("+${allDay[i].size - 2}", color = t.ink2, fontSize = 9.5.sp, modifier = Modifier.padding(start = 3.dp))
                        }
                    }
                }
                if (strip.segments.isNotEmpty()) {
                    Canvas(Modifier.fillMaxSize()) {
                        val cw = size.width / n
                        val laneH = ui.laneH.toPx()
                        val barH = laneH - 3.dp.toPx()
                        for (seg in strip.segments) {
                            val c = t.cat(data.category(seg.occ.item.category).color)
                            val left = seg.x0 * cw + 2.dp.toPx()
                            val right = (seg.x1 * cw - 2.dp.toPx()).coerceAtLeast(left + 4.dp.toPx())
                            val top = seg.lane * laneH + 2.dp.toPx()
                            val dash = if (seg.occ.item.tentative) PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx())) else null
                            drawRoundRect(c, Offset(left, top), Size(right - left, barH), CornerRadius(barH / 2), style = Stroke(1.6.dp.toPx(), pathEffect = dash))
                            if (right - left > 30.dp.toPx() && (seg.startsHere || seg.x0 == 0f)) {
                                val layout = tm.measure(seg.occ.item.title, TextStyle(color = c, fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                    overflow = TextOverflow.Ellipsis, maxLines = 1, constraints = Constraints(maxWidth = (right - left - 10.dp.toPx()).toInt().coerceAtLeast(0)))
                                drawText(layout, topLeft = Offset(left + 5.dp.toPx(), top + (barH - layout.size.height) / 2))
                            }
                            for (dot in seg.dots) {
                                val center = Offset(dot.x * cw, top + 0.5.dp.toPx())
                                drawCircle(t.bg, 4.4.dp.toPx(), center)
                                drawCircle(c, 3.2.dp.toPx(), center)
                            }
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
            // ---- hour grid (pinch with two fingers to zoom)
            Box(
                Modifier.weight(1f).fillMaxWidth().pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var zoomed = false
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.count { it.pressed } >= 2) {
                                val z = event.calculateZoom()
                                if (z != 1f) {
                                    hourH = (latestHourH * z).coerceIn(28f, 160f)
                                    zoomed = true
                                }
                                event.changes.forEach { it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                        if (zoomed) actions.settings { it.copy(hourHeight = latestHourH.toInt()) }
                    }
                },
            ) {
                val totalH = (hourH * (endHour - startHour)).dp
                Box(Modifier.fillMaxSize().verticalScroll(scroll)) {
                    Box(
                        Modifier.fillMaxWidth().height(totalH + 24.dp).pointerInput(start, hourH, n) {
                            detectTapGestures { pos ->
                                val gx = gutter.toPx()
                                if (pos.x < gx) return@detectTapGestures
                                val col = ((pos.x - gx) / colW.toPx()).toInt().coerceIn(0, n - 1)
                                val minutes = startHour * 60 + (pos.y / hourH.dp.toPx() * 60).toInt()
                                val snapped = (minutes / 15) * 15
                                if (snapped in 0 until 24 * 60) actions.newItem(days[col], LocalTime.of(snapped / 60, snapped % 60))
                            }
                        },
                    ) {
                        Canvas(Modifier.fillMaxWidth().height(totalH)) {
                            val gx = gutter.toPx()
                            val cw = colW.toPx()
                            val hh = hourH.dp.toPx()
                            // work band
                            if (s.showWorkBand) days.forEachIndexed { i, d ->
                                if (d.dayOfWeek.value in s.workDays) {
                                    val y0 = ((s.workStartMin - startHour * 60) / 60f * hh).coerceAtLeast(0f)
                                    val y1 = ((s.workEndMin - startHour * 60) / 60f * hh).coerceAtMost(size.height)
                                    if (y1 > y0) drawRect(t.accent.copy(alpha = if (t.dark) 0.07f else 0.045f), Offset(gx + i * cw, y0), Size(cw, y1 - y0))
                                }
                            }
                            for (h in startHour..endHour) {
                                val y = (h - startHour) * hh
                                drawLine(t.line, Offset(gx, y), Offset(size.width, y), 1f)
                                if (h < endHour) {
                                    val label = tm.measure(hourLabel(h, s.use24h), TextStyle(color = t.ink3, fontSize = 10.sp, fontWeight = FontWeight.SemiBold))
                                    drawText(label, topLeft = Offset(gx - label.size.width - 6.dp.toPx(), y - label.size.height / 2f).let { if (h == startHour) it.copy(y = y + 2f) else it })
                                }
                            }
                            for (i in 0..n) drawLine(t.line, Offset(gx + i * cw, 0f), Offset(gx + i * cw, size.height), 1f)
                            if (s.showNowLine) {
                                val now = java.time.LocalTime.now()
                                val di = days.indexOf(today)
                                val mins = now.hour * 60 + now.minute
                                if (di >= 0 && mins >= startHour * 60 && mins <= endHour * 60) {
                                    val y = (mins - startHour * 60) / 60f * hh
                                    drawLine(t.accent, Offset(gx + di * cw, y), Offset(gx + (di + 1) * cw, y), 2.dp.toPx())
                                    drawCircle(t.accent, 4.dp.toPx(), Offset(gx + di * cw, y))
                                }
                            }
                        }
                        blocks.forEach { b ->
                            val item = b.occ.item
                            val cat = data.category(item.category)
                            val sMin = b.startMin.coerceIn(startHour * 60, endHour * 60)
                            val eMin = b.endMin.coerceIn(startHour * 60, endHour * 60)
                            if (eMin <= sMin && b.startMin >= endHour * 60) return@forEach
                            val top = ((sMin - startHour * 60) / 60f * hourH).dp
                            val height = (((eMin - sMin).coerceAtLeast(20)) / 60f * hourH).dp - 2.dp
                            val w = colW / b.cols
                            val c = t.cat(cat.color)
                            val done = item.type == ItemType.TASK && item.isDoneOn(b.occ.start)
                            Column(
                                Modifier.offset(x = gutter + colW * b.dayIndex + w * b.col + 1.dp, y = top + 1.dp)
                                    .size(w - 2.dp, height)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(t.catSoft(cat.color))
                                    .clickable { actions.openItem(item.id, b.occ.start) }
                                    .padding(start = 0.dp),
                            ) {
                                Row(Modifier.fillMaxSize()) {
                                    Box(Modifier.width(3.dp).fillMaxSize().background(c))
                                    Column(Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) {
                                        Text((if (item.emoji.isNotEmpty()) item.emoji + " " else "") + item.title, color = if (done) t.ink3 else t.ink,
                                            fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 13.sp)
                                        if (height > 34.dp) Text(Dates.time(item.time!!, s.use24h), color = t.ink2, fontSize = 9.5.sp, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun hourLabel(h: Int, use24h: Boolean): String = when {
    use24h -> "%02d".format(h % 24)
    h % 24 == 0 -> "12a"
    h == 12 -> "12p"
    h < 12 -> "${h}a"
    else -> "${h - 12}p"
}

// ====================================================================== agenda

@Composable
fun AgendaView(data: AppData, cal: CalState, today: LocalDate, actions: Actions) {
    val t = LocalTones.current
    val ui = LocalUi.current
    val from = today.minusDays(0)
    val to = today.plusDays(120)
    val index = remember(data, today) { CalendarIndex(data, from, to) }
    val overdue = remember(data, today) { overdueRows(data, today) }
    val days = remember(index) {
        generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }
            .map { d -> d to index.agendaRows(d).filter { r -> d == from || r !is AgendaRow.Entry || !r.isMiddleOfSpan || r.milestonesToday != null } }
            .filter { (d, rows) -> rows.isNotEmpty() || index.day(d).let { it.isHoliday || (it.onLeave && d == from) } }
            .toList()
    }
    val listState = rememberLazyListState()
    LaunchedEffect(cal.jumpTick) {
        val i = days.indexOfFirst { !it.first.isBefore(cal.selected) }
        if (i >= 0) listState.animateScrollToItem(i + (if (overdue.isNotEmpty()) 1 else 0))
    }
    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(start = ui.pad - 4.dp, end = ui.pad - 4.dp, bottom = 160.dp)) {
        if (overdue.isNotEmpty()) {
            item(key = "overdue") {
                Column(Modifier.padding(top = 6.dp)) {
                    Label("Overdue tasks · ${overdue.size}", Modifier.padding(start = 4.dp, bottom = 4.dp), color = t.danger)
                    overdue.forEach { r -> EntryRow(r, data, { openRow(r, actions) }, { toggleRow(r, actions) }) }
                }
            }
        }
        days.forEach { (d, rows) ->
            stickyHeader(key = "h$d") {
                Row(
                    Modifier.fillMaxWidth().background(t.bg).padding(top = 14.dp, bottom = 4.dp, start = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(Dates.relativeLabel(d, today), color = if (d == today) t.accent else t.ink, fontFamily = ui.wide, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                    if (d != today && d != today.plusDays(1)) Spacer(Modifier.width(0.dp))
                    else Text("  ${Dates.shortDay(d)}", color = t.ink3, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    val info = index.day(d)
                    if (info.isHoliday) Tag((info.holidays + info.office).first().title, t.holidayInk, t.holiday)
                    else if (info.onLeave) Tag("On leave", t.leaveInk, t.leave)
                }
            }
            item(key = "d$d") {
                Column {
                    rows.forEach { r -> EntryRow(r, data, { openRow(r, actions) }, { toggleRow(r, actions) }) }
                }
            }
        }
        if (days.isEmpty() && overdue.isEmpty()) {
            item { Text("Nothing in the next four months.", color = t.ink3, modifier = Modifier.padding(16.dp)) }
        }
    }
}

/** Open, one-off tasks whose day has passed, oldest first. */
fun overdueRows(data: AppData, today: LocalDate): List<AgendaRow> {
    val idx = CalendarIndex(data, today.minusDays(60), today.minusDays(1))
    val out = ArrayList<AgendaRow>()
    idx.occs.filter { it.item.type == ItemType.TASK && !it.item.repeat.isRepeating && !it.item.done }.distinctBy { it.key }
        .forEach { out += AgendaRow.Entry(it, it.end, null) }
    idx.dueTasks.filter { !it.second.task.done }.forEach { out += AgendaRow.Task(it.second, it.first) }
    return out.sortedBy { it.date }
}

// ====================================================================== year

@Composable
fun YearView(data: AppData, cal: CalState, today: LocalDate, onLife: () -> Unit = {}, onPick: (LocalDate) -> Unit) {
    val t = LocalTones.current
    val ui = LocalUi.current
    val year = cal.selected.year
    val index = remember(data, year) { CalendarIndex(data, LocalDate.of(year, 1, 1).minusDays(7), LocalDate.of(year, 12, 31).plusDays(7)) }
    val tm = rememberTextMeasurer()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = ui.pad).padding(bottom = 160.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Ic.Left, "Previous year", { cal.selected = cal.selected.minusYears(1) })
            Spacer(Modifier.weight(1f))
            Title(year.toString(), size = 22)
            Spacer(Modifier.weight(1f))
            IconBtn(Ic.Right, "Next year", { cal.selected = cal.selected.plusYears(1) })
        }
        Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Legend(t.accent.copy(alpha = 0.45f), "Busy")
            Legend(t.leave, "Leave")
            Legend(t.holiday, "Holiday")
            Spacer(Modifier.weight(1f))
            Text("Life grid", color = t.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onLife).testTag("open-life").padding(horizontal = 8.dp, vertical = 8.dp))
        }
        (1..12).chunked(3).forEach { months ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                months.forEach { mo ->
                    val ym = YearMonth.of(year, mo)
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(ui.cornerSm)).clickable { onPick(if (YearMonth.from(today) == ym) today else ym.atDay(1)) }.padding(4.dp)) {
                        Text(Dates.monthName(mo), color = if (YearMonth.from(today) == ym) t.accent else t.ink, fontFamily = ui.wide, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                        Spacer(Modifier.height(4.dp))
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val cell = maxWidth / 7
                            val start = MonthLayout.gridStart(year, mo, data.settings.weekStart)
                            val weeks = MonthLayout.weeksIn(year, mo, data.settings.weekStart)
                            Canvas(Modifier.fillMaxWidth().height(cell * weeks)) {
                                val c = size.width / 7f
                                for (w in 0 until weeks) for (dI in 0 until 7) {
                                    val d = start.plusDays((w * 7 + dI).toLong())
                                    if (d.monthValue != mo) continue
                                    val info = index.day(d)
                                    val tl = Offset(dI * c + 1f, w * c + 1f)
                                    val sz = Size(c - 2f, c - 2f)
                                    val bg = when {
                                        info.isHoliday -> t.holiday
                                        info.onLeave -> t.leave
                                        info.busyCount > 0 -> t.accent.copy(alpha = (0.12f + info.busyCount * 0.1f).coerceAtMost(0.6f))
                                        else -> t.sunken
                                    }
                                    drawRoundRect(bg, tl, sz, CornerRadius(c * 0.22f))
                                    if (d == today) drawRoundRect(t.ink, tl, sz, CornerRadius(c * 0.22f), style = Stroke(1.5.dp.toPx()))
                                    if (c > 14.dp.toPx()) {
                                        val l = tm.measure(d.dayOfMonth.toString(), TextStyle(color = if (info.isHoliday) t.holidayInk else t.ink2, fontSize = 7.5.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center))
                                        drawText(l, topLeft = Offset(tl.x + (sz.width - l.size.width) / 2, tl.y + (sz.height - l.size.height) / 2))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Legend(color: Color, text: String) {
    val t = LocalTones.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(color))
        Spacer(Modifier.width(5.dp))
        Text(text, color = t.ink2, fontSize = 12.sp)
    }
}
