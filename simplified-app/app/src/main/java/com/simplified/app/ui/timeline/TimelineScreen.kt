package com.simplified.app.ui.timeline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.simplified.app.ui.Actions
import com.simplified.app.ui.components.Chip
import com.simplified.app.ui.components.Ic
import com.simplified.app.ui.components.IconBtn
import com.simplified.app.ui.components.Muted
import com.simplified.app.ui.components.Segmented
import com.simplified.app.ui.components.Title
import com.simplified.app.ui.components.rememberThud
import com.simplified.app.ui.components.rememberTick
import com.simplified.app.ui.theme.LocalTones
import com.simplified.app.ui.theme.LocalUi
import com.simplified.app.ui.theme.Tones
import com.simplified.core.AppData
import com.simplified.core.CalendarIndex
import com.simplified.core.Dates
import com.simplified.core.LineStyle
import com.simplified.core.TBar
import com.simplified.core.TBarKind
import com.simplified.core.TGroup
import com.simplified.core.TimelineGroup
import com.simplified.core.TimelineLayout
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.IsoFields
import kotlin.math.abs
import kotlin.math.roundToInt

private val ZOOMS = listOf(50f, 24f, 9f)

private data class Geo(val bar: TBar, val left: Float, val right: Float, val top: Float, val bottom: Float)

@Composable
fun TimelineScreen(data: AppData, today: LocalDate, actions: Actions) {
    val t = LocalTones.current
    val ui = LocalUi.current
    val s = data.settings
    val density = LocalDensity.current
    val tick = rememberTick()
    val thud = rememberThud()
    val rangeStart = remember(today) { today.minusDays(45).withDayOfMonth(1) }
    val rangeEnd = remember(today) { today.plusDays(330) }
    val days = (Dates.daysBetween(rangeStart, rangeEnd) + 1).toInt()
    var collapsed by remember { mutableStateOf(setOf<String>()) }
    val groups = remember(data, collapsed, rangeStart) { TimelineLayout.groups(data, rangeStart, rangeEnd, collapsed) }
    val index = remember(data, rangeStart) { CalendarIndex(data, rangeStart, rangeEnd) }
    var dayW by remember(s.timelineZoom) { mutableFloatStateOf(ZOOMS[s.timelineZoom.coerceIn(0, 2)]) }
    val dayPx = with(density) { dayW.dp.toPx() }
    var scrollX by remember { mutableFloatStateOf(-1f) }
    var viewW by remember { mutableFloatStateOf(0f) }
    val maxScroll = (days * dayPx - viewW).coerceAtLeast(0f)
    LaunchedEffect(viewW) {
        if (scrollX < 0f && viewW > 0f) scrollX = ((Dates.daysBetween(rangeStart, today) - 3) * dayPx).coerceIn(0f, maxScroll)
    }
    val latestDayPx by rememberUpdatedState(dayPx)
    val latestMax by rememberUpdatedState(maxScroll)
    val scrollState = rememberScrollableState { delta ->
        val old = scrollX
        scrollX = (scrollX - delta).coerceIn(0f, latestMax)
        old - scrollX
    }
    val tm = rememberTextMeasurer()

    val headerH = with(density) { 30.dp.toPx() }
    val laneH = with(density) { (ui.laneH * 2f).toPx() }
    val barH = with(density) { (ui.laneH * 1.45f).toPx() }
    val groupGap = with(density) { 8.dp.toPx() }
    val contentH = groups.sumOf { g -> (headerH + if (g.collapsed) 0f else g.lanes * laneH + groupGap).toDouble() }.toFloat()

    var drag by remember { mutableStateOf<Geo?>(null) }
    var dragDx by remember { mutableFloatStateOf(0f) }
    var resizing by remember { mutableStateOf(false) }

    fun geometry(): List<Geo> {
        val out = ArrayList<Geo>()
        var y = 0f
        for (g in groups) {
            y += headerH
            if (!g.collapsed) {
                for (b in g.bars) {
                    val top = y + b.lane * laneH + (laneH - barH) / 2f
                    out += Geo(b, b.x0 * latestDayPx - scrollX, b.x1 * latestDayPx - scrollX, top, top + barH)
                }
                y += g.lanes * laneH + groupGap
            }
        }
        return out
    }

    fun groupAt(yPos: Float): TGroup? {
        var y = 0f
        for (g in groups) {
            if (yPos >= y && yPos < y + headerH) return g
            y += headerH + if (g.collapsed) 0f else g.lanes * laneH + groupGap
        }
        return null
    }

    Column(Modifier.fillMaxSize().background(t.bg)) {
        Column(Modifier.statusBarsPadding().padding(horizontal = ui.pad).padding(top = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Title("Timeline", size = 30)
                    val first = rangeStart.plusDays((scrollX.coerceAtLeast(0f) / dayPx).toLong().coerceAtLeast(0))
                    val last = first.plusDays((viewW / dayPx).toLong())
                    Muted("${Dates.monthShort(first.monthValue)} ${first.dayOfMonth} – ${Dates.monthShort(last.monthValue)} ${last.dayOfMonth}, ${last.year}", size = 13)
                }
                IconBtn(Ic.Today, "Today", {
                    scrollX = ((Dates.daysBetween(rangeStart, today) - 3) * dayPx).coerceIn(0f, maxScroll)
                })
                IconBtn(if (collapsed.isEmpty()) Ic.Collapse else Ic.Expand, "Fold groups", {
                    collapsed = if (collapsed.isEmpty()) groups.map { it.key }.toSet() else emptySet()
                })
            }
            Spacer(Modifier.height(10.dp))
            Segmented(listOf("2 weeks", "Month", "Quarter"), ZOOMS.indexOfFirst { abs(it - dayW) < 0.5f }.let { if (it < 0) -1 else it }.coerceAtLeast(0), { i ->
                val centerDay = (scrollX + viewW / 2) / dayPx
                dayW = ZOOMS[i]
                val newPx = with(density) { dayW.dp.toPx() }
                scrollX = (centerDay * newPx - viewW / 2).coerceIn(0f, (days * newPx - viewW).coerceAtLeast(0f))
                actions.settings { it.copy(timelineZoom = i) }
            })
            Row(Modifier.padding(top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Group by", color = t.ink2, fontSize = 13.sp, modifier = Modifier.padding(end = 8.dp))
                listOf(TimelineGroup.CATEGORY to "Category", TimelineGroup.LIST to "List", TimelineGroup.NONE to "None").forEach { (g, label) ->
                    Chip(label, s.timelineGroup == g, { actions.settings { it.copy(timelineGroup = g) } }, modifier = Modifier.padding(end = 6.dp))
                }
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            LaunchedEffect(constraints.maxWidth) { viewW = constraints.maxWidth.toFloat() }
            Column(Modifier.fillMaxSize()) {
                // ---------- date scale
                Canvas(Modifier.fillMaxWidth().height(44.dp)) { drawScale(t, tm, rangeStart, today, dayPx, scrollX, index) }
                Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
                // ---------- bars
                Box(
                    Modifier.weight(1f).fillMaxWidth()
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                do {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (event.changes.count { it.pressed } >= 2) {
                                        val z = event.calculateZoom()
                                        val c = event.calculateCentroid(useCurrent = true)
                                        if (z != 1f && c.x.isFinite()) {
                                            val focusDay = (scrollX + c.x) / latestDayPx
                                            val newW = (dayW * z).coerceIn(5f, 90f)
                                            dayW = newW
                                            val newPx = newW.dp.toPx()
                                            scrollX = (focusDay * newPx - c.x).coerceIn(0f, (days * newPx - viewW).coerceAtLeast(0f))
                                        }
                                        event.changes.forEach { it.consume() }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }
                        .scrollable(scrollState, Orientation.Horizontal),
                ) {
                    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 120.dp)) {
                        Canvas(
                            Modifier.fillMaxWidth().height(with(density) { contentH.toDp() }.coerceAtLeast(200.dp))
                                .pointerInput(groups, dayPx) {
                                    detectTapGestures { pos ->
                                        val hit = geometry().lastOrNull { pos.y in (it.top - 6f)..(it.bottom + 6f) && pos.x in (it.left - 10f)..(maxOf(it.right, it.left + 24f) + 10f) }
                                        if (hit != null) {
                                            tick()
                                            when {
                                                hit.bar.itemId != null -> actions.openItem(hit.bar.itemId!!, hit.bar.occStart ?: today)
                                                hit.bar.listId != null -> actions.openList(hit.bar.listId!!)
                                            }
                                        } else {
                                            groupAt(pos.y)?.let { g -> tick(); collapsed = if (g.key in collapsed) collapsed - g.key else collapsed + g.key }
                                        }
                                    }
                                }
                                .pointerInput(groups, dayPx) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { pos ->
                                            val hit = geometry().lastOrNull {
                                                it.bar.itemId != null && (it.bar.kind == TBarKind.SPAN || it.bar.kind == TBarKind.SINGLE) &&
                                                    pos.y in (it.top - 6f)..(it.bottom + 6f) && pos.x in (it.left - 10f)..(maxOf(it.right, it.left + 24f) + 10f)
                                            }
                                            if (hit != null) {
                                                thud()
                                                drag = hit
                                                dragDx = 0f
                                                resizing = hit.bar.kind == TBarKind.SPAN && pos.x > hit.right - 18.dp.toPx()
                                            }
                                        },
                                        onDrag = { change, amount ->
                                            if (drag != null) {
                                                change.consume()
                                                val before = (dragDx / latestDayPx).roundToInt()
                                                dragDx += amount.x
                                                if ((dragDx / latestDayPx).roundToInt() != before) tick()
                                            }
                                        },
                                        onDragEnd = {
                                            val g = drag
                                            if (g != null) {
                                                val daysMoved = (dragDx / latestDayPx).roundToInt()
                                                if (daysMoved != 0 && g.bar.itemId != null) {
                                                    actions.shiftItem(g.bar.itemId!!, if (resizing) 0 else daysMoved, daysMoved)
                                                }
                                            }
                                            drag = null
                                            dragDx = 0f
                                        },
                                        onDragCancel = { drag = null; dragDx = 0f },
                                    )
                                },
                        ) {
                            drawColumns(t, rangeStart, today, dayPx, scrollX, index)
                            var y = 0f
                            for (g in groups) {
                                drawGroupHeader(t, tm, g, y, headerH)
                                y += headerH
                                if (!g.collapsed) {
                                    for (b in g.bars) {
                                        val top = y + b.lane * laneH + (laneH - barH) / 2f
                                        val d = drag
                                        val shift = if (d != null && d.bar.key == b.key) ((dragDx / dayPx).roundToInt() * dayPx) else 0f
                                        val isDragged = d != null && d.bar.key == b.key
                                        val left = b.x0 * dayPx - scrollX + if (isDragged && !resizing) shift else 0f
                                        val right = b.x1 * dayPx - scrollX + if (isDragged) shift else 0f
                                        if (right < -200f || left > size.width + 200f) continue
                                        drawBar(t, tm, b, left, right, top, barH, s.lineStyle, dayPx, isDragged)
                                    }
                                    y += g.lanes * laneH + groupGap
                                }
                            }
                        }
                    }
                    if (groups.isEmpty()) {
                        Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Your plans, as bars", color = t.ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Muted("Anything that runs over several days (trips, leave, projects) shows here. Lists with due dates show as dotted lines. Tap + to add one.")
                        }
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawScale(t: Tones, tm: TextMeasurer, start: LocalDate, today: LocalDate, dayPx: Float, scrollX: Float, index: CalendarIndex) {
    val first = (scrollX / dayPx).toInt().coerceAtLeast(0)
    val count = (size.width / dayPx).toInt() + 2
    val monthStyle = TextStyle(color = t.ink, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
    val dayStyle = TextStyle(color = t.ink2, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
    // Month labels: pinned at the left for the month in view, then at each month start.
    val leftDate = start.plusDays(first.toLong())
    val pinned = tm.measure("${Dates.monthName(leftDate.monthValue)} ${leftDate.year}", monthStyle)
    var pinnedRight = 8.dp.toPx() + pinned.size.width
    for (i in first until first + count) {
        val d = start.plusDays(i.toLong())
        val x = i * dayPx - scrollX
        if (d.dayOfMonth == 1 && i != first) {
            drawLine(t.line, Offset(x, 0f), Offset(x, size.height), 1f)
            val l = tm.measure("${Dates.monthName(d.monthValue)}${if (d.monthValue == 1) " " + d.year else ""}", monthStyle)
            if (x > pinnedRight + 8f) drawText(l, topLeft = Offset(x + 6.dp.toPx(), 4.dp.toPx()))
            else pinnedRight = 0f
        }
        val info = index.day(d)
        if (dayPx >= 17.dp.toPx()) {
            val label = if (dayPx >= 34.dp.toPx()) "${Dates.dowNarrow(d.dayOfWeek)} ${d.dayOfMonth}" else d.dayOfMonth.toString()
            val color = when {
                d == today -> t.onAccent
                info.isHoliday -> t.holidayInk
                d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY -> t.ink3
                else -> t.ink2
            }
            val l = tm.measure(label, dayStyle.copy(color = color))
            val cx = x + dayPx / 2
            if (d == today) drawRoundRect(t.accent, Offset(cx - l.size.width / 2f - 5.dp.toPx(), 22.dp.toPx()), Size(l.size.width + 10.dp.toPx(), 18.dp.toPx()), CornerRadius(9.dp.toPx()))
            drawText(l, topLeft = Offset(cx - l.size.width / 2f, 31.dp.toPx() - l.size.height / 2f))
        } else if (d.dayOfWeek == DayOfWeek.MONDAY) {
            val wk = d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
            val l = tm.measure("W$wk", dayStyle)
            drawText(l, topLeft = Offset(x + 2.dp.toPx(), 31.dp.toPx() - l.size.height / 2f))
            if (d == today || (today.isAfter(d) && today.isBefore(d.plusDays(7)))) {
                val tx = Dates.daysBetween(start, today) * dayPx - scrollX + dayPx / 2
                drawCircle(t.accent, 3.dp.toPx(), Offset(tx, 41.dp.toPx()))
            }
        }
    }
    drawRect(t.bg, Offset.Zero, Size(pinnedRight.coerceAtLeast(0f) + 12.dp.toPx(), 20.dp.toPx()))
    drawText(pinned, topLeft = Offset(8.dp.toPx(), 4.dp.toPx()))
}

private fun DrawScope.drawColumns(t: Tones, start: LocalDate, today: LocalDate, dayPx: Float, scrollX: Float, index: CalendarIndex) {
    val first = (scrollX / dayPx).toInt().coerceAtLeast(0)
    val count = (size.width / dayPx).toInt() + 2
    for (i in first until first + count) {
        val d = start.plusDays(i.toLong())
        val x = i * dayPx - scrollX
        val info = index.day(d)
        val bg = when {
            info.isHoliday -> t.holiday.copy(alpha = if (t.dark) 0.6f else 0.8f)
            info.onLeave -> t.leave.copy(alpha = if (t.dark) 0.5f else 0.75f)
            d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY -> t.sunken.copy(alpha = if (t.dark) 0.5f else 0.55f)
            else -> null
        }
        if (bg != null) drawRect(bg, Offset(x, 0f), Size(dayPx, size.height))
        if (d.dayOfMonth == 1) drawLine(t.line, Offset(x, 0f), Offset(x, size.height), 1.5f)
    }
    val tx = Dates.daysBetween(start, today) * dayPx - scrollX + dayPx / 2
    drawLine(t.accent, Offset(tx, 0f), Offset(tx, size.height), 2.dp.toPx())
}

private fun DrawScope.drawGroupHeader(t: Tones, tm: TextMeasurer, g: TGroup, y: Float, h: Float) {
    val c = if (g.key.startsWith("cat:") || g.key.startsWith("list:")) t.cat(g.color) else t.ink2
    val label = (if (g.emoji.isNotEmpty()) g.emoji + "  " else "") + g.title + if (g.collapsed) "  ·  ${g.bars.size}" else ""
    val l = tm.measure(label, TextStyle(color = t.ink, fontSize = 12.sp, fontWeight = FontWeight.Bold))
    val x = 12.dp.toPx()
    val cy = y + h / 2f
    drawRoundRect(t.bg.copy(alpha = 0.92f), Offset(x - 6.dp.toPx(), cy - l.size.height / 2f - 3.dp.toPx()),
        Size(l.size.width + 26.dp.toPx(), l.size.height + 6.dp.toPx()), CornerRadius(8.dp.toPx()))
    drawCircle(c, 4.dp.toPx(), Offset(x + 2.dp.toPx(), cy))
    drawText(l, topLeft = Offset(x + 12.dp.toPx(), cy - l.size.height / 2f))
}

private fun DrawScope.drawBar(t: Tones, tm: TextMeasurer, b: TBar, left: Float, right: Float, top: Float, h: Float, style: LineStyle, dayPx: Float, lifted: Boolean) {
    val c = if (b.kind == TBarKind.GOAL || b.kind == TBarKind.SEASON) t.ink2 else t.cat(b.color)
    val cy = top + h / 2f
    val labelStyle = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold)
    fun labelRightOf(x: Float, text: String, color: Color = t.ink) {
        val l = tm.measure(text, labelStyle.copy(color = color), maxLines = 1, overflow = TextOverflow.Ellipsis, constraints = Constraints(maxWidth = (220.dp.toPx()).toInt()))
        drawText(l, topLeft = Offset(x + 6.dp.toPx(), cy - l.size.height / 2f))
    }
    val title = (if (b.emoji.isNotEmpty()) b.emoji + " " else "") + b.label
    when (b.kind) {
        TBarKind.SINGLE -> {
            drawCircle(c, 5.dp.toPx(), Offset(left, cy))
            if (b.done) drawCircle(t.bg, 2.dp.toPx(), Offset(left, cy))
            labelRightOf(left + 2.dp.toPx(), title, if (b.done) t.ink3 else t.ink)
        }
        TBarKind.GOAL -> {
            val r = 6.dp.toPx()
            val p = Path().apply { moveTo(left, cy - r); lineTo(left + r, cy); lineTo(left, cy + r); lineTo(left - r, cy); close() }
            drawPath(p, t.ink)
            labelRightOf(left + r, b.label)
        }
        TBarKind.SEASON -> {
            drawRoundRect(t.season.copy(alpha = 0.35f), Offset(left, top + h * 0.2f), Size((right - left).coerceAtLeast(2f), h * 0.6f), CornerRadius(h * 0.3f))
            clipRect(left = left.coerceAtLeast(0f), right = right, top = top, bottom = top + h) {
                val l = tm.measure(b.label, labelStyle.copy(color = t.ink2), maxLines = 1)
                drawText(l, topLeft = Offset(left.coerceAtLeast(0f) + 8.dp.toPx(), cy - l.size.height / 2f))
            }
        }
        TBarKind.LIST_SPAN -> {
            drawLine(c.copy(alpha = 0.55f), Offset(left, cy), Offset(right, cy), 2.5.dp.toPx())
            for (dot in b.dots) {
                val x = dot.x * dayPx - (b.x0 * dayPx - left)
                drawCircle(t.bg, 6.dp.toPx(), Offset(x, cy))
                if (dot.done) drawCircle(c, 4.5.dp.toPx(), Offset(x, cy))
                else drawCircle(c, 4.dp.toPx(), Offset(x, cy), style = Stroke(2.dp.toPx()))
                if (dayPx >= 30.dp.toPx()) {
                    val l = tm.measure(dot.label, TextStyle(color = t.ink2, fontSize = 9.sp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        constraints = Constraints(maxWidth = (dayPx * 3).toInt().coerceAtLeast(1)))
                    drawText(l, topLeft = Offset(x - l.size.width / 2f, cy + 7.dp.toPx()))
                }
            }
            val done = b.dots.count { it.done }
            labelRightOf(maxOf(right, left) + 4.dp.toPx(), "$title  $done/${b.dots.size}")
        }
        TBarKind.SPAN, TBarKind.TASK -> {
            val w = (right - left).coerceAtLeast(6.dp.toPx())
            val radius = CornerRadius(minOf(h / 2f, 8.dp.toPx()))
            val dash = if (b.tentative) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())) else null
            if (lifted) drawRoundRect(Color.Black.copy(alpha = 0.18f), Offset(left + 2.dp.toPx(), top + 3.dp.toPx()), Size(w, h), radius)
            val textColor: Color
            when (style) {
                LineStyle.OUTLINE -> {
                    drawRoundRect(t.bg, Offset(left, top), Size(w, h), radius)
                    drawRoundRect(c, Offset(left, top), Size(w, h), radius, style = Stroke(2.dp.toPx(), pathEffect = dash))
                    textColor = c
                }
                LineStyle.FILLED -> {
                    drawRoundRect(if (b.tentative) c.copy(alpha = 0.6f) else c, Offset(left, top), Size(w, h), radius)
                    textColor = Color.White
                }
                LineStyle.SOFT -> {
                    drawRoundRect(t.catSoft(b.color), Offset(left, top), Size(w, h), radius)
                    drawRoundRect(c.copy(alpha = 0.6f), Offset(left, top), Size(w, h), radius, style = Stroke(1.dp.toPx(), pathEffect = dash))
                    textColor = t.ink
                }
            }
            val inside = w > 56.dp.toPx()
            if (inside) {
                val x0 = left.coerceAtLeast(0f) + 8.dp.toPx()
                val maxW = (left + w - x0 - 8.dp.toPx()).toInt()
                if (maxW > 10) {
                    val l = tm.measure(title, labelStyle.copy(color = textColor), maxLines = 1, overflow = TextOverflow.Ellipsis, constraints = Constraints(maxWidth = maxW))
                    drawText(l, topLeft = Offset(x0, cy - l.size.height / 2f))
                }
            } else labelRightOf(left + w, title)
            var lastLabelEnd = Float.NEGATIVE_INFINITY
            for (dot in b.dots) {
                val x = dot.x * dayPx - (b.x0 * dayPx - left)
                drawCircle(t.bg, 5.dp.toPx(), Offset(x, top + h))
                drawCircle(c, 3.6.dp.toPx(), Offset(x, top + h))
                if (dayPx >= 22.dp.toPx() && dot.label.isNotEmpty()) {
                    val l = tm.measure(dot.label, TextStyle(color = t.ink2, fontSize = 9.sp, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        constraints = Constraints(maxWidth = (dayPx * 2.5f).toInt().coerceAtLeast(1)))
                    val lx = maxOf(x - l.size.width / 2f, lastLabelEnd + 4.dp.toPx())
                    if (lx <= x + 2.dp.toPx()) {
                        drawText(l, topLeft = Offset(lx, top + h + 4.dp.toPx()))
                        lastLabelEnd = lx + l.size.width
                    }
                }
            }
        }
    }
}
