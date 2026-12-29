package com.simplified.core

import java.time.LocalDate

/** Swaps names for codes and hides phone numbers, emails, PAN, Aadhaar and UPI handles before anything leaves the phone. */
class Masker(masks: List<Mask>, private val hideContacts: Boolean) {
    private val rules: List<Pair<Regex, String>> = masks.filter { it.real.isNotBlank() }
        .sortedByDescending { it.real.length }
        .map { Regex("(?i)(?<![\\p{L}\\p{N}])" + Regex.escape(it.real.trim()) + "(?![\\p{L}\\p{N}])") to it.code }

    fun apply(text: String): String {
        var t = text
        rules.forEach { (re, code) -> t = re.replace(t, code) }
        if (hideContacts) {
            t = Regex("[\\w.+-]+@[\\w-]+\\.[\\w.]+").replace(t, "[email]")
            t = Regex("\\b[\\w.-]{2,}@(?:ok)?[a-z]{2,}\\b").replace(t, "[upi]")
            t = Regex("(?<!\\d)(?:\\+?91[\\s-]?)?[6-9]\\d{4}[\\s-]?\\d{5}(?!\\d)").replace(t, "[phone]")
            t = Regex("\\b[A-Z]{5}\\d{4}[A-Z]\\b").replace(t, "[pan]")
            t = Regex("(?<!\\d)\\d{4}\\s?\\d{4}\\s?\\d{4}(?!\\d)").replace(t, "[aadhaar]")
        }
        return t
    }

    companion object {
        fun nextCode(existing: List<Mask>): String {
            var n = existing.size + 1
            val used = existing.map { it.code }.toSet()
            while ("P$n" in used) n++
            return "P$n"
        }
    }
}

object Exporter {
    data class Options(
        val from: LocalDate,
        val to: LocalDate,
        val includeLists: Boolean = true,
        val includeLayers: Boolean = true,
        val mask: Boolean = true,
        val hideContacts: Boolean = true,
    )

    fun text(data: AppData, o: Options, today: LocalDate): String {
        val masker = Masker(if (o.mask) data.masks else emptyList(), o.mask && o.hideContacts)
        val s = data.settings
        val index = CalendarIndex(data, o.from, o.to, ignoreFilters = true)
        val days = Dates.daysBetween(o.from, o.to) + 1
        val sb = StringBuilder()
        sb.append("# Simplified export: ${Dates.shortDay(o.from)} ${o.from.year} to ${Dates.shortDay(o.to)} ${o.to.year} ($days day${if (days > 1) "s" else ""})\n")
        sb.append("Made on ${Dates.shortDay(today)} ${today.year}.")
        if (o.mask) sb.append(" Names are replaced by codes (P1, P2…) and contact details are hidden.")
        sb.append("\n\n")
        val shownSpans = HashSet<String>()
        var d = o.from
        while (!d.isAfter(o.to)) {
            val info = index.day(d)
            val lines = ArrayList<String>()
            if (o.includeLayers) {
                info.holidays.forEach { lines += "Holiday: ${it.title}${if (it.note.isNotEmpty()) " (${it.note})" else ""}" }
                info.office.forEach { lines += "Office holiday: ${it.title}" }
                info.seasons.filter { it.date == d || d == o.from }.forEach { lines += "Season: ${it.title} (${Dates.shortDay(it.date)} to ${Dates.shortDay(it.lastDate)})" }
                info.goals.forEach { lines += "Goal: ${it.title}" }
            }
            if (info.onLeave) lines += "On leave"
            Today.focusView(data, index, d)?.let { f -> lines += "Focus: ${f.title} (${if (f.done) "done" else "not done yet"})" }
            for (row in index.agendaRows(d)) {
                when (row) {
                    is AgendaRow.Entry -> {
                        val occ = row.occ
                        val it = occ.item
                        if (data.leaveCategoryIds.contains(it.category)) continue
                        val cat = data.category(it.category).name
                        if (occ.isSpan) {
                            val first = shownSpans.add(occ.key)
                            if (first) {
                                val st = if (it.time != null) " " + Dates.time(it.time, s.use24h) else ""
                                val en = if (it.endTime != null) " " + Dates.time(it.endTime, s.use24h) else ""
                                lines += "[$cat] ${it.title}: ${Dates.shortDay(occ.start)}$st to ${Dates.shortDay(occ.end)}$en" +
                                    (if (it.tentative) " (tentative)" else "") + notesOf(it.notes)
                            }
                            row.milestonesToday?.forEach { m ->
                                lines += "  · ${m.time?.let { t -> Dates.time(t, s.use24h) + " " } ?: ""}${m.label} (${it.title})"
                            }
                        } else {
                            val tm = it.time?.let { t -> Dates.time(t, s.use24h) + (it.endTime?.let { e -> "–" + Dates.time(e, s.use24h) } ?: "") + " " } ?: ""
                            val kind = when (it.type) { ItemType.TASK -> if (it.isDoneOn(d)) " [task, done]" else " [task, open]"; ItemType.NOTE -> " [note]"; else -> "" } +
                                if (it.priority != Priority.NONE) " (${it.priority.name.lowercase()} priority)" else ""
                            val rep = if (it.repeat.isRepeating) " (${Recurrence.describe(it.repeat, it.date)})" else ""
                            lines += "[$cat] $tm${it.title}$kind$rep" + (if (it.tentative) " (tentative)" else "") + notesOf(it.notes)
                        }
                    }
                    is AgendaRow.Task -> lines += "[List: ${row.due.list.title}] ${row.due.task.text}${if (row.due.task.done) " [done]" else " [open]"}" +
                        if (row.due.task.priority != Priority.NONE) " (${row.due.task.priority.name.lowercase()} priority)" else ""
                }
            }
            if (lines.isNotEmpty()) {
                sb.append("## ${Dates.longDay(d)}\n")
                lines.forEach { sb.append("- ").append(it).append('\n') }
                sb.append('\n')
            }
            d = d.plusDays(1)
        }
        if (o.includeLists && data.lists.isNotEmpty()) {
            sb.append("## Lists\n")
            data.lists.forEach { l ->
                sb.append("### ${l.title} (${l.doneCount} of ${l.tasks.size} done)\n")
                l.orderedSections().forEach { sec ->
                    val tasks = l.tasks.filter { it.section == sec }
                    if (tasks.isEmpty()) return@forEach
                    if (sec.isNotEmpty()) sb.append("$sec:\n")
                    tasks.forEach { t ->
                        sb.append("- [${if (t.done) "x" else " "}] ${t.text}")
                        if (t.due != null) sb.append(" (due ${Dates.shortDay(t.due)})")
                        sb.append(notesOf(t.notes)).append('\n')
                    }
                }
                sb.append('\n')
            }
        }
        sb.append("---\nPlease look at this period of my calendar: what took my time, what is coming up, clashes or overload, open tasks that need dates, and anything I should plan for. Keep it practical.\n")
        return masker.apply(sb.toString())
    }

    private fun notesOf(n: String): String = if (n.isBlank()) "" else " — " + n.trim().replace("\n", " / ")

    /** A code Claude can read, edit and send back for import. */
    fun code(data: AppData, from: LocalDate, to: LocalDate): String {
        val items = data.items.filter { it.lastDate >= from && it.date <= to || it.repeat.isRepeating }
        val freeFocus = data.focus.entries.filter { (d, f) -> f.ref == null && !d.isBefore(from) && !d.isAfter(to) }.sortedBy { it.key }
        val body = linkedMapOf<String, Any?>(
            "v" to 1,
            "items" to items.map { ImportCode.itemToClaude(it, data) },
            "lists" to data.lists.map { l ->
                linkedMapOf<String, Any?>("title" to l.title, "category" to l.category, "tasks" to l.tasks.map { t ->
                    linkedMapOf<String, Any?>("text" to t.text).apply {
                        if (t.section.isNotEmpty()) put("section", t.section)
                        if (t.due != null) put("due", Dates.dateStr(t.due))
                        if (t.done) put("done", true)
                    }
                })
            },
        )
        if (freeFocus.isNotEmpty()) body["focus"] = freeFocus.map { (d, f) -> linkedMapOf<String, Any?>("date" to Dates.dateStr(d), "text" to f.text) }
        return "```simplified\n" + Json.write(body) + "\n```"
    }
}

/** What an import code wants to add. */
data class ImportBundle(
    val items: List<Item>,
    val lists: List<TaskList>,
    val layers: List<LayerEntry>,
    val warnings: List<String>,
    /** Each day's focus: an item of this code ("focus": true) or words of its own. */
    val focus: Map<LocalDate, DayFocus> = emptyMap(),
    /** A birth date and chapters for the life grid. */
    val life: Life? = null,
) {
    val isEmpty: Boolean get() = items.isEmpty() && lists.isEmpty() && layers.isEmpty() && focus.isEmpty() && life == null
}

@Suppress("UNCHECKED_CAST")
object ImportCode {
    private val dayCodes = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")

    fun itemToClaude(it: Item, data: AppData): Map<String, Any?> = linkedMapOf<String, Any?>(
        "title" to it.title, "date" to Dates.dateStr(it.date),
    ).apply {
        if (it.time != null) put("time", Dates.timeStr(it.time))
        if (it.endDate != null) put("end", Dates.dateStr(it.endDate))
        if (it.endTime != null) put("endTime", Dates.timeStr(it.endTime))
        if (it.type != ItemType.EVENT) put("type", it.type.name.lowercase())
        put("category", data.category(it.category).id)
        if (it.repeat.isRepeating) {
            put("repeat", it.repeat.freq.name.lowercase())
            if (it.repeat.interval > 1) put("every", it.repeat.interval)
            SmartWords.rule(it.repeat, it.date)?.let { on -> put("on", on) }
            if (it.repeat.holiday != HolidayRule.KEEP) put("holidays", it.repeat.holiday.name.lowercase())
            if (it.repeat.byDays.isNotEmpty() && it.repeat.freq == Freq.WEEKLY) put("days", it.repeat.byDays.map { d -> dayCodes[d - 1] })
            if (it.repeat.until != null) put("until", Dates.dateStr(it.repeat.until))
        }
        if (it.tentative) put("tentative", true)
        if (it.notes.isNotEmpty()) put("notes", it.notes)
        if (it.milestones.isNotEmpty()) put("dots", it.milestones.map { m ->
            linkedMapOf<String, Any?>("date" to Dates.dateStr(m.date), "label" to m.label).apply { if (m.time != null) put("time", Dates.timeStr(m.time)) }
        })
        if (it.reminders.isNotEmpty()) put("remind", it.reminders)
        if (it.priority != Priority.NONE) put("priority", it.priority.name.lowercase())
        if (data.focus[it.date]?.ref == "i/" + it.id) put("focus", true)
    }

    /** Pulls the JSON out of whatever was pasted: a fenced block, a bare object, or text around it. */
    fun extractJson(pasted: String): String? {
        val fence = Regex("```(?:simplified|json)?\\s*([\\s\\S]*?)```").find(pasted)
        val body = fence?.groupValues?.get(1) ?: pasted
        val a = body.indexOf('{')
        val b = body.lastIndexOf('}')
        if (a < 0 || b <= a) return null
        return body.substring(a, b + 1)
    }

    fun parse(pasted: String, data: AppData, now: Long): ImportBundle {
        val json = extractJson(pasted) ?: return ImportBundle(emptyList(), emptyList(), emptyList(), listOf("No Simplified code found in the pasted text."))
        val root = try {
            Json.parse(json) as? Map<String, Any?>
        } catch (e: Exception) {
            null
        } ?: return ImportBundle(emptyList(), emptyList(), emptyList(), listOf("The code is damaged: it is not valid JSON."))
        val warnings = ArrayList<String>()
        val catIds = data.categories.associateBy { it.id }
        val catByName = data.categories.associateBy { it.name.lowercase() }
        fun cat(v: Any?): String {
            val s = (v as? String)?.trim()?.lowercase() ?: return data.settings.defaultCategory
            return catIds[s]?.id ?: catByName[s]?.id ?: data.settings.defaultCategory.also { warnings += "Unknown category \"$s\", used ${data.category(it).name}." }
        }
        fun str(m: Map<String, Any?>, vararg keys: String): String? = keys.firstNotNullOfOrNull { m[it] as? String }

        val focus = LinkedHashMap<LocalDate, DayFocus>()
        val focusRaw = root["focus"]
        (focusRaw as? List<Any?> ?: listOfNotNull(focusRaw as? Map<String, Any?>)).forEach { raw ->
            val m = raw as? Map<String, Any?> ?: return@forEach
            val day = Dates.parseDate(str(m, "date", "day"))
            val text = str(m, "text", "title")?.trim()?.take(Codec.FOCUS_MAX).orEmpty()
            if (day == null || text.isEmpty()) warnings += "Skipped a focus without a date or words."
            else focus[day] = DayFocus(text)
        }
        val items = (root["items"] as? List<Any?>).orEmpty().mapNotNull { raw ->
            val m = raw as? Map<String, Any?> ?: return@mapNotNull null
            val title = str(m, "title", "name")?.trim().orEmpty()
            val date = Dates.parseDate(str(m, "date", "start", "startDate"))
            if (title.isEmpty() || date == null) { warnings += "Skipped an item without a title or date."; return@mapNotNull null }
            val id = Defaults.newId()
            if (m["focus"] == true || (m["focus"] as? String)?.lowercase() in setOf("yes", "true")) focus[date] = DayFocus(title, "i/$id")
            val freq = when ((m["repeat"] as? String)?.lowercase()) {
                "daily" -> Freq.DAILY; "weekly" -> Freq.WEEKLY; "monthly" -> Freq.MONTHLY; "yearly" -> Freq.YEARLY; else -> Freq.NONE
            }
            val days = (m["days"] as? List<Any?>).orEmpty().mapNotNull { (it as? String)?.uppercase()?.take(2)?.let { c -> dayCodes.indexOf(c).takeIf { i -> i >= 0 }?.plus(1) } }
            val type = when ((m["type"] as? String)?.lowercase()) { "task" -> ItemType.TASK; "note" -> ItemType.NOTE; else -> ItemType.EVENT }
            val end = Dates.parseDate(str(m, "end", "endDate"))?.takeIf { it >= date }
            val plain = Repeat(freq, ((m["every"] as? Number)?.toInt() ?: 1).coerceAtLeast(1), if (freq == Freq.WEEKLY) days.sorted() else emptyList(), Dates.parseDate(str(m, "until")))
            val on = (m["on"] as? String)?.let { w -> SmartWords.read(w, plain.copy(freq = Freq.MONTHLY)) } ?: plain
            val rep = (m["holidays"] as? String)?.let { w -> SmartWords.holiday(w) }?.let { h -> if (on.isRepeating) on.copy(holiday = h) else on } ?: on
            Recurrence.aligned(Item(
                id = id, title = title, emoji = (m["emoji"] as? String).orEmpty(), type = type, category = cat(m["category"]),
                date = date, time = Dates.parseTime(str(m, "time", "startTime")), endDate = end, endTime = Dates.parseTime(str(m, "endTime")),
                repeat = rep,
                tentative = m["tentative"] == true, notes = str(m, "notes", "description").orEmpty(),
                milestones = (m["dots"] as? List<Any?> ?: m["milestones"] as? List<Any?>).orEmpty().mapNotNull { d ->
                    val dm = d as? Map<String, Any?> ?: return@mapNotNull null
                    val dd = Dates.parseDate(dm["date"] as? String) ?: return@mapNotNull null
                    Milestone(Defaults.newId(), dd, Dates.parseTime(dm["time"] as? String), (dm["label"] as? String).orEmpty())
                },
                reminders = (m["remind"] as? List<Any?>).orEmpty().mapNotNull { (it as? Number)?.toInt() }.filter { it >= 0 },
                source = Source.CLAUDE, createdAt = now, updatedAt = now,
                priority = Priority.parse(m["priority"]) ?: Priority.NONE,
            ), data.daysOff)
        }
        val lists = (root["lists"] as? List<Any?>).orEmpty().mapNotNull { raw ->
            val m = raw as? Map<String, Any?> ?: return@mapNotNull null
            val title = (m["title"] as? String)?.trim().orEmpty().ifEmpty { return@mapNotNull null }
            val tasks = (m["tasks"] as? List<Any?>).orEmpty().mapNotNull { t ->
                when (t) {
                    is String -> ListTask(Defaults.newId(), t)
                    is Map<*, *> -> {
                        val tm = t as Map<String, Any?>
                        val text = (tm["text"] as? String)?.trim().orEmpty()
                        if (text.isEmpty()) null else ListTask(Defaults.newId(), text, (tm["section"] as? String).orEmpty(), Dates.parseDate(tm["due"] as? String), Dates.parseTime(tm["dueTime"] as? String), (tm["notes"] as? String).orEmpty(), tm["done"] == true,
                            priority = Priority.parse(tm["priority"]) ?: Priority.NONE)
                    }
                    else -> null
                }
            }
            TaskList(Defaults.newId(), title, cat(m["category"]), (m["emoji"] as? String).orEmpty(), tasks.map { it.section }.distinct().filter { it.isNotEmpty() }, tasks, now)
        }
        val layers = (root["layers"] as? List<Any?>).orEmpty().mapNotNull { raw ->
            val m = raw as? Map<String, Any?> ?: return@mapNotNull null
            val kind = when ((m["kind"] as? String)?.lowercase()) { "office" -> LayerKind.OFFICE; "season" -> LayerKind.SEASON; "goal" -> LayerKind.GOAL; else -> LayerKind.HOLIDAY }
            val date = Dates.parseDate(str(m, "date", "start")) ?: return@mapNotNull null
            val title = (m["title"] as? String)?.trim().orEmpty().ifEmpty { return@mapNotNull null }
            LayerEntry(Defaults.newId(), kind, title, date, Dates.parseDate(str(m, "end", "endDate"))?.takeIf { it >= date }, (m["note"] as? String).orEmpty())
        }
        val life = Codec.lifeFromMap(root["life"] as? Map<String, Any?>).takeIf { it.birth != null || it.chapters.isNotEmpty() }?.let { l ->
            l.copy(chapters = l.chapters.mapIndexed { i, c -> if (((root["life"] as Map<String, Any?>)["chapters"] as? List<Any?>)?.any { (it as? Map<String, Any?>)?.get("name") == c.name && it["color"] != null } == true) c else c.copy(color = LifeGrid.COLORS[i % LifeGrid.COLORS.size]) })
        }
        return ImportBundle(items, lists, layers, warnings.distinct(), focus, life)
    }

    /**
     * The focus to save once the chosen items are in. A focus on an item that was left out because
     * the calendar already has it moves to the item already there; failing that it keeps its words.
     */
    fun resolveFocus(b: ImportBundle, keptIds: Set<String>, data: AppData): Map<LocalDate, DayFocus> = b.focus.mapValues { (_, f) ->
        val id = f.ref?.removePrefix("i/") ?: return@mapValues f
        if (id in keptIds) return@mapValues f
        val orig = b.items.firstOrNull { it.id == id } ?: return@mapValues f.copy(ref = null)
        val there = data.items.firstOrNull { it.title.equals(orig.title, ignoreCase = true) && it.date == orig.date }
        f.copy(ref = there?.let { "i/" + it.id })
    }

    /** True when the calendar already has an item with the same title on the same day. */
    fun isDuplicate(item: Item, data: AppData): Boolean =
        data.items.any { it.title.equals(item.title, ignoreCase = true) && it.date == item.date }
}

/** Reads a pasted holiday list, one per line: "26 Jan 2027 Republic Day", "2027-01-26 – Republic Day", "26/01/2027 Republic Day". */
object HolidayPaste {
    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    fun parse(text: String, kind: LayerKind, defaultYear: Int): List<LayerEntry> = text.lines().mapNotNull { raw ->
        val line = raw.trim().trimStart('-', '•', '*', ' ').trim()
        if (line.isEmpty()) return@mapNotNull null
        var date: LocalDate? = null
        var rest = line
        Regex("(\\d{4})-(\\d{1,2})-(\\d{1,2})").find(line)?.let { m ->
            date = runCatching { LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }.getOrNull()
            rest = line.removeRange(m.range)
        }
        if (date == null) Regex("(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{2,4})").find(line)?.let { m ->
            val y = m.groupValues[3].toInt().let { if (it < 100) 2000 + it else it }
            date = runCatching { LocalDate.of(y, m.groupValues[2].toInt(), m.groupValues[1].toInt()) }.getOrNull()
            rest = line.removeRange(m.range)
        }
        if (date == null) Regex("(?i)(\\d{1,2})(?:st|nd|rd|th)?\\s+([a-z]{3,9})\\.?,?(?:\\s+(\\d{4}))?").find(line)?.let { m ->
            val mi = months.indexOf(m.groupValues[2].lowercase().take(3))
            if (mi >= 0) {
                val y = m.groupValues[3].ifEmpty { defaultYear.toString() }.toInt()
                date = runCatching { LocalDate.of(y, mi + 1, m.groupValues[1].toInt()) }.getOrNull()
                rest = line.removeRange(m.range)
            }
        }
        if (date == null) Regex("(?i)([a-z]{3,9})\\.?\\s+(\\d{1,2})(?:st|nd|rd|th)?,?(?:\\s+(\\d{4}))?").find(line)?.let { m ->
            val mi = months.indexOf(m.groupValues[1].lowercase().take(3))
            if (mi >= 0) {
                val y = m.groupValues[3].ifEmpty { defaultYear.toString() }.toInt()
                date = runCatching { LocalDate.of(y, mi + 1, m.groupValues[2].toInt()) }.getOrNull()
                rest = line.removeRange(m.range)
            }
        }
        val d = date ?: return@mapNotNull null
        val dayNames = Regex("(?i)\\b(mon|tue|wed|thu|fri|sat|sun)[a-z]*\\b")
        val title = dayNames.replace(rest, "").trim().trim('-', '–', ':', '|', ',', ' ', '\t').replace(Regex("\\s{2,}"), " ")
        LayerEntry(Defaults.newId(), kind, title.ifEmpty { "Holiday" }, d)
    }
}
