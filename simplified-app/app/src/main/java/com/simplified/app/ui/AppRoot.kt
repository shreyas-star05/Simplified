package com.simplified.app.ui

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.simplified.app.SimplifiedApp
import com.simplified.app.security.AppLock
import com.simplified.app.ui.calendar.CalendarScreen
import com.simplified.app.ui.components.Ic
import com.simplified.app.ui.components.rememberTick
import com.simplified.app.ui.editor.ItemEditor
import com.simplified.app.ui.lists.ListDetail
import com.simplified.app.ui.lists.ListDialog
import com.simplified.app.ui.lists.ListsScreen
import com.simplified.app.ui.more.AboutPage
import com.simplified.app.ui.more.BackupScreen
import com.simplified.app.ui.more.CategoriesScreen
import com.simplified.app.ui.more.ClaudeLinkScreen
import com.simplified.app.ui.more.CustomizeScreen
import com.simplified.app.ui.more.ExportScreen
import com.simplified.app.ui.more.ImportScreen
import com.simplified.app.ui.more.LayerEditor
import com.simplified.app.ui.more.LayersScreen
import com.simplified.app.ui.more.MoreScreen
import com.simplified.app.ui.more.PrivacyPage
import com.simplified.app.ui.more.RemindersPage
import com.simplified.app.ui.onboarding.LockScreen
import com.simplified.app.ui.onboarding.Onboarding
import com.simplified.app.ui.theme.LocalTones
import com.simplified.app.ui.theme.SimplifiedTheme
import com.simplified.app.ui.timeline.TimelineScreen
import com.simplified.app.ui.today.TodayScreen
import com.simplified.core.AppData
import com.simplified.core.Dates
import com.simplified.core.ItemType
import com.simplified.core.LayerEntry
import com.simplified.core.Settings
import com.simplified.core.TaskList
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

@Composable
fun AppRoot(app: SimplifiedApp, pendingShare: MutableState<String?>, pendingDate: MutableState<LocalDate?>, pendingToday: MutableState<LocalDate?>) {
    val store = app.store
    val data by store.data.collectAsState()
    val loaded by store.loaded.collectAsState()
    SimplifiedTheme(data.settings) {
        CompositionLocalProvider(LocalStore provides store) {
            val t = LocalTones.current
            val ctx = LocalContext.current
            LaunchedEffect(data.settings.blockScreenshots) {
                val w = (ctx as? Activity)?.window ?: return@LaunchedEffect
                if (data.settings.blockScreenshots) w.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
                else w.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            Box(Modifier.fillMaxSize().background(t.bg)) {
                when {
                    !loaded -> {}
                    data.settings.appLock && AppLock.locked -> {
                        val activity = ctx as? FragmentActivity
                        LaunchedEffect(Unit) { if (AppLock.autoPrompt && activity != null) AppLock.prompt(activity) }
                        LockScreen(AppLock.message) { activity?.let { AppLock.prompt(it) } }
                    }
                    !data.settings.onboarded -> Onboarding(app)
                    else -> Main(app, data, pendingShare, pendingDate, pendingToday)
                }
            }
        }
    }
}

@Composable
private fun Main(app: SimplifiedApp, data: AppData, pendingShare: MutableState<String?>, pendingDate: MutableState<LocalDate?>, pendingToday: MutableState<LocalDate?>) {
    val store = app.store
    val t = LocalTones.current
    var today by remember { mutableStateOf(LocalDate.now()) }
    val nav = remember { app.nav }
    val cal = remember { app.calState(data.settings.defaultView) }
    val snackHost = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var newList by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            val n = LocalDate.now()
            if (n != today) {
                // At midnight the Today screen follows along if it was showing the old today.
                if (app.today.selected == today) app.today.selected = n
                today = n
            }
        }
    }

    val actions = remember(nav, cal, store) {
        object : Actions {
            override fun newItem(date: LocalDate, time: LocalTime?, multiDay: Boolean, type: ItemType) = nav.push(Overlay.EditItem(null, date, time, type, multiDay))
            override fun openItem(id: String, date: LocalDate) = nav.push(Overlay.EditItem(id, date))
            override fun toggleItem(id: String, date: LocalDate) = store.toggleDone(id, date)
            override fun openList(id: String) = nav.push(Overlay.ListDetail(id))
            override fun newList() { newList = true }
            override fun toggleTask(listId: String, taskId: String) = store.toggleTask(listId, taskId)
            override fun openLayer(layer: LayerEntry) = nav.push(Overlay.EditLayer(layer.id, layer.kind, layer.date))
            override fun settings(f: (Settings) -> Settings) = store.settings(f)
            override fun go(o: Overlay) = nav.push(o)
            override fun back() = nav.pop()
            override fun snack(msg: String, undo: (() -> Unit)?) {
                scope.launch {
                    snackHost.currentSnackbarData?.dismiss()
                    val r = snackHost.showSnackbar(msg, actionLabel = if (undo != null) "Undo" else null, duration = SnackbarDuration.Short)
                    if (r == SnackbarResult.ActionPerformed) undo?.invoke()
                }
            }
            override fun showOnCalendar(d: LocalDate) {
                nav.stack.clear()
                nav.tab = Tab.CALENDAR
                cal.jumpTo(d)
            }
            override fun shiftItem(id: String, startDays: Int, endDays: Int) {
                val it = store.data.value.item(id) ?: return
                val newStart = it.date.plusDays(startDays.toLong())
                val oldEnd = it.endDate ?: it.date
                var newEnd: LocalDate? = oldEnd.plusDays(endDays.toLong())
                if (newEnd != null && newEnd <= newStart) newEnd = if (it.endDate == null) null else newStart.plusDays(1)
                val moved = it.copy(
                    date = newStart, endDate = if (it.endDate == null && startDays == endDays) null else newEnd,
                    milestones = if (startDays == endDays) it.milestones.map { m -> m.copy(date = m.date.plusDays(startDays.toLong())) } else it.milestones,
                )
                store.upsertItem(moved)
                snack(if (startDays == endDays) "Moved to ${Dates.shortDay(moved.date)}" else "Now ends ${Dates.shortDay(moved.endDate ?: moved.date)}") { store.upsertItem(it) }
            }
        }
    }

    LaunchedEffect(pendingShare.value) {
        val text = pendingShare.value ?: return@LaunchedEffect
        pendingShare.value = null
        nav.push(Overlay.Import(text))
    }
    LaunchedEffect(pendingDate.value) {
        val d = pendingDate.value ?: return@LaunchedEffect
        pendingDate.value = null
        nav.stack.clear()
        nav.tab = Tab.CALENDAR
        cal.jumpTo(d)
    }
    LaunchedEffect(pendingToday.value) {
        val d = pendingToday.value ?: return@LaunchedEffect
        pendingToday.value = null
        nav.stack.clear()
        nav.tab = Tab.TODAY
        app.today.selected = d
    }

    BackHandler(enabled = nav.stack.isNotEmpty()) { nav.pop() }
    val home = if (data.settings.startScreen == com.simplified.core.StartScreen.TODAY) Tab.TODAY else Tab.CALENDAR
    BackHandler(enabled = nav.stack.isEmpty() && nav.tab != home) { nav.tab = home }

    Box(Modifier.fillMaxSize()) {
        Crossfade(targetState = nav.tab, animationSpec = tween(180), label = "tabs") { tab ->
            when (tab) {
                Tab.TODAY -> TodayScreen(data, app.today, today, actions)
                Tab.CALENDAR -> CalendarScreen(data, cal, today, actions)
                Tab.TIMELINE -> TimelineScreen(data, today, actions)
                Tab.LISTS -> ListsScreen(data, today, actions)
                Tab.MORE -> MoreScreen(data, app, actions)
            }
        }
        if (nav.stack.isEmpty() && nav.tab in setOf(Tab.TODAY, Tab.CALENDAR, Tab.LISTS)) {
            val day = when (nav.tab) { Tab.TODAY -> app.today.selected; Tab.CALENDAR -> cal.selected; else -> today }
            MicButton({ nav.push(Overlay.Speak(maxOf(day, today))) }, Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 18.dp, bottom = 84.dp))
        }
        if (nav.stack.isEmpty()) {
            BottomBar(
                nav.tab, { nav.tab = it },
                onAdd = when (nav.tab) {
                    Tab.TODAY -> ({ actions.newItem(app.today.selected) })
                    Tab.CALENDAR -> ({ actions.newItem(cal.selected) })
                    Tab.TIMELINE -> ({ actions.newItem(maxOf(today, cal.selected), multiDay = true) })
                    Tab.LISTS -> ({ actions.newList() })
                    Tab.MORE -> null
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
        AnimatedContent(
            targetState = nav.top,
            transitionSpec = {
                if (targetState != null && (initialState == null || nav.stack.size > 1)) {
                    (slideInHorizontally(tween(260)) { it / 4 } + fadeIn(tween(200))) togetherWith fadeOut(tween(150))
                } else {
                    fadeIn(tween(150)) togetherWith (slideOutHorizontally(tween(220)) { it / 4 } + fadeOut(tween(200)))
                }
            },
            label = "overlay",
        ) { o ->
            if (o != null) Box(Modifier.fillMaxSize().background(t.bg)) { OverlayContent(o, app, data, today, actions) }
        }
        SnackbarHost(snackHost, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (nav.stack.isEmpty()) 92.dp else 16.dp)) { d ->
            Snackbar(d, shape = RoundedCornerShape(16.dp), containerColor = t.ink, contentColor = t.bg, actionColor = t.accent)
        }
    }
    if (newList) ListDialog(null, data, onDismiss = { newList = false }) { l: TaskList ->
        store.upsertList(l)
        nav.push(Overlay.ListDetail(l.id))
    }
}

@Composable
private fun OverlayContent(o: Overlay, app: SimplifiedApp, data: AppData, today: LocalDate, actions: Actions) {
    when (o) {
        is Overlay.EditItem -> ItemEditor(o, data, actions)
        is Overlay.ListDetail -> ListDetail(o.listId, data, today, actions)
        is Overlay.EditLayer -> LayerEditor(o, data, actions)
        is Overlay.Import -> ImportScreen(o.text, data, actions)
        Overlay.Customize -> CustomizeScreen(data, actions)
        Overlay.ClaudeLink -> ClaudeLinkScreen(data, app, actions)
        Overlay.Export -> ExportScreen(data, actions)
        Overlay.Backup -> BackupScreen(data, actions)
        Overlay.Categories -> CategoriesScreen(data, actions)
        Overlay.Layers -> LayersScreen(data, actions)
        Overlay.RemindersPage -> RemindersPage(data, actions)
        Overlay.Privacy -> PrivacyPage(data, actions)
        Overlay.About -> AboutPage(actions)
        is Overlay.Review -> com.simplified.app.ui.today.ReviewScreen(o.weekStart, data, today, actions)
        Overlay.LifeGrid -> com.simplified.app.ui.more.LifeScreen(data, today, actions)
        Overlay.WidgetPage -> com.simplified.app.ui.more.WidgetPage(data, actions)
        is Overlay.Speak -> com.simplified.app.ui.speak.SpeakScreen(o, data, today, actions)
    }
}

@Composable
private fun BottomBar(tab: Tab, onTab: (Tab) -> Unit, onAdd: (() -> Unit)?, modifier: Modifier = Modifier) {
    val t = LocalTones.current
    val tick = rememberTick()
    Row(modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).height(64.dp).shadow(10.dp, RoundedCornerShape(32.dp), clip = false)
                .clip(RoundedCornerShape(32.dp)).background(t.raised).border(1.dp, t.line, RoundedCornerShape(32.dp)).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(Tab.TODAY to (Ic.Home to "Today"), Tab.CALENDAR to (Ic.Calendar to "Calendar"), Tab.TIMELINE to (Ic.Timeline to "Timeline"), Tab.LISTS to (Ic.Lists to "Lists"), Tab.MORE to (Ic.More to "More"))
                .forEach { (tb, iconLabel) -> NavItem(iconLabel.first, iconLabel.second, tab == tb, Modifier.weight(1f).testTag("tab-${tb.name.lowercase()}")) { if (tab != tb) { tick(); onTab(tb) } } }
        }
        if (onAdd != null) {
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier.size(64.dp).shadow(10.dp, CircleShape, clip = false).clip(CircleShape).background(t.accent).clickable { tick(); onAdd() }.testTag("fab"),
                contentAlignment = Alignment.Center,
            ) { Icon(Ic.Add, "Add", tint = t.onAccent, modifier = Modifier.size(30.dp)) }
        }
    }
}

/** Speak tasks: sits above the + button. */
@Composable
private fun MicButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val t = LocalTones.current
    val tick = rememberTick()
    Box(
        modifier.size(56.dp).shadow(8.dp, CircleShape, clip = false).clip(CircleShape).background(t.ink).clickable { tick(); onClick() }.testTag("mic"),
        contentAlignment = Alignment.Center,
    ) { Icon(Ic.Mic, "Speak your tasks", tint = t.bg, modifier = Modifier.size(26.dp)) }
}

@Composable
private fun NavItem(icon: ImageVector, label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val t = LocalTones.current
    Column(
        modifier.height(56.dp).clip(RoundedCornerShape(28.dp)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        // The soft look uses a black pill for the selected tab, like a paper planner's tab divider.
        val pill = if (t.soft) t.ink else t.accentSoft
        val iconTint = if (t.soft) t.bg else t.accent
        Box(
            Modifier.height(30.dp).width(50.dp).clip(RoundedCornerShape(15.dp)).background(if (selected) pill else androidx.compose.ui.graphics.Color.Transparent),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, label, tint = if (selected) iconTint else t.ink2, modifier = Modifier.size(22.dp)) }
        Text(label, color = if (selected) t.ink else t.ink2, fontSize = 11.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
    }
}
