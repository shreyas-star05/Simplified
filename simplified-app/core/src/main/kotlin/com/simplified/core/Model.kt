package com.simplified.core

import java.time.LocalDate
import java.time.LocalTime

enum class ItemType { EVENT, TASK, NOTE }
enum class Freq { NONE, DAILY, WEEKLY, MONTHLY, YEARLY }

/** Where an item came from. CLAUDE and PHONE items arrive through the phone calendar link. */
enum class Source { APP, CLAUDE, PHONE, IMPORT }
enum class LayerKind { HOLIDAY, OFFICE, SEASON, GOAL }

/** How urgent a task is. Shown as a coloured dot; NONE shows nothing. */
enum class Priority {
    NONE, LOW, MEDIUM, HIGH;

    companion object {
        /** Reads "high", "medium", "low" or "none" (and short forms like "h" or "!!!"). Unknown text gives null. */
        fun parse(v: Any?): Priority? = when ((v as? String)?.trim()?.lowercase()) {
            "high", "h", "!!!", "urgent" -> HIGH
            "medium", "med", "m", "!!" -> MEDIUM
            "low", "l", "!" -> LOW
            "none", "", "no" -> NONE
            else -> null
        }
    }
}

/** Which day a monthly repeat falls on. */
enum class MonthRule { DATE, WEEKDAY, WORKDAY, LAST_DAY }

/** What a repeat does on a day off. */
enum class HolidayRule { KEEP, SKIP, BEFORE, AFTER }

data class Repeat(
    val freq: Freq = Freq.NONE,
    val interval: Int = 1,
    /** ISO days of week, 1 = Monday .. 7 = Sunday. For weekly repeats (empty means "the start day") and the nth weekday of a month. */
    val byDays: List<Int> = emptyList(),
    val until: LocalDate? = null,
    val count: Int? = null,
    val exDates: Set<LocalDate> = emptySet(),
    /** Monthly only: the same date, the [nth] weekday ([byDays] names it), the [nth] working day, or the last day. */
    val monthRule: MonthRule = MonthRule.DATE,
    /** 1 to 5, or -1 for the last. */
    val nth: Int = 0,
    val holiday: HolidayRule = HolidayRule.KEEP,
) {
    val isRepeating: Boolean get() = freq != Freq.NONE
    /** True when the days it lands on depend on the holiday list. */
    val needsDaysOff: Boolean get() = isRepeating && (holiday != HolidayRule.KEEP || (freq == Freq.MONTHLY && monthRule == MonthRule.WORKDAY))
}

/** A dot on a multi-day line: a key moment like "Check-in" or "Admission". */
data class Milestone(val id: String, val date: LocalDate, val time: LocalTime?, val label: String)

data class SyncMeta(val eventId: Long? = null, val pushedHash: String = "")

data class Item(
    val id: String,
    val title: String,
    val emoji: String = "",
    val type: ItemType = ItemType.EVENT,
    val category: String = "personal",
    val date: LocalDate,
    val time: LocalTime? = null,
    val endDate: LocalDate? = null,
    val endTime: LocalTime? = null,
    val repeat: Repeat = Repeat(),
    val tentative: Boolean = false,
    val notes: String = "",
    val milestones: List<Milestone> = emptyList(),
    val done: Boolean = false,
    val doneOn: Set<LocalDate> = emptySet(),
    /** Minutes before the start. For all-day items the start is the "all-day reminder time" setting. */
    val reminders: List<Int> = emptyList(),
    val source: Source = Source.APP,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val sync: SyncMeta = SyncMeta(),
    val priority: Priority = Priority.NONE,
    /** When a one-off task was ticked (0 = not done, or done before Simplified kept the time). */
    val doneAt: Long = 0,
) {
    val lastDate: LocalDate get() = if (endDate != null && endDate > date) endDate else date
    val isMultiDay: Boolean get() = endDate != null && endDate > date
    val isAllDay: Boolean get() = time == null

    fun isDoneOn(day: LocalDate): Boolean = if (repeat.isRepeating) day in doneOn else done
}

enum class CatKind { NORMAL, LEAVE }

data class Category(
    val id: String,
    val name: String,
    val color: Long,
    val emoji: String = "",
    val hidden: Boolean = false,
    val kind: CatKind = CatKind.NORMAL,
)

data class LayerEntry(
    val id: String,
    val kind: LayerKind,
    val title: String,
    val date: LocalDate,
    val endDate: LocalDate? = null,
    val note: String = "",
    val builtIn: Boolean = false,
) {
    val lastDate: LocalDate get() = if (endDate != null && endDate > date) endDate else date
    fun covers(d: LocalDate): Boolean = !d.isBefore(date) && !d.isAfter(lastDate)
}

data class ListTask(
    val id: String,
    val text: String,
    val section: String = "",
    val due: LocalDate? = null,
    val dueTime: LocalTime? = null,
    val notes: String = "",
    val done: Boolean = false,
    val remind: Boolean = false,
    val priority: Priority = Priority.NONE,
    /** When it was ticked (0 = not done, or done before Simplified kept the time). */
    val doneAt: Long = 0,
)

data class TaskList(
    val id: String,
    val title: String,
    val category: String = "personal",
    val emoji: String = "",
    val sections: List<String> = emptyList(),
    val tasks: List<ListTask> = emptyList(),
    val createdAt: Long = 0,
    val showOnCalendar: Boolean = true,
) {
    val doneCount: Int get() = tasks.count { it.done }
    /** Sections in display order: the saved order first, then any that only appear on tasks. */
    fun orderedSections(): List<String> {
        val out = LinkedHashSet<String>()
        sections.forEach { out += it }
        tasks.forEach { out += it.section }
        return out.toList()
    }
}

data class Mask(val real: String, val code: String)

/**
 * The one thing that matters most on a day. Either your own words, or a link ([ref]) to one of the
 * day's tasks: "i/<item id>" or "l/<list id>/<task id>". [text] keeps the words (for a link, the
 * task's title when it was picked) so the focus still reads well if the task goes away.
 */
data class DayFocus(val text: String, val ref: String? = null, val done: Boolean = false)

enum class ThemeMode { SYSTEM, LIGHT, DARK, BLACK }
enum class Density { COMPACT, COMFORTABLE, SPACIOUS }
enum class Roundness { SHARP, SOFT, ROUND }
enum class MonthStyle { AUTO, TITLES, DOTS }
enum class LineStyle { OUTLINE, FILLED, SOFT }
enum class CalView { MONTH, WEEK, AGENDA, YEAR }
enum class TimelineGroup { CATEGORY, LIST, NONE }

/** CLASSIC is the original look; SOFT is warm and paper-like with rounded, shadowed cards. */
enum class Look { CLASSIC, SOFT }

/** Which screen a fresh launch opens on. */
enum class StartScreen { TODAY, CALENDAR }

data class Settings(
    // Look
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val look: Look = Look.CLASSIC,
    val accent: String = "signal",
    val font: String = "archivo",
    val textScale: Float = 1f,
    val density: Density = Density.COMFORTABLE,
    val roundness: Roundness = Roundness.SOFT,
    // Calendar
    val weekStart: Int = 1,
    val defaultView: CalView = CalView.MONTH,
    val startScreen: StartScreen = StartScreen.TODAY,
    val monthStyle: MonthStyle = MonthStyle.AUTO,
    val monthMaxItems: Int = 3,
    val multiDayAsLines: Boolean = true,
    val cutLinesToHour: Boolean = true,
    val lineStyle: LineStyle = LineStyle.OUTLINE,
    val showHolidayNames: Boolean = true,
    val tintWeekends: Boolean = true,
    val busyHeatmap: Boolean = false,
    val showWeekNumbers: Boolean = false,
    val weekDays: Int = 7,
    val dayStartHour: Int = 7,
    val dayEndHour: Int = 24,
    val hourHeight: Int = 56,
    val showWorkBand: Boolean = true,
    val workStartMin: Int = 14 * 60,
    val workEndMin: Int = 23 * 60,
    val workDays: Set<Int> = setOf(1, 2, 3, 4, 5),
    val use24h: Boolean = false,
    val showNowLine: Boolean = true,
    val defaultDurationMin: Int = 60,
    // Timeline
    val timelineZoom: Int = 1,
    val timelineGroup: TimelineGroup = TimelineGroup.CATEGORY,
    val timelineSingles: Boolean = false,
    val timelineTasks: Boolean = true,
    val timelineLayers: Boolean = true,
    // Layers and filters
    val showHolidays: Boolean = true,
    val showOffice: Boolean = true,
    val showSeasons: Boolean = true,
    val showGoals: Boolean = true,
    val hiddenCategories: Set<String> = emptySet(),
    // Behaviour
    val haptics: Boolean = true,
    val animations: Boolean = true,
    val defaultCategory: String = "personal",
    val allDayReminderMin: Int = 9 * 60,
    val defaultReminders: List<Int> = emptyList(),
    // Privacy
    val appLock: Boolean = false,
    val blockScreenshots: Boolean = false,
    /** Task titles on the home-screen widget. Off shows only the count (the app lock can't cover the home screen). */
    val widgetTitles: Boolean = true,
    // You
    /** The name in the Today greeting ("Good morning, Shreyas"). Blank greets without a name. */
    val name: String = "Shreyas",
    // Link and first run
    val phoneLink: Boolean = false,
    val onboarded: Boolean = false,
)

data class SyncState(val lastSyncAt: Long = 0, val lastResult: String = "", val calendarId: Long? = null)

data class AppData(
    val version: Int = 1,
    val items: List<Item> = emptyList(),
    val categories: List<Category> = Defaults.categories(),
    val layers: List<LayerEntry> = emptyList(),
    val lists: List<TaskList> = emptyList(),
    val masks: List<Mask> = emptyList(),
    val settings: Settings = Settings(),
    /** Phone calendar rows of items deleted in the app, waiting to be removed at the next sync. */
    val pendingRowDeletes: Set<Long> = emptySet(),
    val sync: SyncState = SyncState(),
    val holidaysSeeded: Int = 0,
    /** Names you gave to days, like "Home day" or "Pune trip". Days without one get an automatic name. */
    val dayNames: Map<LocalDate, String> = emptyMap(),
    /** Each day's one focus. */
    val focus: Map<LocalDate, DayFocus> = emptyMap(),
    /** Your life in weeks. */
    val life: Life = Life(),
) {
    /** The days smart repeats treat as off. */
    val daysOff: DaysOff by lazy(LazyThreadSafetyMode.PUBLICATION) { DaysOff.of(this) }
    fun category(id: String): Category = categories.firstOrNull { it.id == id } ?: categories.firstOrNull() ?: Defaults.categories().first()
    fun item(id: String): Item? = items.firstOrNull { it.id == id }
    fun list(id: String): TaskList? = lists.firstOrNull { it.id == id }
    val leaveCategoryIds: Set<String> get() = categories.filter { it.kind == CatKind.LEAVE }.map { it.id }.toSet()
}
