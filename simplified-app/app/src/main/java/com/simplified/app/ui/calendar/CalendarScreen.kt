@file:OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)

package com.simplified.app.ui.calendar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.simplified.app.ui.Actions
import com.simplified.app.ui.CalState
import com.simplified.app.ui.components.Chip
import com.simplified.app.ui.components.DatePickDialog
import com.simplified.app.ui.components.Ic
import com.simplified.app.ui.components.IconBtn
import com.simplified.app.ui.components.Segmented
import com.simplified.app.ui.components.Tag
import com.simplified.app.ui.components.Title
import com.simplified.app.ui.components.combinedClickableCompat
import com.simplified.app.ui.components.rememberThud
import com.simplified.app.ui.components.rememberTick
import com.simplified.app.ui.theme.LocalTones
import com.simplified.app.ui.theme.LocalUi
import com.simplified.app.ui.theme.Ui
import com.simplified.core.AgendaRow
import com.simplified.core.AppData
import com.simplified.core.CalView
import com.simplified.core.CalendarIndex
import com.simplified.core.DayInfo
import com.simplified.core.Dates
import com.simplified.core.ItemType
import com.simplified.core.LineStyle
import com.simplified.core.MonthLayout
import com.simplified.core.MonthStyle
import com.simplified.core.Settings
import com.simplified.core.WeekRow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.IsoFields

private const val CENTER = 1200

@Composable
fun CalendarScreen(data: AppData, cal: CalState, today: LocalDate, actions: Actions) {
    val t = LocalTones.current
    val ui = LocalUi.current
    val s = data.settings
    val base = remember { YearMonth.from(today) }
    val pager = rememberPagerState(initialPage = CENTER + monthsBetween(base, YearMonth.from(cal.selected))) { CENTER * 2 }
    var picking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(cal.jumpTick) {
        val target = CENTER + monthsBetween(base, YearMonth.from(cal.selected))
        if (pager.currentPage != target) pager.animateScrollToPage(target)
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.distinctUntilChanged().collect { p ->
            val ym = base.plusMonths((p - CENTER).toLong())
            if (YearMonth.from(cal.selected) != ym && cal.view == CalView.MONTH) {
                cal.selected = if (YearMonth.from(today) == ym) today else ym.atDay(1)
            }
        }
    }

    Column(Modifier.fillMaxSize().background(t.bg)) {
        // ---------- header
        Column(Modifier.statusBarsPadding().padding(horizontal = ui.pad).padding(top = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val shown = base.plusMonths((pager.currentPage - CENTER).toLong())
                val (big, small) = when (cal.view) {
                    CalView.MONTH -> Dates.monthName(shown.monthValue) to shown.year.toString()
                    CalView.WEEK -> {
                        val st = weekBlockStart(cal.selected, s)
                        val en = st.plusDays(s.weekDays - 1L)
                        (if (s.weekDays == 1) Dates.shortDay(st) else "${Dates.monthShort(st.monthValue)} ${st.dayOfMonth}–${if (en.month != st.month) Dates.monthShort(en.monthValue) + " " else ""}${en.dayOfMonth}") to en.year.toString()
                    }
                    CalView.AGENDA -> "Agenda" to ""
                    CalView.YEAR -> cal.selected.year.toString() to ""
                }
                Row(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { picking = true }.padding(vertical = 4.dp), verticalAlignment = Alignment.Bottom) {
                    Title(big, Modifier.weight(1f, fill = false), size = if (big.length > 10) 25 else 30)
                    if (small.isNotEmpty()) Text(" $small", color = t.ink3, fontFamily = ui.wide, fontWeight = FontWeight.Bold, fontSize = 20.sp,
                        maxLines = 1, softWrap = false, modifier = Modifier.padding(bottom = 2.dp))
                }
                TodayButton(today) { cal.jumpTo(today) }
                IconBtn(Ic.Filter, "Filters", { cal.showFilters = !cal.showFilters }, tint = if (cal.showFilters || s.hiddenCategories.isNotEmpty()) t.accent else t.ink)
            }
            Spacer(Modifier.height(10.dp))
            val views = listOf(CalView.MONTH, CalView.WEEK, CalView.AGENDA, CalView.YEAR)
            Segmented(listOf("Month", if (s.weekDays == 7) "Week" else "${s.weekDays} days", "Agenda", "Year"), views.indexOf(cal.view), { cal.view = views[it] })
            AnimatedVisibility(cal.showFilters, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                FilterBar(data, actions)
            }
            Spacer(Modifier.height(6.dp))
        }
        // ---------- body
        Box(Modifier.weight(1f)) {
            when (cal.view) {
                CalView.MONTH -> MonthView(data, cal, today, base, pager, actions)
                CalView.WEEK -> WeekView(data, cal, today, actions)
                CalView.AGENDA -> AgendaView(data, cal, today, actions)
                CalView.YEAR -> YearView(data, cal, today, onLife = { actions.go(com.simplified.app.ui.Overlay.LifeGrid) }) { d ->
                    cal.selected = d
                    cal.view = CalView.MONTH
                    scope.launch { pager.scrollToPage(CENTER + monthsBetween(base, YearMonth.from(d))) }
                }
            }
        }
    }
    if (picking) DatePickDialog(cal.selected, { cal.jumpTo(it) }, { picking = false })
}

private fun monthsBetween(a: YearMonth, b: YearMonth): Int = ((b.year - a.year) * 12 + (b.monthValue - a.monthValue))

fun weekBlockStart(selected: LocalDate, s: Settings): LocalDate =
    if (s.weekDays == 7) Dates.weekStartOf(selected, s.weekStart) else selected

@Composable
private fun TodayButton(today: LocalDate, onClick: () -> Unit) {
    val t = LocalTones.current
    val ui = LocalUi.current
    Box(
        Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(26.dp).clip(RoundedCornerShape(7.dp)).border(1.8.dp, t.ink, RoundedCornerShape(7.dp)), contentAlignment = Alignment.Center) {
            Text(today.dayOfMonth.toString(), color = t.ink, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, fontFamily = ui.wide)
        }
    }
}

@Composable
private fun FilterBar(data: AppData, actions: Actions) {
    val t = LocalTones.current
    val s = data.settings
    Column(Modifier.padding(top = 10.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            data.categories.filter { !it.hidden }.forEach { c ->
                val on = c.id !in s.hiddenCategories
                Chip(
                    c.name, on, { actions.settings { st -> st.copy(hiddenCategories = if (on) st.hiddenCategories + c.id else st.hiddenCategories - c.id) } },
                    dot = if (on) t.cat(c.color) else t.ink3,
                    onLongClick = { actions.settings { st -> st.copy(hiddenCategories = data.categories.map { it.id }.filter { it != c.id }.toSet()) } },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Holidays", s.showHolidays, { actions.settings { it.copy(showHolidays = !it.showHolidays) } }, dot = t.holidayInk)
            Chip("Office", s.showOffice, { actions.settings { it.copy(showOffice = !it.showOffice) } }, dot = t.holidayInk)
            Chip("Seasons", s.showSeasons, { actions.settings { it.copy(showSeasons = !it.showSeasons) } }, dot = t.season)
            Chip("Goals", s.showGoals, { actions.settings { it.copy(showGoals = !it.showGoals) } }, dot = t.ink)
            if (s.hiddenCategories.isNotEmpty()) Chip("Show all", false, { actions.settings { it.copy(hiddenCategories = emptySet()) } })
        }
    }
}

// ====================================================================== month

data class MonthMetrics(val headerH: Dp, val laneH: Dp, val chipH: Dp, val rowHeights: List<Dp>, val titles: Boolean, val maxChips: Int, val holidayH: Dp) {
    val total: Dp get() = rowHeights.fold(0.dp) { a, b -> a + b }
}

fun monthMetrics(rows: List<WeekRow>, index: CalendarIndex, s: Settings, ui: Ui, cellW: Dp): MonthMetrics {
    val titles = when (s.monthStyle) { MonthStyle.TITLES -> true; MonthStyle.DOTS -> false; MonthStyle.AUTO -> cellW >= 46.dp }
    val headerH = 28.dp
    val chipH = if (titles) (ui.chipText * 1.42f).dp else 9.dp
    val holidayH = 12.dp
    val heights = rows.map { r ->
        val infos = r.days.map { index.day(it) }
        val most = infos.maxOf { it.singles.size + it.tasks.size }
        val chips = if (titles) most.coerceAtMost(s.monthMaxItems) else if (most > 0) 1 else 0
        val hol = s.showHolidayNames && titles && infos.any { it.isHoliday }
        val h = headerH + ui.laneH * r.lanes + chipH * chips + (if (hol) holidayH else 0.dp) + 6.dp
        if (h < 56.dp) 56.dp else h
    }
    return MonthMetrics(headerH, ui.laneH, chipH, heights, titles, s.monthMaxItems, holidayH)
}

@Composable
private fun MonthView(
    data: AppData, cal: CalState, today: LocalDate, base: YearMonth,
    pager: androidx.compose.foundation.pager.PagerState, actions: Actions,
) {
    val t = LocalTones.current
    val ui = LocalUi.current
    val s = data.settings
    val tick = rememberTick()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val weekNumW = if (s.showWeekNumbers) 20.dp else 0.dp
        val gridW = maxWidth - ui.pad * 2 - weekNumW
        val cellW = gridW / 7
        val current = base.plusMonths((pager.currentPage - CENTER).toLong())
        val curMetrics = remember(data, current, cellW, ui) { metricsFor(data, current, ui, cellW) }
        val pagerH by animateDpAsState(curMetrics.total, label = "monthH")
        val selIndex = remember(data, cal.selected) { CalendarIndex(data, cal.selected, cal.selected) }
        val rows = remember(selIndex, cal.selected) { selIndex.agendaRows(cal.selected) }
        val info = remember(selIndex, cal.selected) { selIndex.day(cal.selected) }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 160.dp)) {
            item(key = "dow") {
                Row(Modifier.fillMaxWidth().padding(horizontal = ui.pad).padding(start = weekNumW, top = 4.dp, bottom = 4.dp)) {
                    (0 until 7).forEach { i ->
                        val dow = DayOfWeek.of(((s.weekStart - 1 + i) % 7) + 1)
                        val weekend = dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY
                        Text(Dates.dowShort(dow).take(3), Modifier.weight(1f), color = if (weekend && s.tintWeekends) t.ink3 else t.ink2,
                            fontSize = 11.5.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
            item(key = "grid") {
                HorizontalPager(
                    state = pager,
                    modifier = Modifier.fillMaxWidth().height(pagerH),
                    verticalAlignment = Alignment.Top,
                    beyondViewportPageCount = 1,
                ) { page ->
                    val ym = base.plusMonths((page - CENTER).toLong())
                    MonthPage(ym, data, cal.selected, today, cellW, weekNumW,
                        onDay = { d -> tick(); cal.selected = d },
                        onLong = { d -> cal.selected = d; actions.newItem(d) })
                }
            }
            item(key = "dayhead") {
                Row(Modifier.fillMaxWidth().padding(horizontal = ui.pad).padding(top = 18.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(Dates.longDay(cal.selected), color = t.ink, fontFamily = ui.wide, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp,
                        modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    when (cal.selected) {
                        today -> Tag("Today", t.onAccent, t.accent)
                        today.plusDays(1) -> Tag("Tomorrow")
                        else -> {}
                    }
                }
            }
            item(key = "daylayers") {
                Box(Modifier.padding(horizontal = ui.pad)) {
                    LayerChips(info.holidays + info.office + info.seasons + info.goals, info.onLeave) { actions.openLayer(it) }
                }
            }
            if (rows.isEmpty()) {
                item(key = "empty") {
                    Text("Nothing planned. Tap + or long-press a day to add.", color = t.ink3, fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = ui.pad, vertical = 14.dp))
                }
            }
            rows.forEachIndexed { i, r ->
                item(key = "row$i-${rowKey(r)}") {
                    Box(Modifier.padding(horizontal = ui.pad - 4.dp)) {
                        EntryRow(r, data, onOpen = { openRow(r, actions) }, onToggle = { toggleRow(r, actions) })
                    }
                }
            }
            item(key = "add") {
                Row(
                    Modifier.padding(horizontal = ui.pad, vertical = 8.dp).fillMaxWidth().height(48.dp).clip(RoundedCornerShape(ui.cornerSm))
                        .border(1.dp, t.line, RoundedCornerShape(ui.cornerSm)).clickable { actions.newItem(cal.selected) },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
                ) { Text("+  Add on ${Dates.shortDay(cal.selected)}", color = t.ink2, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp) }
            }
        }
    }
}

fun rowKey(r: AgendaRow): String = when (r) {
    is AgendaRow.Entry -> r.occ.key
    is AgendaRow.Task -> r.due.key
}

fun openRow(r: AgendaRow, actions: Actions) = when (r) {
    is AgendaRow.Entry -> actions.openItem(r.occ.item.id, r.occ.start)
    is AgendaRow.Task -> actions.openList(r.due.list.id)
}

fun toggleRow(r: AgendaRow, actions: Actions) = when (r) {
    is AgendaRow.Entry -> actions.toggleItem(r.occ.item.id, r.date)
    is AgendaRow.Task -> actions.toggleTask(r.due.list.id, r.due.task.id)
}

private fun monthIndex(data: AppData, ym: YearMonth): Pair<CalendarIndex, List<WeekRow>> {
    val s = data.settings
    val start = MonthLayout.gridStart(ym.year, ym.monthValue, s.weekStart)
    val weeks = MonthLayout.weeksIn(ym.year, ym.monthValue, s.weekStart)
    val index = CalendarIndex(data, start, start.plusDays(weeks * 7L - 1))
    return index to MonthLayout.rows(ym.year, ym.monthValue, index)
}

private fun metricsFor(data: AppData, ym: YearMonth, ui: Ui, cellW: Dp): MonthMetrics {
    val (index, rows) = monthIndex(data, ym)
    return monthMetrics(rows, index, data.settings, ui, cellW)
}

@Composable
fun MonthPage(ym: YearMonth, data: AppData, selected: LocalDate, today: LocalDate, cellW: Dp, weekNumW: Dp, onDay: (LocalDate) -> Unit, onLong: (LocalDate) -> Unit, maxRows: Int = Int.MAX_VALUE, firstRow: Int = 0) {
    val ui = LocalUi.current
    val t = LocalTones.current
    val built = remember(data, ym) { monthIndex(data, ym) }
    val (index, rows) = built
    val m = remember(built, cellW, ui) { monthMetrics(rows, index, data.settings, ui, cellW) }
    Column(Modifier.fillMaxWidth().padding(horizontal = ui.pad)) {
        rows.forEachIndexed { i, r ->
            if (i < firstRow || i >= firstRow + maxRows) return@forEachIndexed
            Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
            Row(Modifier.fillMaxWidth()) {
                if (weekNumW > 0.dp) {
                    Text(r.start.plus(3, java.time.temporal.ChronoUnit.DAYS).get(IsoFields.WEEK_OF_WEEK_BASED_YEAR).toString(),
                        Modifier.width(weekNumW).padding(top = 8.dp), color = t.ink3, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                }
                WeekRowView(r, index, ym, m.rowHeights[i] - 1.dp, m, selected, today, data, onDay, onLong)
            }
        }
    }
}

@Composable
private fun WeekRowView(
    row: WeekRow, index: CalendarIndex, ym: YearMonth, h: Dp, m: MonthMetrics, selected: LocalDate, today: LocalDate,
    data: AppData, onDay: (LocalDate) -> Unit, onLong: (LocalDate) -> Unit,
) {
    val t = LocalTones.current
    val ui = LocalUi.current
    val s = data.settings
    val tm = rememberTextMeasurer()
    val thud = rememberThud()
    Box(Modifier.fillMaxWidth().height(h)) {
        Row(Modifier.fillMaxSize()) {
            row.days.forEach { d ->
                DayCell(
                    d, index.day(d), d.monthValue == ym.monthValue, d == today, d == selected, row.lanes, m, data,
                    Modifier.weight(1f).fillMaxHeight(), { onDay(d) }, { thud(); onLong(d) },
                )
            }
        }
        if (row.segments.isNotEmpty()) {
            Canvas(Modifier.matchParentSize()) {
                val cw = size.width / 7f
                val laneH = m.laneH.toPx()
                val barH = (laneH - 3.dp.toPx()).coerceAtLeast(6.dp.toPx())
                val headerPx = m.headerH.toPx()
                for (seg in row.segments) {
                    val c = t.cat(data.category(seg.occ.item.category).color)
                    val left = seg.x0 * cw + if (seg.startsHere) 2.dp.toPx() else 0f
                    val right = (seg.x1 * cw - if (seg.endsHere) 2.dp.toPx() else 0f).coerceAtLeast(left + 4.dp.toPx())
                    val top = headerPx + seg.lane * laneH + (laneH - barH) / 2f
                    val r = CornerRadius(barH / 2f)
                    val rr = RoundRect(
                        left, top, right, top + barH,
                        topLeftCornerRadius = if (seg.startsHere) r else CornerRadius.Zero,
                        topRightCornerRadius = if (seg.endsHere) r else CornerRadius.Zero,
                        bottomRightCornerRadius = if (seg.endsHere) r else CornerRadius.Zero,
                        bottomLeftCornerRadius = if (seg.startsHere) r else CornerRadius.Zero,
                    )
                    val path = Path().apply { addRoundRect(rr) }
                    val dash = if (seg.occ.item.tentative) PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx())) else null
                    val textColor: Color
                    when (s.lineStyle) {
                        LineStyle.OUTLINE -> {
                            drawPath(path, c, style = Stroke(width = 1.6.dp.toPx(), pathEffect = dash))
                            textColor = c
                        }
                        LineStyle.FILLED -> {
                            drawPath(path, if (seg.occ.item.tentative) c.copy(alpha = 0.55f) else c)
                            textColor = Color.White
                        }
                        LineStyle.SOFT -> {
                            drawPath(path, c.copy(alpha = if (t.dark) 0.30f else 0.16f))
                            drawPath(path, c.copy(alpha = 0.7f), style = Stroke(width = 1.dp.toPx(), pathEffect = dash))
                            textColor = if (t.dark) Color.White else t.ink
                        }
                    }
                    val showLabel = (seg.startsHere || seg.x0 == 0f) && barH >= 11.dp.toPx() && (right - left) > 34.dp.toPx()
                    if (showLabel) {
                        val label = (if (seg.occ.item.emoji.isNotEmpty()) seg.occ.item.emoji + " " else "") + seg.occ.item.title
                        val maxW = (right - left - 9.dp.toPx() - seg.dots.size * 2f).toInt().coerceAtLeast(0)
                        val layout = tm.measure(
                            label, TextStyle(color = textColor, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = ui.body),
                            overflow = TextOverflow.Ellipsis, maxLines = 1, constraints = Constraints(maxWidth = maxW),
                        )
                        drawText(layout, topLeft = Offset(left + 5.dp.toPx(), top + (barH - layout.size.height) / 2f))
                    }
                    for (dot in seg.dots) {
                        val center = Offset(dot.x * cw, top + 0.5.dp.toPx())
                        drawCircle(t.bg, radius = 4.4.dp.toPx(), center = center)
                        drawCircle(c, radius = 3.2.dp.toPx(), center = center)
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    d: LocalDate, info: DayInfo, inMonth: Boolean, isToday: Boolean, isSelected: Boolean, lanes: Int, m: MonthMetrics, data: AppData,
    modifier: Modifier, onClick: () -> Unit, onLong: () -> Unit,
) {
    val t = LocalTones.current
    val ui = LocalUi.current
    val s = data.settings
    val weekend = d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY
    val busy = info.busyCount
    val bg = when {
        info.isHoliday -> t.holiday
        info.onLeave -> t.leave
        s.busyHeatmap && busy > 0 -> t.accent.copy(alpha = (0.05f + 0.05f * busy).coerceAtMost(0.28f))
        else -> Color.Transparent
    }
    val numberColor = when {
        isToday -> t.onAccent
        info.isHoliday -> t.holidayInk
        weekend && s.tintWeekends -> t.ink3
        else -> t.ink
    }
    Box(modifier.background(bg).combinedClickableCompat(onClick, onLong)) {
        if (isSelected) Box(Modifier.matchParentSize().padding(2.dp).border(1.6.dp, t.ink, RoundedCornerShape(ui.cornerSm)))
        Column(Modifier.fillMaxSize().alpha(if (inMonth) 1f else 0.36f)) {
            Box(Modifier.fillMaxWidth().height(m.headerH), contentAlignment = Alignment.Center) {
                Box(Modifier.size(24.dp).clip(CircleShape).background(if (isToday) t.accent else Color.Transparent), contentAlignment = Alignment.Center) {
                    Text(d.dayOfMonth.toString(), color = numberColor, fontSize = 13.sp, fontWeight = if (isToday) FontWeight.ExtraBold else FontWeight.Bold, fontFamily = ui.wide)
                }
                if (info.goals.isNotEmpty()) {
                    Box(Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 5.dp).size(6.dp).rotate(45f).background(t.ink, RoundedCornerShape(1.dp)))
                }
            }
            if (info.seasons.isNotEmpty()) {
                Box(Modifier.fillMaxWidth().height(2.dp).background(t.season))
            }
            Spacer(Modifier.height(m.laneH * lanes - if (info.seasons.isNotEmpty()) 2.dp else 0.dp))
            val chips = info.singles.size + info.tasks.size
            if (m.titles) {
                val shown = if (chips > m.maxChips) m.maxChips - 1 else chips
                var n = 0
                for (o in info.singles) {
                    if (n >= shown) break
                    val it = o.item
                    val done = it.type == ItemType.TASK && it.isDoneOn(d)
                    CellChip((if (it.emoji.isNotEmpty()) it.emoji + " " else "") + it.title, t.cat(data.category(it.category).color), done, it.tentative, m.chipH, ui.chipText)
                    n++
                }
                for (task in info.tasks) {
                    if (n >= shown) break
                    CellChip(task.task.text, t.cat(data.category(task.list.category).color), task.task.done, false, m.chipH, ui.chipText)
                    n++
                }
                if (chips > shown) Text("+${chips - shown}", color = t.ink2, fontSize = ui.chipText.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 3.dp).height(m.chipH))
            } else if (chips > 0) {
                Row(Modifier.fillMaxWidth().height(m.chipH), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    info.singles.take(4).forEach { o -> Box(Modifier.padding(horizontal = 1.dp).size(5.dp).clip(CircleShape).background(t.cat(data.category(o.item.category).color))) }
                }
            }
            Spacer(Modifier.weight(1f))
            if (s.showHolidayNames && m.titles && info.isHoliday) {
                Text((info.holidays + info.office).first().title, color = t.holidayInk, fontSize = 8.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 3.dp).height(m.holidayH))
            }
        }
    }
}

@Composable
private fun CellChip(text: String, color: Color, done: Boolean, tentative: Boolean, h: Dp, size: Float) {
    val t = LocalTones.current
    Row(Modifier.fillMaxWidth().height(h).padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(2.5.dp).fillMaxHeight(0.72f).clip(RoundedCornerShape(1.dp)).background(color))
        Spacer(Modifier.width(3.dp))
        Text(
            text, color = if (done) t.ink3 else t.ink, fontSize = size.sp, lineHeight = (size * 1.2f).sp, maxLines = 1, overflow = TextOverflow.Clip,
            fontWeight = FontWeight.Medium, textDecoration = if (done) TextDecoration.LineThrough else null,
            modifier = Modifier.alpha(if (tentative) 0.6f else 1f),
        )
    }
}
