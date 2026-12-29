package com.simplified.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.simplified.app.data.Store
import com.simplified.core.CalView
import com.simplified.core.ItemType
import com.simplified.core.LayerEntry
import com.simplified.core.LayerKind
import com.simplified.core.Settings
import java.time.LocalDate
import java.time.LocalTime

enum class Tab { TODAY, CALENDAR, TIMELINE, LISTS, MORE }

sealed interface Overlay {
    data class EditItem(
        val itemId: String?,
        val date: LocalDate,
        val time: LocalTime? = null,
        val type: ItemType = ItemType.EVENT,
        val multiDay: Boolean = false,
    ) : Overlay
    data class ListDetail(val listId: String) : Overlay
    data class EditLayer(val layerId: String?, val kind: LayerKind, val date: LocalDate) : Overlay
    data object Customize : Overlay
    data object ClaudeLink : Overlay
    data object Export : Overlay
    data class Import(val text: String = "") : Overlay
    data object Backup : Overlay
    data object Categories : Overlay
    data object Layers : Overlay
    data object RemindersPage : Overlay
    data object Privacy : Overlay
    data object About : Overlay
    /** The Friday review of the week starting on [weekStart]. */
    data class Review(val weekStart: LocalDate) : Overlay
    data object WidgetPage : Overlay
    /** Your life in weeks. */
    data object LifeGrid : Overlay
    /** Speak (or type) tasks in one go. Tasks with no day said go to [day]; [text] skips the listening. */
    data class Speak(val day: LocalDate, val text: String = "") : Overlay
}

class Nav {
    var tab by mutableStateOf(Tab.CALENDAR)
    val stack = mutableStateListOf<Overlay>()
    val top: Overlay? get() = stack.lastOrNull()
    fun push(o: Overlay) { stack.add(o) }
    fun pop() { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }
    fun replaceTop(o: Overlay) { pop(); push(o) }
}

/** The day the Today screen is showing. */
class TodayState(initial: LocalDate) {
    var selected by mutableStateOf(initial)
}

class CalState(initial: LocalDate, view: CalView) {
    var selected by mutableStateOf(initial)
    var view by mutableStateOf(view)
    var showFilters by mutableStateOf(false)
    /** Bumped when something outside the calendar asks it to show a date (Today button, a reminder tap). */
    var jumpTick by mutableStateOf(0)
    fun jumpTo(d: LocalDate) { selected = d; jumpTick++ }
}

/** Everything a screen can ask the app to do. */
interface Actions {
    fun newItem(date: LocalDate, time: LocalTime? = null, multiDay: Boolean = false, type: ItemType = ItemType.EVENT)
    fun openItem(id: String, date: LocalDate)
    fun toggleItem(id: String, date: LocalDate)
    fun openList(id: String)
    fun newList()
    fun toggleTask(listId: String, taskId: String)
    fun openLayer(layer: LayerEntry)
    fun settings(f: (Settings) -> Settings)
    fun shiftItem(id: String, startDays: Int, endDays: Int)
    fun go(o: Overlay)
    fun back()
    fun snack(msg: String, undo: (() -> Unit)? = null)
    /** Switches to the Calendar tab and shows [d]. */
    fun showOnCalendar(d: LocalDate)
}

val LocalStore = staticCompositionLocalOf<Store> { error("Store not provided") }
