package com.simplified.core

/**
 * Turns the app's data into JSON and back. Every reader falls back to a default when a field is
 * missing, so older files open in newer versions and the other way round.
 */
@Suppress("UNCHECKED_CAST")
object Codec {

    // ---------- helpers ----------
    private fun Map<String, Any?>.s(k: String, d: String = ""): String = this[k] as? String ?: d
    private fun Map<String, Any?>.b(k: String, d: Boolean = false): Boolean = this[k] as? Boolean ?: d
    private fun Map<String, Any?>.i(k: String, d: Int): Int = (this[k] as? Number)?.toInt() ?: d
    private fun Map<String, Any?>.l(k: String, d: Long): Long = (this[k] as? Number)?.toLong() ?: d
    private fun Map<String, Any?>.lOrNull(k: String): Long? = (this[k] as? Number)?.toLong()
    private fun Map<String, Any?>.f(k: String, d: Float): Float = (this[k] as? Number)?.toFloat() ?: d
    private fun Map<String, Any?>.objs(k: String): List<Map<String, Any?>> =
        (this[k] as? List<Any?>)?.mapNotNull { it as? Map<String, Any?> } ?: emptyList()
    private fun Map<String, Any?>.strs(k: String): List<String> = (this[k] as? List<Any?>)?.mapNotNull { it as? String } ?: emptyList()
    private fun Map<String, Any?>.ints(k: String): List<Int> = (this[k] as? List<Any?>)?.mapNotNull { (it as? Number)?.toInt() } ?: emptyList()
    private fun Map<String, Any?>.longs(k: String): List<Long> = (this[k] as? List<Any?>)?.mapNotNull { (it as? Number)?.toLong() } ?: emptyList()
    private inline fun <reified E : Enum<E>> Map<String, Any?>.e(k: String, d: E): E {
        val v = this[k] as? String ?: return d
        return enumValues<E>().firstOrNull { it.name.equals(v, ignoreCase = true) } ?: d
    }

    private fun MutableMap<String, Any?>.putIf(k: String, v: Any?, skip: Boolean) { if (!skip) this[k] = v }

    // ---------- repeat ----------
    fun repeatToMap(r: Repeat): Map<String, Any?> = linkedMapOf<String, Any?>().apply {
        put("freq", r.freq.name.lowercase())
        putIf("interval", r.interval, r.interval == 1)
        putIf("byDays", r.byDays, r.byDays.isEmpty())
        putIf("until", r.until?.let { Dates.dateStr(it) }, r.until == null)
        putIf("count", r.count, r.count == null)
        putIf("monthRule", r.monthRule.name.lowercase(), r.monthRule == MonthRule.DATE)
        putIf("nth", r.nth, r.nth == 0)
        putIf("holiday", r.holiday.name.lowercase(), r.holiday == HolidayRule.KEEP)
        putIf("exDates", r.exDates.sorted().map { Dates.dateStr(it) }, r.exDates.isEmpty())
    }

    fun repeatFromMap(m: Map<String, Any?>?): Repeat {
        if (m == null) return Repeat()
        return Repeat(
            freq = m.e("freq", Freq.NONE),
            interval = m.i("interval", 1).coerceAtLeast(1),
            byDays = m.ints("byDays").filter { it in 1..7 }.distinct().sorted(),
            until = Dates.parseDate(m["until"] as? String),
            count = (m["count"] as? Number)?.toInt()?.takeIf { it > 0 },
            exDates = m.strs("exDates").mapNotNull { Dates.parseDate(it) }.toSet(),
            monthRule = m.e("monthRule", MonthRule.DATE),
            nth = m.i("nth", 0).takeIf { it in 1..5 || it == -1 } ?: 0,
            holiday = m.e("holiday", HolidayRule.KEEP),
        )
    }

    // ---------- item ----------
    fun itemToMap(it: Item): Map<String, Any?> = linkedMapOf<String, Any?>().apply {
        put("id", it.id)
        put("title", it.title)
        putIf("emoji", it.emoji, it.emoji.isEmpty())
        put("type", it.type.name.lowercase())
        put("category", it.category)
        put("date", Dates.dateStr(it.date))
        putIf("time", it.time?.let { t -> Dates.timeStr(t) }, it.time == null)
        putIf("endDate", it.endDate?.let { d -> Dates.dateStr(d) }, it.endDate == null)
        putIf("endTime", it.endTime?.let { t -> Dates.timeStr(t) }, it.endTime == null)
        putIf("repeat", repeatToMap(it.repeat), !it.repeat.isRepeating)
        putIf("tentative", true, !it.tentative)
        putIf("notes", it.notes, it.notes.isEmpty())
        putIf("milestones", it.milestones.map { m ->
            linkedMapOf<String, Any?>("id" to m.id, "date" to Dates.dateStr(m.date), "label" to m.label).apply {
                if (m.time != null) put("time", Dates.timeStr(m.time))
            }
        }, it.milestones.isEmpty())
        putIf("done", true, !it.done)
        putIf("doneOn", it.doneOn.sorted().map { d -> Dates.dateStr(d) }, it.doneOn.isEmpty())
        putIf("reminders", it.reminders, it.reminders.isEmpty())
        put("source", it.source.name.lowercase())
        put("createdAt", it.createdAt)
        put("updatedAt", it.updatedAt)
        if (it.sync.eventId != null) put("eventId", it.sync.eventId)
        if (it.sync.pushedHash.isNotEmpty()) put("pushedHash", it.sync.pushedHash)
        putIf("priority", it.priority.name.lowercase(), it.priority == Priority.NONE)
        putIf("doneAt", it.doneAt, it.doneAt == 0L)
    }

    fun itemFromMap(m: Map<String, Any?>): Item? {
        val date = Dates.parseDate(m["date"] as? String) ?: return null
        val title = m.s("title").trim()
        if (title.isEmpty()) return null
        return Item(
            id = m.s("id").ifEmpty { Defaults.newId() },
            title = title,
            emoji = m.s("emoji"),
            type = m.e("type", ItemType.EVENT),
            category = m.s("category", "personal").ifEmpty { "personal" },
            date = date,
            time = Dates.parseTime(m["time"] as? String),
            endDate = Dates.parseDate(m["endDate"] as? String)?.takeIf { it >= date },
            endTime = Dates.parseTime(m["endTime"] as? String),
            repeat = repeatFromMap(m["repeat"] as? Map<String, Any?>),
            tentative = m.b("tentative"),
            notes = m.s("notes"),
            milestones = m.objs("milestones").mapNotNull { x ->
                val d = Dates.parseDate(x["date"] as? String) ?: return@mapNotNull null
                Milestone(x.s("id").ifEmpty { Defaults.newId() }, d, Dates.parseTime(x["time"] as? String), x.s("label"))
            },
            done = m.b("done"),
            doneOn = m.strs("doneOn").mapNotNull { Dates.parseDate(it) }.toSet(),
            reminders = m.ints("reminders").filter { it >= 0 }.distinct().sorted(),
            source = m.e("source", Source.APP),
            createdAt = m.l("createdAt", 0),
            updatedAt = m.l("updatedAt", 0),
            sync = SyncMeta(m.lOrNull("eventId"), m.s("pushedHash")),
            priority = m.e("priority", Priority.NONE),
            doneAt = m.l("doneAt", 0),
        )
    }

    // ---------- categories, layers, lists ----------
    fun categoryToMap(c: Category): Map<String, Any?> = linkedMapOf(
        "id" to c.id, "name" to c.name, "color" to c.color, "emoji" to c.emoji, "hidden" to c.hidden, "kind" to c.kind.name.lowercase(),
    )

    fun categoryFromMap(m: Map<String, Any?>): Category? {
        val id = m.s("id").ifEmpty { return null }
        return Category(id, m.s("name", id), m.l("color", 0xFF888888), m.s("emoji"), m.b("hidden"), m.e("kind", CatKind.NORMAL))
    }

    fun layerToMap(l: LayerEntry): Map<String, Any?> = linkedMapOf<String, Any?>(
        "id" to l.id, "kind" to l.kind.name.lowercase(), "title" to l.title, "date" to Dates.dateStr(l.date),
    ).apply {
        if (l.endDate != null) put("endDate", Dates.dateStr(l.endDate))
        if (l.note.isNotEmpty()) put("note", l.note)
        if (l.builtIn) put("builtIn", true)
    }

    fun layerFromMap(m: Map<String, Any?>): LayerEntry? {
        val date = Dates.parseDate(m["date"] as? String) ?: return null
        val title = m.s("title").trim().ifEmpty { return null }
        return LayerEntry(
            m.s("id").ifEmpty { Defaults.newId() }, m.e("kind", LayerKind.HOLIDAY), title, date,
            Dates.parseDate(m["endDate"] as? String)?.takeIf { it >= date }, m.s("note"), m.b("builtIn"),
        )
    }

    fun taskToMap(t: ListTask): Map<String, Any?> = linkedMapOf<String, Any?>("id" to t.id, "text" to t.text).apply {
        if (t.section.isNotEmpty()) put("section", t.section)
        if (t.due != null) put("due", Dates.dateStr(t.due))
        if (t.dueTime != null) put("dueTime", Dates.timeStr(t.dueTime))
        if (t.notes.isNotEmpty()) put("notes", t.notes)
        if (t.done) put("done", true)
        if (t.remind) put("remind", true)
        if (t.priority != Priority.NONE) put("priority", t.priority.name.lowercase())
        if (t.doneAt != 0L) put("doneAt", t.doneAt)
    }

    fun taskFromMap(m: Map<String, Any?>): ListTask? {
        val text = m.s("text").trim().ifEmpty { return null }
        return ListTask(
            m.s("id").ifEmpty { Defaults.newId() }, text, m.s("section"), Dates.parseDate(m["due"] as? String),
            Dates.parseTime(m["dueTime"] as? String), m.s("notes"), m.b("done"), m.b("remind"), m.e("priority", Priority.NONE),
            m.l("doneAt", 0),
        )
    }

    fun listToMap(l: TaskList): Map<String, Any?> = linkedMapOf(
        "id" to l.id, "title" to l.title, "category" to l.category, "emoji" to l.emoji, "sections" to l.sections,
        "tasks" to l.tasks.map { taskToMap(it) }, "createdAt" to l.createdAt, "showOnCalendar" to l.showOnCalendar,
    )

    fun listFromMap(m: Map<String, Any?>): TaskList? {
        val title = m.s("title").trim().ifEmpty { return null }
        return TaskList(
            m.s("id").ifEmpty { Defaults.newId() }, title, m.s("category", "personal"), m.s("emoji"), m.strs("sections"),
            m.objs("tasks").mapNotNull { taskFromMap(it) }, m.l("createdAt", 0), m.b("showOnCalendar", true),
        )
    }

    // ---------- settings ----------
    fun settingsToMap(s: Settings): Map<String, Any?> = linkedMapOf(
        "theme" to s.theme.name.lowercase(), "look" to s.look.name.lowercase(), "startScreen" to s.startScreen.name.lowercase(), "accent" to s.accent, "font" to s.font, "textScale" to s.textScale.toDouble(),
        "density" to s.density.name.lowercase(), "roundness" to s.roundness.name.lowercase(),
        "weekStart" to s.weekStart, "defaultView" to s.defaultView.name.lowercase(), "monthStyle" to s.monthStyle.name.lowercase(),
        "monthMaxItems" to s.monthMaxItems, "multiDayAsLines" to s.multiDayAsLines, "cutLinesToHour" to s.cutLinesToHour,
        "lineStyle" to s.lineStyle.name.lowercase(), "showHolidayNames" to s.showHolidayNames, "tintWeekends" to s.tintWeekends,
        "busyHeatmap" to s.busyHeatmap, "showWeekNumbers" to s.showWeekNumbers, "weekDays" to s.weekDays,
        "dayStartHour" to s.dayStartHour, "dayEndHour" to s.dayEndHour, "hourHeight" to s.hourHeight,
        "showWorkBand" to s.showWorkBand, "workStartMin" to s.workStartMin, "workEndMin" to s.workEndMin,
        "workDays" to s.workDays.sorted(), "use24h" to s.use24h, "showNowLine" to s.showNowLine,
        "defaultDurationMin" to s.defaultDurationMin, "timelineZoom" to s.timelineZoom,
        "timelineGroup" to s.timelineGroup.name.lowercase(), "timelineSingles" to s.timelineSingles,
        "timelineTasks" to s.timelineTasks, "timelineLayers" to s.timelineLayers, "showHolidays" to s.showHolidays,
        "showOffice" to s.showOffice, "showSeasons" to s.showSeasons, "showGoals" to s.showGoals,
        "hiddenCategories" to s.hiddenCategories.sorted(), "haptics" to s.haptics, "animations" to s.animations,
        "defaultCategory" to s.defaultCategory, "allDayReminderMin" to s.allDayReminderMin,
        "defaultReminders" to s.defaultReminders, "appLock" to s.appLock, "blockScreenshots" to s.blockScreenshots,
        "widgetTitles" to s.widgetTitles, "name" to s.name,
        "phoneLink" to s.phoneLink, "onboarded" to s.onboarded,
    )

    fun settingsFromMap(m: Map<String, Any?>?): Settings {
        if (m == null) return Settings()
        val d = Settings()
        return Settings(
            theme = m.e("theme", d.theme), look = m.e("look", d.look), startScreen = m.e("startScreen", d.startScreen), accent = m.s("accent", d.accent), font = m.s("font", d.font),
            textScale = m.f("textScale", d.textScale).coerceIn(0.8f, 1.4f), density = m.e("density", d.density),
            roundness = m.e("roundness", d.roundness), weekStart = m.i("weekStart", d.weekStart).let { if (it in 1..7) it else 1 },
            defaultView = m.e("defaultView", d.defaultView), monthStyle = m.e("monthStyle", d.monthStyle),
            monthMaxItems = m.i("monthMaxItems", d.monthMaxItems).coerceIn(1, 6), multiDayAsLines = m.b("multiDayAsLines", d.multiDayAsLines),
            cutLinesToHour = m.b("cutLinesToHour", d.cutLinesToHour), lineStyle = m.e("lineStyle", d.lineStyle),
            showHolidayNames = m.b("showHolidayNames", d.showHolidayNames), tintWeekends = m.b("tintWeekends", d.tintWeekends),
            busyHeatmap = m.b("busyHeatmap", d.busyHeatmap), showWeekNumbers = m.b("showWeekNumbers", d.showWeekNumbers),
            weekDays = m.i("weekDays", d.weekDays).coerceIn(1, 14), dayStartHour = m.i("dayStartHour", d.dayStartHour).coerceIn(0, 22),
            dayEndHour = m.i("dayEndHour", d.dayEndHour).coerceIn(2, 24), hourHeight = m.i("hourHeight", d.hourHeight).coerceIn(28, 160),
            showWorkBand = m.b("showWorkBand", d.showWorkBand), workStartMin = m.i("workStartMin", d.workStartMin).coerceIn(0, 1439),
            workEndMin = m.i("workEndMin", d.workEndMin).coerceIn(1, 1440),
            workDays = m.ints("workDays").filter { it in 1..7 }.toSet().ifEmpty { if (m.containsKey("workDays")) emptySet() else d.workDays },
            use24h = m.b("use24h", d.use24h), showNowLine = m.b("showNowLine", d.showNowLine),
            defaultDurationMin = m.i("defaultDurationMin", d.defaultDurationMin).coerceIn(5, 600),
            timelineZoom = m.i("timelineZoom", d.timelineZoom).coerceIn(0, 2), timelineGroup = m.e("timelineGroup", d.timelineGroup),
            timelineSingles = m.b("timelineSingles", d.timelineSingles), timelineTasks = m.b("timelineTasks", d.timelineTasks),
            timelineLayers = m.b("timelineLayers", d.timelineLayers), showHolidays = m.b("showHolidays", d.showHolidays),
            showOffice = m.b("showOffice", d.showOffice), showSeasons = m.b("showSeasons", d.showSeasons), showGoals = m.b("showGoals", d.showGoals),
            hiddenCategories = m.strs("hiddenCategories").toSet(), haptics = m.b("haptics", d.haptics), animations = m.b("animations", d.animations),
            defaultCategory = m.s("defaultCategory", d.defaultCategory), allDayReminderMin = m.i("allDayReminderMin", d.allDayReminderMin).coerceIn(0, 1439),
            defaultReminders = m.ints("defaultReminders").filter { it >= 0 }, appLock = m.b("appLock", d.appLock),
            blockScreenshots = m.b("blockScreenshots", d.blockScreenshots), phoneLink = m.b("phoneLink", d.phoneLink),
            onboarded = m.b("onboarded", d.onboarded), widgetTitles = m.b("widgetTitles", d.widgetTitles),
            name = m.s("name", d.name).take(NAME_MAX),
        )
    }

    const val NAME_MAX = 30
    const val FOCUS_MAX = 120

    // ---------- focus ----------
    fun focusToMap(day: java.time.LocalDate, f: DayFocus): Map<String, Any?> = linkedMapOf<String, Any?>("date" to Dates.dateStr(day), "text" to f.text).apply {
        if (f.ref != null) put("ref", f.ref)
        if (f.done) put("done", true)
    }

    fun focusFromMap(m: Map<String, Any?>): Pair<java.time.LocalDate, DayFocus>? {
        val day = Dates.parseDate(m["date"] as? String) ?: return null
        val text = m.s("text").trim().take(FOCUS_MAX)
        if (text.isEmpty()) return null
        return day to DayFocus(text, (m["ref"] as? String)?.takeIf { it.startsWith("i/") || it.startsWith("l/") }, m.b("done"))
    }

    // ---------- life ----------
    fun lifeToMap(l: Life): Map<String, Any?> = linkedMapOf<String, Any?>("years" to l.years, "chapters" to l.chapters.map { c ->
        linkedMapOf<String, Any?>("id" to c.id, "name" to c.name, "start" to Dates.dateStr(c.start), "color" to c.color).apply { if (c.end != null) put("end", Dates.dateStr(c.end)) }
    }).apply { if (l.birth != null) put("birth", Dates.dateStr(l.birth)) }

    fun lifeFromMap(m: Map<String, Any?>?): Life {
        if (m == null) return Life()
        return Life(Dates.parseDate(m["birth"] as? String), m.i("years", 100).coerceIn(60, 120), m.objs("chapters").mapNotNull { c ->
            val start = Dates.parseDate(c["start"] as? String) ?: return@mapNotNull null
            val name = c.s("name").trim().take(40).ifEmpty { return@mapNotNull null }
            Chapter(c.s("id").ifEmpty { Defaults.newId() }, name, start, Dates.parseDate(c["end"] as? String)?.takeIf { it >= start }, c.l("color", LifeGrid.COLORS[0]))
        }.sortedBy { it.start })
    }

    // ---------- whole file ----------
    fun toJson(d: AppData): String = Json.write(
        linkedMapOf(
            "format" to "simplified-data",
            "version" to d.version,
            "items" to d.items.map { itemToMap(it) },
            "categories" to d.categories.map { categoryToMap(it) },
            "layers" to d.layers.map { layerToMap(it) },
            "lists" to d.lists.map { listToMap(it) },
            "masks" to d.masks.map { linkedMapOf("real" to it.real, "code" to it.code) },
            "settings" to settingsToMap(d.settings),
            "pendingRowDeletes" to d.pendingRowDeletes.sorted(),
            "sync" to linkedMapOf<String, Any?>("lastSyncAt" to d.sync.lastSyncAt, "lastResult" to d.sync.lastResult).apply {
                if (d.sync.calendarId != null) put("calendarId", d.sync.calendarId)
            },
            "holidaysSeeded" to d.holidaysSeeded,
            "dayNames" to d.dayNames.entries.sortedBy { it.key }.map { linkedMapOf("date" to Dates.dateStr(it.key), "name" to it.value) },
            "focus" to d.focus.entries.sortedBy { it.key }.map { focusToMap(it.key, it.value) },
            "life" to lifeToMap(d.life),
        ),
    )

    fun fromJson(text: String): AppData {
        val m = Json.parse(text) as? Map<String, Any?> ?: throw Json.ParseException("not a Simplified file")
        val cats = m.objs("categories").mapNotNull { categoryFromMap(it) }
        val sync = m["sync"] as? Map<String, Any?>
        return AppData(
            version = m.i("version", 1),
            items = m.objs("items").mapNotNull { itemFromMap(it) },
            categories = if (cats.isEmpty()) Defaults.categories() else cats,
            layers = m.objs("layers").mapNotNull { layerFromMap(it) },
            lists = m.objs("lists").mapNotNull { listFromMap(it) },
            masks = m.objs("masks").mapNotNull { x -> val r = x.s("real"); if (r.isBlank()) null else Mask(r, x.s("code")) },
            settings = settingsFromMap(m["settings"] as? Map<String, Any?>),
            pendingRowDeletes = m.longs("pendingRowDeletes").toSet(),
            sync = SyncState(sync?.l("lastSyncAt", 0) ?: 0, sync?.s("lastResult") ?: "", sync?.lOrNull("calendarId")),
            holidaysSeeded = m.i("holidaysSeeded", 0),
            dayNames = m.objs("dayNames").mapNotNull { x ->
                val day = Dates.parseDate(x["date"] as? String) ?: return@mapNotNull null
                val name = x.s("name").trim().take(40)
                if (name.isEmpty()) null else day to name
            }.toMap(),
            focus = m.objs("focus").mapNotNull { focusFromMap(it) }.toMap(),
            life = lifeFromMap(m["life"] as? Map<String, Any?>),
        )
    }
}
