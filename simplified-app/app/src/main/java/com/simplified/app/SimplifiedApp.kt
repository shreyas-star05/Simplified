package com.simplified.app

import android.app.Application
import com.simplified.app.data.Store
import com.simplified.app.reminders.ReminderScheduler
import com.simplified.app.sync.CalendarChangeJob
import com.simplified.app.sync.SyncEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class SimplifiedApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    lateinit var store: Store
        private set
    lateinit var sync: SyncEngine
        private set

    /** Screen state that should survive the activity being rebuilt. */
    val nav by lazy { com.simplified.app.ui.Nav() }
    private var cal: com.simplified.app.ui.CalState? = null
    fun calState(view: com.simplified.core.CalView): com.simplified.app.ui.CalState =
        cal ?: com.simplified.app.ui.CalState(java.time.LocalDate.now(), view).also { cal = it }

    val today by lazy { com.simplified.app.ui.TodayState(java.time.LocalDate.now()) }

    /** The tab a fresh launch opens on (Today or Calendar, from the settings). */
    fun homeTab(): com.simplified.app.ui.Tab =
        if (store.data.value.settings.startScreen == com.simplified.core.StartScreen.TODAY) com.simplified.app.ui.Tab.TODAY else com.simplified.app.ui.Tab.CALENDAR

    /** A new launch (not a rebuild of the same screen) starts on today, on the home tab. */
    fun freshStart(view: com.simplified.core.CalView) {
        nav.stack.clear()
        nav.tab = homeTab()
        today.selected = java.time.LocalDate.now()
        cal?.let {
            it.view = view
            it.showFilters = false
            it.jumpTo(java.time.LocalDate.now())
        }
    }

    @OptIn(FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        store = Store(this, appScope)
        sync = SyncEngine(this, store, appScope)
        ReminderScheduler.ensureChannel(this)
        store.load()
        appScope.launch {
            store.loaded.first { it }
            ReminderScheduler.reschedule(this@SimplifiedApp, store.data.value)
            if (com.simplified.app.widget.TodayWidget.ids(this@SimplifiedApp).isNotEmpty()) {
                com.simplified.app.widget.TodayWidget.refreshAll(this@SimplifiedApp)
                com.simplified.app.widget.TodayWidget.scheduleMidnight(this@SimplifiedApp)
            }
            if (store.data.value.settings.phoneLink) {
                CalendarChangeJob.schedule(this@SimplifiedApp)
                sync.requestSync("app start", 400)
            }
        }
        // Push app changes to the phone calendar shortly after they happen.
        appScope.launch {
            store.localChanges.debounce(900).collect { sync.requestSync("change in app", 0) }
        }
        // Re-plan reminders after any change, from the app or from the phone.
        appScope.launch {
            store.anyChanges.debounce(1200).collect { ReminderScheduler.reschedule(this@SimplifiedApp, store.data.value) }
        }
        // Keep the home-screen widget in step with every change.
        appScope.launch {
            store.anyChanges.debounce(400).collect { runCatching { com.simplified.app.widget.TodayWidget.refreshAll(this@SimplifiedApp) } }
        }
    }
}
