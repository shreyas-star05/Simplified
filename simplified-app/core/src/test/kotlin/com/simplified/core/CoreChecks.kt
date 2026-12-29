package com.simplified.core

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Plain checks with no test framework, so they run both under Gradle (CoreTest) and with a bare
 * kotlinc build (Main.kt) before anything is pushed.
 */
object CoreChecks {
    private val failures = ArrayList<String>()
    private var count = 0
    private val zone: ZoneId = ZoneId.of("Asia/Kolkata")

    private fun check(name: String, ok: Boolean, detail: () -> String = { "" }) {
        count++
        if (!ok) failures += "$name ${detail()}"
    }

    private fun <T> eq(name: String, actual: T, expected: T) = check(name, actual == expected) { "expected <$expected> got <$actual>" }

    private fun d(s: String) = LocalDate.parse(s)
    private fun item(title: String, date: String, block: (Item) -> Item = { it }) = block(Item(id = title, title = title, date = d(date)))

    fun run(): Pair<Int, List<String>> {
        failures.clear(); count = 0
        recurrence(); rrules(); layouts(); codec(); sync(); imports(); masking(); reminders(); timeline(); export(); holidayPaste(); smartRepeats(); life(); priorities(); today(); v12(); speech()
        return count to failures.toList()
    }

    private fun speech() {
        val (n, bad) = SpeechChecks.failures()
        count += n
        failures += bad
        val now = SpeechChecks.now
        fun one(said: String, at: java.time.LocalDateTime = now) = Speech.parse(said, at, SpeechChecks.data).single()
        // the rule that matters most: an hour is saved only when it was really said
        val open = one("call mom tomorrow at 7")
        eq("an hour without AM or PM stays a question", open.time, null)
        eq("and its words are kept if nobody answers", open.savedTitle, "Call mom at 7")
        eq("nothing said about time means no time", one("call mom tomorrow evening").time, null)
        eq("today at 7, said at noon, is 7 PM", one("call mom today at 7").time, LocalTime.of(19, 0))
        val choice = one("wake up at 5:30").timeChoices
        eq("each choice brings its own day", choice.map { it.date to it.time }, listOf(d("2026-12-25") to LocalTime.of(17, 30), d("2026-12-26") to LocalTime.of(5, 30)))
        eq("past midnight, tomorrow can be two days", one("call the bank tomorrow", java.time.LocalDateTime.parse("2026-12-26T00:40")).dateChoices, listOf(d("2026-12-26"), d("2026-12-27")))
        // saving
        val s = Settings(defaultReminders = listOf(30))
        val item = Speech.toItem(one("remind me to pay the electricity bill on 28th at 6 pm it's urgent"), "x", s)
        eq("saved as asked", listOf(item.title, item.type, item.date, item.time, item.priority, item.reminders, item.category), listOf("Pay the electricity bill", ItemType.TASK, d("2026-12-28"), LocalTime.of(18, 0), Priority.HIGH, listOf(0), "finance"))
        eq("the usual reminder when none was asked for", Speech.toItem(one("buy milk"), "y", s).reminders, listOf(30))
        eq("an event has no priority dot", Speech.toItem(one("meeting on Monday at 3 pm").copy(priority = Priority.HIGH), "z", s).priority, Priority.NONE)
        eq("a list task has no due day unless one was said", Speech.toListTask(one("add milk to my shopping list"), "l").due, null)
        eq("or the day that was said", Speech.toListTask(one("add milk to my shopping list on Monday"), "l").due, d("2026-12-28"))
        // doubles
        val has = SpeechChecks.data.copy(items = listOf(item("Buy milk", "2026-12-25"), item("Gym", "2026-12-21") { it.copy(repeat = Repeat(Freq.DAILY)) }))
        check("already on that day", Speech.alreadyThere(has, one("buy milk")))
        check("not on another day", !Speech.alreadyThere(has, one("buy milk tomorrow")))
        check("a repeat counts on its days", Speech.alreadyThere(has, one("gym tomorrow")))
        // joining a wrong split back together
        val two = Speech.parse("go to the market tomorrow and buy vegetables", now, SpeechChecks.data)
        eq("split in two", two.size, 2)
        eq("and joined again", Speech.join(two[0], two[1]).let { it.title to it.date }, "Go to the market and buy vegetables" to d("2026-12-26"))
        check("silence gives nothing", Speech.parse("", now).isEmpty() && Speech.parse("um uh okay so", now).size <= 1)
        // whatever is said, it must not crash or lose a task's title
        val words = "call buy at 5 7 pm am and then no wait sorry tomorrow on Friday 28th December remind me to , . | the for urgent every day scratch that milk Rahul from 3 half past".split(" ")
        val rnd = java.util.Random(7)
        repeat(4000) {
            val said = (1..1 + rnd.nextInt(14)).joinToString(" ") { words[rnd.nextInt(words.size)] }.replace("|", "\n")
            val out = try { Speech.parse(said, now, SpeechChecks.data) } catch (e: Exception) { check("no crash on <$said>", false) { e.toString() }; emptyList() }
            if (out.any { it.title.isBlank() || (it.endDate != null && it.endDate!! <= it.date) || (it.endTime != null && it.time == null) }) check("sound tasks from <$said>", false) { out.toString() }
        }
    }

    private fun recurrence() {
        val fri = item("fri", "2026-12-11") { it.copy(repeat = Repeat(Freq.WEEKLY)) }
        eq("weekly fridays in Dec", Recurrence.startDates(fri, d("2026-12-01"), d("2026-12-31")), listOf(d("2026-12-11"), d("2026-12-18"), d("2026-12-25")))
        val m31 = item("m31", "2027-01-31") { it.copy(repeat = Repeat(Freq.MONTHLY)) }
        eq("monthly 31st skips short months", Recurrence.startDates(m31, d("2027-01-01"), d("2027-05-31")), listOf(d("2027-01-31"), d("2027-03-31"), d("2027-05-31")))
        val leap = item("leap", "2024-02-29") { it.copy(repeat = Repeat(Freq.YEARLY)) }
        eq("yearly leap day", Recurrence.startDates(leap, d("2024-01-01"), d("2029-01-01")), listOf(d("2024-02-29"), d("2028-02-29")))
        val every2 = item("e2", "2026-12-01") { it.copy(repeat = Repeat(Freq.DAILY, interval = 2, until = d("2026-12-07"))) }
        eq("every 2 days until", Recurrence.startDates(every2, d("2026-12-01"), d("2026-12-31")), listOf(d("2026-12-01"), d("2026-12-03"), d("2026-12-05"), d("2026-12-07")))
        val counted = item("c", "2026-12-01") { it.copy(repeat = Repeat(Freq.DAILY, count = 3, exDates = setOf(d("2026-12-02")))) }
        eq("count with skipped date", Recurrence.startDates(counted, d("2026-11-01"), d("2026-12-31")), listOf(d("2026-12-01"), d("2026-12-03")))
        val mwf = item("mwf", "2026-12-07") { it.copy(repeat = Repeat(Freq.WEEKLY, interval = 2, byDays = listOf(1, 3, 5))) }
        eq("fortnightly Mon/Wed/Fri", Recurrence.startDates(mwf, d("2026-12-07"), d("2026-12-27")), listOf(d("2026-12-07"), d("2026-12-09"), d("2026-12-11"), d("2026-12-21"), d("2026-12-23"), d("2026-12-25")))
        val farWeekly = item("far", "2020-01-03") { it.copy(repeat = Repeat(Freq.WEEKLY, interval = 3)) }
        val far = Recurrence.startDates(farWeekly, d("2026-12-01"), d("2026-12-31"))
        check("far weekly is every 3 weeks from start", far.isNotEmpty() && far.all { java.time.temporal.ChronoUnit.WEEKS.between(d("2020-01-03"), it) % 3 == 0L && it.dayOfWeek == java.time.DayOfWeek.FRIDAY }) { far.toString() }
        val span = item("span", "2026-12-14") { it.copy(endDate = d("2026-12-18")) }
        eq("span seen from inside", Recurrence.occurrences(span, d("2026-12-16"), d("2026-12-16")).map { it.start to it.end }, listOf(d("2026-12-14") to d("2026-12-18")))
        val monthlySpanEnd = item("ms", "2026-11-30") { it.copy(endDate = d("2026-12-02"), repeat = Repeat(Freq.MONTHLY)) }
        check("repeating span covering month start", Recurrence.occurrences(monthlySpanEnd, d("2026-12-01"), d("2026-12-01")).size == 1)
    }

    private fun smartRepeats() {
        val year = AppData(layers = Holidays.builtIn())
        val off = year.daysOff
        fun dates(it: Item, from: String, to: String, o: DaysOff = off) = Recurrence.startDates(it, d(from), d(to), o).map { x -> x.toString() }
        fun mk(date: String, r: Repeat, o: DaysOff = off) = Recurrence.aligned(item("s", date) { it.copy(repeat = r) }, o)
        // last working day: 31 Jan 2027 is a Sunday, 31 Mar a Wednesday, 30 Apr a Friday
        val lwd = mk("2026-12-30", Repeat(Freq.MONTHLY, monthRule = MonthRule.WORKDAY, nth = -1))
        eq("last working day starts on it", lwd.date, d("2026-12-31"))
        eq("last working day of each month", dates(lwd, "2026-12-01", "2027-05-31"), listOf("2026-12-31", "2027-01-29", "2027-02-26", "2027-03-31", "2027-04-30", "2027-05-31"))
        eq("first working day steps over a holiday", dates(mk("2027-04-20", Repeat(Freq.MONTHLY, monthRule = MonthRule.WORKDAY, nth = 1)), "2027-05-01", "2027-06-30"), listOf("2027-05-03", "2027-06-01"))
        // 2nd Saturday
        val sat = mk("2027-01-01", Repeat(Freq.MONTHLY, monthRule = MonthRule.WEEKDAY, nth = 2, byDays = listOf(6)))
        eq("every 2nd Saturday", dates(sat, "2027-01-01", "2027-04-30"), listOf("2027-01-09", "2027-02-13", "2027-03-13", "2027-04-10"))
        eq("5th Saturdays only where there is one", dates(mk("2027-01-01", Repeat(Freq.MONTHLY, monthRule = MonthRule.WEEKDAY, nth = 5, byDays = listOf(6))), "2027-01-01", "2027-07-31"), listOf("2027-01-30", "2027-05-29", "2027-07-31"))
        eq("last day of the month", dates(mk("2027-01-10", Repeat(Freq.MONTHLY, monthRule = MonthRule.LAST_DAY)), "2027-01-01", "2027-03-31"), listOf("2027-01-31", "2027-02-28", "2027-03-31"))
        eq("every 2 months keeps the rule", dates(mk("2027-01-01", Repeat(Freq.MONTHLY, 2, monthRule = MonthRule.WEEKDAY, nth = 2, byDays = listOf(6))), "2027-01-01", "2027-06-30"), listOf("2027-01-09", "2027-03-13", "2027-05-08"))
        eq("every Friday picked on a Wednesday", mk("2026-12-30", Repeat(Freq.WEEKLY, byDays = listOf(5))).date, d("2027-01-01"))
        eq("every 2 weeks keeps its weeks", mk("2026-12-30", Repeat(Freq.WEEKLY, 2, byDays = listOf(1))).let { it.date to dates(it, "2026-12-30", "2027-02-01") }, d("2027-01-11") to listOf("2027-01-11", "2027-01-25"))
        // days off
        val fri = mk("2027-03-19", Repeat(Freq.WEEKLY, holiday = HolidayRule.SKIP))
        eq("weekly skips a holiday", dates(fri, "2027-03-15", "2027-04-05"), listOf("2027-03-19", "2027-04-02"))
        eq("or moves to the working day before", dates(fri.copy(repeat = fri.repeat.copy(holiday = HolidayRule.BEFORE)), "2027-03-20", "2027-04-05"), listOf("2027-03-25", "2027-04-02"))
        eq("or after, past the weekend", dates(fri.copy(repeat = fri.repeat.copy(holiday = HolidayRule.AFTER)), "2027-03-20", "2027-04-05"), listOf("2027-03-29", "2027-04-02"))
        eq("a moved day is found from inside a small range", dates(fri.copy(repeat = fri.repeat.copy(holiday = HolidayRule.AFTER)), "2027-03-29", "2027-03-29"), listOf("2027-03-29"))
        eq("a weekly Saturday is not a day off by itself", dates(mk("2027-01-02", Repeat(Freq.WEEKLY, holiday = HolidayRule.SKIP)), "2027-01-01", "2027-01-31"), listOf("2027-01-02", "2027-01-09", "2027-01-16", "2027-01-23", "2027-01-30"))
        val emi = item("emi", "2026-11-08") { it.copy(repeat = Repeat(Freq.MONTHLY, holiday = HolidayRule.BEFORE)) }
        eq("EMI on the 8th, working day before", dates(emi, "2026-11-01", "2027-02-28"), listOf("2026-11-06", "2026-12-08", "2027-01-08", "2027-02-08"))
        eq("every working day", dates(mk("2027-01-22", Repeat(Freq.DAILY, holiday = HolidayRule.SKIP)), "2027-01-22", "2027-01-29"), listOf("2027-01-22", "2027-01-25", "2027-01-27", "2027-01-28", "2027-01-29"))
        eq("skipping one date still works", dates(lwd.copy(repeat = lwd.repeat.copy(exDates = setOf(d("2027-01-29")))), "2027-01-01", "2027-02-28"), listOf("2027-02-26"))
        eq("until is kept", dates(lwd.copy(repeat = lwd.repeat.copy(until = d("2027-02-10"))), "2026-12-01", "2027-05-31"), listOf("2026-12-31", "2027-01-29"))
        // the office list decides for its own year
        val office = year.copy(layers = year.layers + LayerEntry("o", LayerKind.OFFICE, "Founders day", d("2027-01-29")))
        eq("office list replaces public holidays that year", dates(lwd, "2027-01-01", "2027-01-31", office.daysOff), listOf("2027-01-28"))
        check("and a public holiday is a working day then", !office.daysOff.isOff(d("2027-01-26")) && off.isOff(d("2027-01-26")))
        eq("reads the calendar's own list", CalendarIndex(office.copy(items = listOf(lwd)), d("2027-01-01"), d("2027-01-31")).occs.map { it.start }, listOf(d("2027-01-28")))
        // words
        eq("words: last working day", Recurrence.describe(lwd.repeat, lwd.date), "last working day of every month")
        eq("words: 2nd Saturday", Recurrence.describe(sat.repeat.copy(holiday = HolidayRule.SKIP), sat.date), "2nd Saturday of every month, not on holidays")
        eq("words: EMI", Recurrence.describe(emi.repeat, emi.date), "every month on the 8th, or the working day before")
        for (w in listOf("last working day", "first working day", "2nd Saturday", "last Friday", "last day")) eq("words round trip: $w", SmartWords.rule(SmartWords.read(w)!!, d("2027-01-01")), w)
        // said on Christmas Day, a Friday
        val spoken = Speech.parse("team call every Friday at 9 pm except holidays", SpeechChecks.now, year).single()
        eq("spoken: the first one isn't on a holiday", spoken.date to spoken.repeat.holiday, d("2027-01-01") to HolidayRule.SKIP)
        eq("spoken: every working day", Speech.parse("stand up at 3 pm every working day", SpeechChecks.now, year).single().date, d("2026-12-28"))
        eq("no rule in plain words", SmartWords.read("every month"), null)
        // saving, older files, and Claude's code
        eq("saved and read back", Codec.repeatFromMap(Codec.repeatToMap(sat.repeat.copy(holiday = HolidayRule.AFTER))), sat.repeat.copy(holiday = HolidayRule.AFTER))
        val b = ImportCode.parse("""{"v":1,"items":[{"title":"Timesheet","date":"2027-01-05","repeat":"monthly","on":"last working day"},{"title":"Call","date":"2027-03-26","repeat":"weekly","holidays":"before"}]}""", year, 0)
        eq("from Claude's code", b.items.map { it.date to Recurrence.describe(it.repeat, it.date) }, listOf(d("2027-01-29") to "last working day of every month", d("2027-03-26") to "every Fri, or the working day before"))
        val again = ImportCode.parse(Json.write(mapOf("v" to 1, "items" to b.items.map { ImportCode.itemToClaude(it, year) })), year, 0)
        eq("and out again", again.items.map { it.repeat }, b.items.map { it.repeat })
        // the phone calendar
        val end = d("2027-12-31")
        val row = SyncLogic.toRow(lwd, zone, 60, off, end)
        eq("working days go out as dates", listOf(row.rrule, row.rdate!!.split(",").size, row.rdate!!.take(17), row.duration, row.dtEnd), listOf(null, 13, "20261231,20270129", "P1D", null))
        val row2 = SyncLogic.toRow(emi.copy(time = LocalTime.of(10, 0)), zone, 60, off, d("2026-12-31"))
        eq("a moved day is left out and added", listOf(row2.rrule, row2.exdate, row2.rdate), listOf("FREQ=MONTHLY", "20261108T043000Z", "20261106T043000Z"))
        eq("2nd Saturday goes out as a rule", SyncLogic.toRow(sat, zone, 60, off, end).let { it.rrule to it.rdate }, "FREQ=MONTHLY;BYDAY=2SA" to null)
        val linked = lwd.copy(sync = SyncMeta(7, SyncLogic.signatureHash(lwd, off, end)))
        val cal = CalRow(7, "s", "", row.dtStart, null, "P1D", true, null, null, false, false, false, "s")
        val quiet = SyncLogic.plan(year.copy(items = listOf(linked)), listOf(cal), zone, d("2026-12-31").atStartOfDay(zone).toInstant().toEpochMilli())
        check("nothing to do when nothing changed", quiet.isEmpty) { quiet.toString() }
        val renamed = SyncLogic.plan(year.copy(items = listOf(linked)), listOf(cal.copy(title = "Timesheet", dirty = true)), zone, d("2026-12-31").atStartOfDay(zone).toInstant().toEpochMilli()).changedItems.single()
        eq("renamed on the phone, still the last working day", renamed.title to renamed.repeat, "Timesheet" to lwd.repeat)
        eq("a new office list is sent to the phone", SyncLogic.plan(office.copy(items = listOf(linked)), listOf(cal), zone, d("2026-12-31").atStartOfDay(zone).toInstant().toEpochMilli()).updateRows.size, 1)
        val hint = SyncLogic.plan(year, listOf(CalRow(9, "Timesheet", "repeat: last working day of every month\nfrom: Claude", d("2027-01-04").atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli(), d("2027-01-05").atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli(), null, true, null, null, false, false, false, null)), zone, 0).newItems.single().second
        eq("Claude can say it in the notes", listOf(hint.date, hint.notes, SmartWords.rule(hint.repeat, hint.date)), listOf(d("2027-01-29"), "", "last working day"))
        eq("plain items keep their old signature", SyncLogic.signature(item("p", "2027-01-01")), "p|2027-01-01|null|2027-01-01|null|null|[]||false")
    }

    private fun life() {
        val b = d("2000-02-29")
        eq("born today is the first box", LifeGrid.boxOf(b, b), LifeGrid.Box(0, 0))
        eq("before birth has no box", LifeGrid.boxOf(b, d("2000-02-28")), null)
        eq("29 Feb turns one on 1 March", LifeGrid.boxOf(b, d("2001-03-01")), LifeGrid.Box(1, 0))
        eq("and the day before is the last box", LifeGrid.boxOf(b, d("2001-02-28")), LifeGrid.Box(0, 51))
        val birth = d("1998-07-14")
        var day = birth; var prev = LifeGrid.Box(0, -1); var ok = true
        while (day < d("2030-01-01")) {
            val x = LifeGrid.boxOf(birth, day)!!
            if (x.week !in 0..51 || day < LifeGrid.first(birth, x) || day > LifeGrid.last(birth, x) || x.age < prev.age || (x.age == prev.age && x.week < prev.week)) ok = false
            prev = x; day = day.plusDays(1)
        }
        check("every day has one box, in order", ok)
        val l = Life(birth, 90, listOf(Chapter("a", "College", d("2016-08-01"), d("2020-05-31")), Chapter("b", "Job", d("2020-07-01")), Chapter("c", "Pune", d("2019-01-01"), d("2019-12-31"))))
        fun ch(s: String) = LifeGrid.chapterOf(l, LifeGrid.boxOf(birth, d(s))!!, d("2026-12-30"))?.name
        eq("chapters", listOf(ch("2017-01-01"), ch("2019-06-01"), ch("2020-06-15"), ch("2026-12-30"), ch("2027-06-01")), listOf("College", "Pune", null, "Job", null))
        eq("stats", LifeGrid.stats(l, d("2026-12-30")).let { listOf(it!!.age, it.weeksLived, it.weeksLeft, it.percent, it.weeksToBirthday) }, listOf(28, 28 * 52 + 24, 90 * 52 - (28 * 52 + 24), 31, 28))
        eq("nothing without a birth date", LifeGrid.stats(Life(), d("2026-12-30")), null)
        val data = AppData(life = l, layers = listOf(LayerEntry("g", LayerKind.GOAL, "Run a marathon", d("2028-01-16"))), items = listOf(item("Goa", "2026-12-14") { it.copy(endDate = d("2026-12-18")) }, item("Day out", "2026-12-14")))
        eq("goals and trips are marked", LifeGrid.marks(data).values.flatten().toSet(), setOf("Run a marathon", "Goa"))
        eq("saved and read back", Codec.fromJson(Codec.toJson(data)).life, l.copy(chapters = l.chapters.sortedBy { it.start }))
        eq("an older file has no life grid", Codec.fromJson("""{"format":"simplified-data"}""").life, Life())
        val code = ImportCode.parse("""{"v":1,"life":{"birth":"1998-07-14","chapters":[{"name":"School","start":"2004-06-01","end":"2014-05-31"},{"name":"Job","start":"2020-07-01"}]}}""", AppData(), 0)
        eq("chapters from a code get their own colours", code.life!!.chapters.map { it.color }, LifeGrid.COLORS.take(2))
        check("your birth date is never in an export", "1998" !in Exporter.code(data, d("2026-12-01"), d("2026-12-31")))
    }

    private fun rrules() {
        val r = Repeat(Freq.WEEKLY, 2, listOf(5, 1), until = d("2027-03-31"))
        val rule = Recurrence.toRRule(r)
        eq("rrule text", rule, "FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,FR;UNTIL=20270331T235959Z")
        eq("rrule round trip", Recurrence.fromRRule(rule), Repeat(Freq.WEEKLY, 2, listOf(1, 5), d("2027-03-31")))
        eq("nth weekday", Recurrence.fromRRule("FREQ=MONTHLY;BYDAY=2SA"), Repeat(Freq.MONTHLY, byDays = listOf(6), monthRule = MonthRule.WEEKDAY, nth = 2))
        eq("nth weekday the other way", Recurrence.fromRRule("FREQ=MONTHLY;BYDAY=FR;BYSETPOS=-1"), Repeat(Freq.MONTHLY, byDays = listOf(5), monthRule = MonthRule.WEEKDAY, nth = -1))
        eq("last weekday of the month", Recurrence.fromRRule("FREQ=MONTHLY;BYDAY=MO,TU,WE,TH,FR;BYSETPOS=-1"), Repeat(Freq.MONTHLY, monthRule = MonthRule.WORKDAY, nth = -1))
        eq("last day of the month", Recurrence.fromRRule("FREQ=MONTHLY;BYMONTHDAY=-1"), Repeat(Freq.MONTHLY, monthRule = MonthRule.LAST_DAY))
        eq("a rule it can't show", Recurrence.fromRRule("FREQ=MONTHLY;BYDAY=2SA,4SA"), null)
        eq("plain monthly", Recurrence.fromRRule("RRULE:FREQ=MONTHLY"), Repeat(Freq.MONTHLY))
        eq("duration P1D", Recurrence.durationSeconds("P1D"), 86400L)
        eq("duration PT1H30M", Recurrence.durationSeconds("PT1H30M"), 5400L)
        eq("duration PT3600S", Recurrence.durationSeconds("PT3600S"), 3600L)
        eq("describe weekly", Recurrence.describe(Repeat(Freq.WEEKLY), d("2026-12-11")), "every Fri")
        eq("time parse 9 pm", Dates.parseTime("9 PM"), LocalTime.of(21, 0))
        eq("time parse 21:30", Dates.parseTime("21:30"), LocalTime.of(21, 30))
        eq("time parse 12am", Dates.parseTime("12am"), LocalTime.MIDNIGHT)
    }

    private fun layouts() {
        val base = AppData(settings = Settings(weekStart = 1))
        val trip = item("trip", "2026-12-15") { it.copy(time = LocalTime.of(12, 0), endDate = d("2026-12-22"), category = "family",
            milestones = listOf(Milestone("m1", d("2026-12-16"), LocalTime.of(18, 0), "Admission"))) }
        val leave = item("leave", "2026-12-14") { it.copy(endDate = d("2026-12-21"), category = "leave") }
        val short = item("short", "2026-12-16") { it.copy(endDate = d("2026-12-17"), category = "work") }
        val data = base.copy(items = listOf(trip, leave, short))
        val index = CalendarIndex(data, d("2026-11-30"), d("2027-01-03"))
        val rows = MonthLayout.rows(2026, 12, index)
        eq("December 2026 has 5 week rows (Mon start)", rows.size, 5)
        val w3 = rows[2]
        eq("week 3 starts Mon 14 Dec", w3.start, d("2026-12-14"))
        val tripSeg = w3.segments.first { it.occ.item.id == "trip" }
        check("trip starts mid-day on Tuesday", kotlin.math.abs(tripSeg.x0 - 1.5f) < 0.001f) { "x0=${tripSeg.x0}" }
        check("trip runs to the end of the week", tripSeg.x1 == 7f && !tripSeg.endsHere)
        check("milestone dot at 18:00 Wed", kotlin.math.abs(tripSeg.dots.single().x - (2f + 0.75f)) < 0.001f)
        check("leave is not drawn as a line", w3.segments.none { it.occ.item.id == "leave" })
        eq("two lanes where trip and short overlap", w3.lanes, 2)
        check("leave tints the day", index.day(d("2026-12-19")).onLeave)
        val w4 = rows[3]
        check("trip continues next week and ends there", w4.segments.first { it.occ.item.id == "trip" }.let { it.x0 == 0f && it.endsHere })

        val a = item("a", "2026-12-07") { it.copy(time = LocalTime.of(10, 0), endTime = LocalTime.of(11, 0)) }
        val b = item("b", "2026-12-07") { it.copy(time = LocalTime.of(10, 30), endTime = LocalTime.of(12, 0)) }
        val c = item("c", "2026-12-07") { it.copy(time = LocalTime.of(13, 0)) }
        val idx2 = CalendarIndex(base.copy(items = listOf(a, b, c)), d("2026-12-07"), d("2026-12-07"))
        val blocks = WeekLayout.blocks(listOf(d("2026-12-07")), idx2)
        eq("overlap gives two columns", blocks.filter { it.occ.item.id in setOf("a", "b") }.map { it.cols }.toSet(), setOf(2))
        eq("separate block has one column", blocks.first { it.occ.item.id == "c" }.cols, 1)
        eq("default duration 60 min", blocks.first { it.occ.item.id == "c" }.endMin, 14 * 60)
    }

    private fun codec() {
        val sample = Samples.data(d("2026-12-06"))
        val json = Codec.toJson(sample)
        val back = Codec.fromJson(json)
        eq("codec round trip", Codec.toJson(back), json)
        eq("items survive", back.items.size, sample.items.size)
        check("holidays seeded", back.layers.count { it.builtIn } >= 40)
        val old = Codec.fromJson("{\"items\":[{\"title\":\"x\",\"date\":\"2026-01-01\"}]}")
        eq("old file gets defaults", old.categories.size, Defaults.categories().size)
    }

    private fun sync() {
        val data = AppData()
        val timed = item("t", "2026-12-11") { it.copy(time = LocalTime.of(21, 0), endTime = LocalTime.of(21, 45), repeat = Repeat(Freq.WEEKLY), notes = "cadence") }
        val row = SyncLogic.toRow(timed, zone, 60)
        check("recurring timed uses duration", row.dtEnd == null && row.duration == "PT2700S" && row.rrule == "FREQ=WEEKLY")
        val asCal = CalRow(1, row.title, row.description, row.dtStart, row.dtEnd, row.duration, row.allDay, row.rrule, null, row.tentative, false, false, "t")
        val back = SyncLogic.fromRow(asCal, timed, zone, data, isNew = false)
        eq("timed round trip", listOf(back.date, back.time, back.endTime, back.repeat, back.notes), listOf(timed.date, timed.time, timed.endTime, timed.repeat, timed.notes))

        val allDaySpan = item("s", "2026-12-14") { it.copy(endDate = d("2026-12-21")) }
        val r2 = SyncLogic.toRow(allDaySpan, zone, 60)
        check("all-day row in UTC", r2.allDay && r2.timezone == "UTC")
        val back2 = SyncLogic.fromRow(CalRow(2, r2.title, "", r2.dtStart, r2.dtEnd, r2.duration, true, null, null, false, false, false, "s"), allDaySpan, zone, data, false)
        eq("all-day span round trip", back2.date to back2.endDate, allDaySpan.date to allDaySpan.endDate)

        val multiTimed = item("mt", "2026-12-15") { it.copy(time = LocalTime.of(12, 0), endDate = d("2026-12-20"), endTime = LocalTime.of(10, 0)) }
        val r3 = SyncLogic.toRow(multiTimed, zone, 60)
        val back3 = SyncLogic.fromRow(CalRow(3, r3.title, "", r3.dtStart, r3.dtEnd, null, false, null, null, false, false, false, "mt"), multiTimed, zone, data, false)
        eq("timed multi-day round trip", listOf(back3.date, back3.time, back3.endDate, back3.endTime), listOf(multiTimed.date, multiTimed.time, multiTimed.endDate, multiTimed.endTime))

        val hints = SyncLogic.parseHints("Bring documents\ncategory: travel\ndot: 2026-12-16 18:00 Admission\ndot: 2026-12-20 Discharge\nfrom: Claude", data)
        check("hints read", hints.category == "travel" && hints.dots.size == 2 && hints.dots[0].time == LocalTime.of(18, 0) && hints.fromClaude && hints.notes == "Bring documents") { hints.toString() }

        // plan
        val pushed = timed.copy(sync = SyncMeta(10, SyncLogic.signatureHash(timed)))
        val changedLocally = item("loc", "2026-12-12") { it.copy(sync = SyncMeta(11, "old")) }
        val fresh = item("fresh", "2026-12-13")
        val gone = item("gone", "2026-12-14") { it.copy(sync = SyncMeta(12, "x")) }
        val app = data.copy(items = listOf(pushed, changedLocally, fresh, gone), pendingRowDeletes = setOf(14))
        val rows = listOf(
            CalRow(10, timed.title, timed.notes, row.dtStart, null, row.duration, false, row.rrule, null, false, false, false, "t"),
            CalRow(11, "loc", "", 0, 0, null, true, null, null, false, false, false, "loc"),
            CalRow(12, "gone", "", 0, 0, null, true, null, null, false, false, true, "gone"),
            CalRow(13, "Dentist", "category: health", r2.dtStart, r2.dtEnd, null, true, null, null, false, true, false, null, reminders = listOf(30)),
            CalRow(14, "old row", "", 0, 0, null, true, null, null, false, false, false, "deleted-in-app"),
        )
        val plan = SyncLogic.plan(app, rows, zone, 1000)
        eq("new row imported", plan.newItems.map { it.first }, listOf(13L))
        check("import reads hints and reminders", plan.newItems.single().second.let { it.category == "health" && it.reminders == listOf(30) && it.notes.isEmpty() })
        eq("deleted on phone removes item", plan.removedItemIds, listOf("gone"))
        eq("deleted row purged", plan.purgeRows, listOf(12L))
        eq("local change pushed", plan.updateRows.map { it.first }.toSet(), setOf(11L, 13L))
        eq("fresh item inserted", plan.insertRows.map { it.id }, listOf("fresh"))
        eq("pending delete removed", plan.deleteRows, listOf(14L))
        eq("phone reminders dropped after import", plan.removeReminderRows, listOf(13L))
        val dirtyEdit = rows[0].copy(dirty = true, title = "Cadence (moved)")
        val plan2 = SyncLogic.plan(data.copy(items = listOf(pushed)), listOf(dirtyEdit), zone, 2000)
        check("edit on phone updates app", plan2.changedItems.single().title == "Cadence (moved)" && plan2.updateRows.isEmpty() && plan2.markClean.single().first == 10L)
        val cancelled = CalRow(20, "", "", row.dtStart + 7 * 86_400_000L, null, null, false, null, null, false, true, false, null, originalId = 10, originalInstanceTime = row.dtStart + 7 * 86_400_000L, cancelled = true)
        val plan3 = SyncLogic.plan(data.copy(items = listOf(pushed)), listOf(rows[0], cancelled), zone, 3000)
        eq("cancelled repeat becomes a skipped date", plan3.changedItems.single().repeat.exDates, setOf(d("2026-12-18")))
    }

    private fun imports() {
        val code = """
            Here you go:
            ```simplified
            {"v":1,"items":[{"title":"Terumo cadence","date":"2026-12-11","time":"9 PM","repeat":"weekly","category":"Work","remind":[15]},
            {"title":"Pune trip","date":"2026-12-15","time":"12:00","end":"2026-12-20","category":"family","dots":[{"date":"2026-12-16","time":"18:00","label":"Admission"}]}],
            "lists":[{"title":"Pre-trip","tasks":["Book hotel",{"text":"Pack","section":"Bags","due":"2026-12-14"}]}],
            "layers":[{"kind":"office","title":"Office off","date":"2026-12-24"}]}
            ```
        """.trimIndent()
        val b = ImportCode.parse(code, AppData(), 5)
        eq("import counts", listOf(b.items.size, b.lists.size, b.layers.size), listOf(2, 1, 1))
        check("import fields", b.items[0].let { it.time == LocalTime.of(21, 0) && it.repeat.freq == Freq.WEEKLY && it.category == "work" && it.reminders == listOf(15) && it.source == Source.CLAUDE })
        check("import dots", b.items[1].milestones.single().label == "Admission")
        check("import list tasks", b.lists[0].tasks.size == 2 && b.lists[0].tasks[1].due == d("2026-12-14"))
        val bad = ImportCode.parse("hello", AppData(), 5)
        check("bad paste warns", bad.isEmpty && bad.warnings.isNotEmpty())
    }

    private fun masking() {
        val m = Masker(listOf(Mask("Tapasvi", "P1"), Mask("Ravi Kumar", "P2")), hideContacts = true)
        eq("mask names and contacts", m.apply("Call Dr Tapasvi at 98765 43210 or ravi kumar via a@b.com"), "Call Dr P1 at [phone] or P2 via [email]")
        eq("no partial word masking", Masker(listOf(Mask("Ravi", "P3")), false).apply("Ravindra met Ravi"), "Ravindra met P3")
    }

    private fun reminders() {
        val now = d("2026-12-06").atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val it1 = item("r", "2026-12-06") { it.copy(time = LocalTime.of(21, 0), reminders = listOf(15, 60)) }
        val it2 = item("ad", "2026-12-07") { it.copy(reminders = listOf(0)) }
        val past = item("p", "2026-12-06") { it.copy(time = LocalTime.of(9, 0), reminders = listOf(0)) }
        val list = TaskList("l", "L", tasks = listOf(ListTask("t", "Pay", due = d("2026-12-08"), remind = true)))
        val t = Reminders.upcoming(AppData(items = listOf(it1, it2, past), lists = listOf(list)), now, zone)
        eq("reminder order", t.map { it.key }, listOf("i:r:2026-12-06:60", "i:r:2026-12-06:15", "i:ad:2026-12-07:0", "t:l:t"))
        check("all-day reminder at 9 AM", t[2].at == d("2026-12-07").atTime(9, 0).atZone(zone).toInstant().toEpochMilli())
    }

    private fun timeline() {
        val data = Samples.data(d("2026-12-06"))
        val g = TimelineLayout.groups(data, d("2026-12-01"), d("2027-01-31"), emptySet())
        check("timeline has category groups", g.any { it.key == "cat:travel" } && g.any { it.key == "lists" }) { g.map { it.key }.toString() }
        val listGroup = g.first { it.key == "lists" }
        check("list bars have task dots", listGroup.bars.all { it.dots.isNotEmpty() })
        val byList = TimelineLayout.groups(data.copy(settings = data.settings.copy(timelineGroup = TimelineGroup.LIST)), d("2026-12-01"), d("2027-01-31"), emptySet())
        check("list grouping has plans first", byList.first { it.key != "layers" }.key == "plans")
    }

    private fun holidayPaste() {
        val pasted = "26 Jan 2027 Tuesday Republic Day\n2027-03-22 – Holi\n15/08/2027 Independence Day\nOct 29, 2027 Diwali\nnot a holiday line"
        val l = HolidayPaste.parse(pasted, LayerKind.OFFICE, 2027)
        eq("pasted holidays", l.map { it.date to it.title }, listOf(d("2027-01-26") to "Republic Day", d("2027-03-22") to "Holi", d("2027-08-15") to "Independence Day", d("2027-10-29") to "Diwali"))
    }

    private fun export() {
        val data = Samples.data(d("2026-12-06")).let { it.copy(masks = listOf(Mask("Goa", "P1"))) }
        val text = Exporter.text(data, Exporter.Options(d("2026-12-06"), d("2026-12-31")), d("2026-12-06"))
        check("export masks names", !Regex("\\bGoa\\b").containsMatchIn(text) && text.contains("P1 trip"))
        check("export lists lists", text.contains("### Before the trip"))
        check("export has prompt", text.trim().endsWith("Keep it practical."))
        val code = Exporter.code(data, d("2026-12-01"), d("2026-12-31"))
        val reparsed = ImportCode.parse(code, data, 1)
        check("export code imports back", reparsed.items.isNotEmpty() && reparsed.warnings.isEmpty()) { reparsed.warnings.toString() }
    }

    private fun priorities() {
        val hi = item("hi", "2026-12-09") { it.copy(type = ItemType.TASK, priority = Priority.HIGH) }
        val task = ListTask("t1", "Book hotel", due = d("2026-12-10"), priority = Priority.MEDIUM)
        val data = AppData(items = listOf(hi), lists = listOf(TaskList("l1", "Pre-op", tasks = listOf(task))),
            settings = Settings(look = Look.SOFT, startScreen = StartScreen.CALENDAR), dayNames = mapOf(d("2026-12-15") to "Pune trip"))
        val back = Codec.fromJson(Codec.toJson(data))
        eq("item priority survives", back.items.single().priority, Priority.HIGH)
        eq("task priority survives", back.lists.single().tasks.single().priority, Priority.MEDIUM)
        eq("look and home screen survive", back.settings.look to back.settings.startScreen, Look.SOFT to StartScreen.CALENDAR)
        eq("day names survive", back.dayNames, mapOf(d("2026-12-15") to "Pune trip"))
        val old = Codec.fromJson("{\"items\":[{\"title\":\"x\",\"date\":\"2026-01-01\",\"type\":\"task\"}],\"settings\":{\"theme\":\"dark\"}}")
        eq("old files: no priority, classic look, Today first", listOf(old.items.single().priority, old.settings.look, old.settings.startScreen), listOf(Priority.NONE, Look.CLASSIC, StartScreen.TODAY))
        check("no priority means no key", !Codec.toJson(AppData(items = listOf(item("p", "2026-12-09")))).contains("priority"))
        eq("priority words", listOf("High", "med", "!", "none", "soon").map { Priority.parse(it) }, listOf(Priority.HIGH, Priority.MEDIUM, Priority.LOW, Priority.NONE, null))
        val h = SyncLogic.parseHints("Call the clinic\npriority: high\nfrom: Claude", AppData())
        check("priority hint read and stripped", h.priority == Priority.HIGH && h.notes == "Call the clinic") { h.toString() }
        val row = SyncLogic.toRow(hi, zone, 60)
        val kept = SyncLogic.fromRow(CalRow(5, row.title, row.description, row.dtStart, row.dtEnd, row.duration, row.allDay, null, null, false, true, false, "hi"), hi, zone, AppData(), false)
        eq("phone edit keeps priority", kept.priority, Priority.HIGH)
        val code = "{\"items\":[{\"title\":\"Call HR\",\"date\":\"2026-12-10\",\"type\":\"task\",\"priority\":\"high\"}],\"lists\":[{\"title\":\"L\",\"tasks\":[{\"text\":\"X\",\"priority\":\"low\"}]}]}"
        val b = ImportCode.parse(code, AppData(), 1)
        check("import code reads priority", b.items.single().priority == Priority.HIGH && b.lists.single().tasks.single().priority == Priority.LOW)
        check("export code writes priority", ImportCode.itemToClaude(hi, AppData())["priority"] == "high")
    }

    private fun today() {
        val day = d("2026-12-09") // a Wednesday
        val a = item("a", "2026-12-09") { it.copy(type = ItemType.TASK, category = "work", done = true) }
        val b = item("b", "2026-12-09") { it.copy(type = ItemType.TASK, category = "work") }
        val gym = item("gym", "2026-12-07") { it.copy(type = ItemType.TASK, category = "health", repeat = Repeat(Freq.DAILY), doneOn = setOf(d("2026-12-09"))) }
        val ev = item("ev", "2026-12-09") { it.copy(category = "family", time = LocalTime.of(20, 0)) }
        val late = item("late", "2026-12-04") { it.copy(type = ItemType.TASK, category = "finance", time = LocalTime.of(9, 0), priority = Priority.HIGH) }
        val ancient = item("ancient", "2026-09-01") { it.copy(type = ItemType.TASK) }
        val doneLate = item("doneLate", "2026-12-05") { it.copy(type = ItemType.TASK, done = true) }
        val missedRepeat = item("missedRepeat", "2026-12-01") { it.copy(type = ItemType.TASK, repeat = Repeat(Freq.WEEKLY)) }
        val trip = item("trip", "2026-12-15") { it.copy(time = LocalTime.of(12, 0), endDate = d("2026-12-20"), category = "family",
            milestones = listOf(Milestone("m", d("2026-12-16"), null, "Admission"))) }
        val leave = item("leave", "2026-12-12") { it.copy(endDate = d("2026-12-21"), category = "leave") }
        val list = TaskList("pre", "Pre-op", category = "family", tasks = listOf(
            ListTask("x1", "Hotel", due = d("2026-12-09")),
            ListTask("x2", "X-ray", due = d("2026-12-07")),
            ListTask("x3", "Insurance", due = d("2026-12-11"), done = true),
        ))
        val data = AppData(items = listOf(a, b, gym, ev, late, ancient, doneLate, missedRepeat, trip, leave), lists = listOf(list))
        val index = CalendarIndex(data, d("2026-12-01"), d("2026-12-31"))

        val p = Today.progress(index, day)
        eq("progress counts tasks and list tasks", p.done to p.total, 2 to 4)
        eq("progress percent", p.percent, 50)
        val peb = Today.pebbles(index, day)
        eq("pebbles: biggest category first", peb.first().categoryId, "work")
        check("pebbles include event-only categories", peb.any { it.categoryId == "family" })
        eq("empty day has no pebbles", Today.pebbles(index, d("2026-12-03")).size, 0)

        eq("auto name on a work day", Today.dayName(data, index, day), "Work day")
        eq("auto name on a weekend", Today.dayName(data, index, d("2026-12-06")), "Day off")
        eq("a trip names its days", Today.dayName(data, index, d("2026-12-16")), "trip")
        eq("leave names the day", Today.dayName(data, index, d("2026-12-13")), "On leave")
        val named = Today.withDayName(data, d("2026-12-15"), "  Pune trip ")
        eq("your name wins", Today.dayName(named, CalendarIndex(named, d("2026-12-15"), d("2026-12-15")), d("2026-12-15")), "Pune trip")
        eq("blank name clears", Today.withDayName(named, d("2026-12-15"), " ").dayNames.isEmpty(), true)

        val carried = Today.carriedOver(data, day)
        eq("carried over: old tasks oldest first", carried.map { it.key }, listOf("i/late", "l/pre/x2"))
        val moved = Today.moveCarriedToToday(data, day, 99)
        check("move all keeps time and moves dates", moved.item("late")!!.let { it.date == day && it.time == LocalTime.of(9, 0) && it.updatedAt == 99L })
        eq("move all moves list due dates", moved.list("pre")!!.tasks.first { it.id == "x2" }.due, day)
        eq("nothing left to carry", Today.carriedOver(moved, day).size, 0)
        check("untouched items stay", moved.item("ancient")!!.date == d("2026-09-01") && moved.item("missedRepeat")!!.date == d("2026-12-01"))

        val up = Today.comingUp(index, day, 7)
        eq("coming up covers the next 7 days (daily gym)", up.map { it.date }, (10..16).map { d("2026-12-%02d".format(it)) })
        check("coming up hides leave rows but notes leave", up.first { it.date == d("2026-12-12") }.let { u -> u.onLeave && u.rows.none { (it as? AgendaRow.Entry)?.occ?.item?.id == "leave" } })
        fun tripRows(day: String) = up.first { it.date == d(day) }.rows.count { (it as? AgendaRow.Entry)?.occ?.item?.id == "trip" }
        check("middle of a trip only shows on a dot day", tripRows("2026-12-15") == 1 && tripRows("2026-12-16") == 1 && Today.comingUp(index, d("2026-12-16"), 1).single().rows.none { (it as? AgendaRow.Entry)?.occ?.item?.id == "trip" })
        val order = Today.scheduleOrder(index.agendaRows(day)).map { (it as? AgendaRow.Entry)?.occ?.item?.id ?: "task" }
        eq("timed first, then untimed", order.first(), "ev")
    }

    /** 1.2: greeting, finish moment, day tasks for the widget, ticking times, focus, Friday review. */
    private fun v12() {
        // ---- settings and the data file
        val named = AppData(
            settings = Settings(name = "", widgetTitles = false),
            focus = mapOf(d("2026-12-11") to DayFocus("Finish the report", null, true)),
            items = listOf(item("t", "2026-12-09") { it.copy(type = ItemType.TASK, done = true, doneAt = 1234) }),
            lists = listOf(TaskList("l", "L", tasks = listOf(ListTask("x", "X", done = true, doneAt = 99)))),
        )
        val back = Codec.fromJson(Codec.toJson(named))
        eq("a cleared name stays cleared", back.settings.name, "")
        eq("widget titles setting survives", back.settings.widgetTitles, false)
        eq("focus survives", back.focus, named.focus)
        eq("tick times survive", back.items.single().doneAt to back.lists.single().tasks.single().doneAt, 1234L to 99L)
        val old = Codec.fromJson("{\"settings\":{\"theme\":\"dark\"}}")
        eq("old files greet Shreyas and show titles", old.settings.name to old.settings.widgetTitles, "Shreyas" to true)
        check("no focus in an empty file", Codec.fromJson(Codec.toJson(AppData())).focus.isEmpty())

        // ---- greeting and finish moment
        eq("greetings through the day", listOf(9, 13, 19, 2).map { Today.greeting(it, "Shreyas") },
            listOf("Good morning, Shreyas", "Good afternoon, Shreyas", "Good evening, Shreyas", "Hello, Shreyas"))
        eq("no name, no comma", Today.greeting(8, "  "), "Good morning")
        check("finish: complete and the green glow", Progress(4, 4).complete && Progress(4, 4).glow == 1f && Progress(3, 4).glow == 0f &&
            !Progress(0, 0).complete && Progress(7, 8).glow > 0.4f)

        // ---- the day's tasks (widget, focus picker) match the progress count
        val day = d("2026-12-09")
        val a = item("a", "2026-12-09") { it.copy(type = ItemType.TASK, done = true) }
        val b = item("b", "2026-12-09") { it.copy(type = ItemType.TASK, time = LocalTime.of(18, 0), priority = Priority.MEDIUM) }
        val c = item("c", "2026-12-09") { it.copy(type = ItemType.TASK, priority = Priority.HIGH) }
        val e = item("e", "2026-12-09") { it.copy(time = LocalTime.of(20, 0)) }
        val gym = item("gym", "2026-12-07") { it.copy(type = ItemType.TASK, repeat = Repeat(Freq.DAILY)) }
        val list = TaskList("pre", "Pre-op", tasks = listOf(ListTask("x1", "Hotel", due = day), ListTask("x2", "X-ray", due = d("2026-12-07"))))
        val data = AppData(items = listOf(a, b, c, e, gym), lists = listOf(list))
        val index = CalendarIndex(data, d("2026-12-01"), d("2026-12-31"))
        val tasks = Today.dayTasks(index, day)
        val p = Today.progress(index, day)
        eq("day tasks are the ones progress counts", tasks.size to tasks.count { it.done }, p.total to p.done)
        eq("open first (timed, then by priority), done last", tasks.map { it.key }, listOf("i/b", "i/c", "i/gym", "l/pre/x1", "i/a"))
        eq("widget bubbles: open only, high priority first", Today.widgetTasks(index, day).map { it.key }, listOf("i/c", "i/b", "i/gym", "l/pre/x1"))
        eq("widget bubbles: a ticked task leaves", Today.widgetTasks(CalendarIndex(Ops.setDoneByKey(data, "i/b", day, true, 1), day, day), day).map { it.key }, listOf("i/c", "i/gym", "l/pre/x1"))

        // ---- ticking keeps the time it happened
        val ticked = Ops.toggleItem(data, "c", day, 500)
        check("a one-off tick keeps its time", ticked.item("c")!!.let { it.done && it.doneAt == 500L })
        check("unticking clears the time", Ops.toggleItem(ticked, "c", day, 600).item("c")!!.let { !it.done && it.doneAt == 0L })
        check("a repeating tick is per day", Ops.toggleItem(data, "gym", day, 500).item("gym")!!.let { it.doneOn == setOf(day) && it.doneAt == 0L })
        check("a list tick by key keeps its time", Ops.setDoneByKey(data, "l/pre/x1", day, true, 700).list("pre")!!.tasks.first().let { it.done && it.doneAt == 700L })
        eq("setting done twice keeps the first time", Ops.setDoneByKey(ticked, "i/c", day, true, 900).item("c")!!.doneAt, 500L)
        eq("bad keys are ignored", Ops.setDoneByKey(data, "l/nolist", day, true, 1), data)

        // ---- focus
        val linked = Today.withFocus(data, day, DayFocus("Send it", "i/b"))
        val v = Today.focusView(linked, CalendarIndex(linked, day, day), day)!!
        check("a linked focus shows its task", v.task?.key == "i/b" && v.title == "b" && !v.done) { v.toString() }
        val viaFocus = Today.setFocusDone(linked, day, true, 800)
        check("ticking the focus ticks its task", viaFocus.item("b")!!.let { it.done && it.doneAt == 800L })
        val own = Today.withFocus(data, day, DayFocus("  Stay calm at the hospital  "))
        eq("own words are trimmed", own.focus[day]!!.text, "Stay calm at the hospital")
        check("own words keep their own tick", Today.setFocusDone(own, day, true, 1).focus[day]!!.done)
        eq("blank clears the focus", Today.withFocus(own, day, DayFocus(" ")).focus.isEmpty(), true)
        val gone = Today.withFocus(data, day, DayFocus("Old task", "i/missing"))
        check("a focus whose task is gone keeps its words", Today.focusView(gone, CalendarIndex(gone, day, day), day)!!.let { it.task == null && it.title == "Old task" })
        val asTask = Today.focusAsTask(own, day, Item(id = "new", title = "Stay calm at the hospital", type = ItemType.TASK, date = day, priority = Priority.HIGH))
        check("focus as a task links them", asTask.focus[day]!!.ref == "i/new" && asTask.item("new") != null)

        // ---- focus from Claude: a calendar note line, and codes
        val hint = SyncLogic.parseHints("Bring the file\nfocus: yes\nfrom: Claude", AppData())
        check("focus hint read and stripped", hint.focus && hint.notes == "Bring the file") { hint.toString() }
        val start = d("2026-12-10").atTime(11, 0).atZone(zone).toInstant().toEpochMilli()
        val plan = SyncLogic.plan(AppData(), listOf(CalRow(30, "Finish the report", "focus: yes\nfrom: Claude", start, start + 3_600_000, null, false, null, null, false, true, false, null)), zone, 10)
        val newId = plan.newItems.single().second.id
        eq("sync names the focus day", plan.focus, listOf(d("2026-12-10") to newId))
        check("the row is rewritten without the hint", plan.updateRows.any { it.first == 30L && it.second.notes.isEmpty() })
        eq("focus set after sync", SyncLogic.applyFocus(AppData(items = listOf(plan.newItems.single().second)), plan.focus).focus[d("2026-12-10")],
            DayFocus("Finish the report", "i/$newId"))
        val code = "{\"items\":[{\"title\":\"Pay rent\",\"date\":\"2026-12-10\",\"type\":\"task\",\"focus\":true}],\"focus\":{\"date\":\"2026-12-11\",\"text\":\"Rest\"}}"
        val bundle = ImportCode.parse(code, AppData(), 1)
        check("import reads both kinds of focus", bundle.focus[d("2026-12-10")]?.ref == "i/" + bundle.items.single().id && bundle.focus[d("2026-12-11")] == DayFocus("Rest")) { bundle.focus.toString() }
        val existing = AppData(items = listOf(item("pay", "2026-12-10") { it.copy(title = "Pay rent", type = ItemType.TASK) }))
        eq("a skipped duplicate hands its focus to the item already there", ImportCode.resolveFocus(bundle, emptySet(), existing)[d("2026-12-10")]?.ref, "i/pay")
        val both = Today.withFocus(Today.withFocus(data, day, DayFocus("b", "i/b")), d("2026-12-10"), DayFocus("Rest"))
        val again = ImportCode.parse(Exporter.code(both, d("2026-12-01"), d("2026-12-31")), AppData(), 1)
        check("export code carries both kinds of focus", again.focus[day]?.ref?.startsWith("i/") == true && again.focus[d("2026-12-10")] == DayFocus("Rest")) { again.focus.toString() }
        check("export text shows the focus", Exporter.text(both, Exporter.Options(day, day), day).contains("Focus: b (not done yet)"))

        // ---- Friday review
        val mon = d("2026-12-07")
        val fri = d("2026-12-11")
        check("the review shows Friday to Sunday", Review.isReviewDay(fri, 1) && Review.isReviewDay(d("2026-12-13"), 1) && !Review.isReviewDay(d("2026-12-10"), 1))
        check("with Sunday weeks, Saturday still counts", Review.isReviewDay(d("2026-12-12"), 7) && !Review.isReviewDay(d("2026-12-06"), 7))
        fun at(s: String) = d(s).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val rv = AppData(
            items = listOf(
                item("doneMon", "2026-12-07") { it.copy(type = ItemType.TASK, done = true) },
                item("doneLate", "2026-11-30") { it.copy(type = ItemType.TASK, done = true, doneAt = at("2026-12-08")) },
                item("doneEarly", "2026-12-09") { it.copy(type = ItemType.TASK, done = true, doneAt = at("2026-12-04")) },
                item("walk", "2026-12-01") { it.copy(type = ItemType.TASK, repeat = Repeat(Freq.DAILY, until = d("2026-12-13")), doneOn = setOf(d("2026-12-07"), d("2026-12-08"), d("2026-12-03"))) },
                item("openOld", "2026-12-02") { it.copy(type = ItemType.TASK, priority = Priority.HIGH) },
                item("openWed", "2026-12-09") { it.copy(type = ItemType.TASK) },
                item("openSat", "2026-12-12") { it.copy(type = ItemType.TASK) },
                item("demo", "2026-12-15") { it.copy(time = LocalTime.of(16, 30)) },
                item("prep", "2026-12-15") { it.copy(type = ItemType.TASK) },
                item("leave", "2026-12-17") { it.copy(endDate = d("2026-12-18"), category = "leave") },
            ),
            lists = listOf(TaskList("l", "Pre-op", tasks = listOf(
                ListTask("t1", "Hotel", done = true, doneAt = at("2026-12-10")),
                ListTask("t2", "X-ray", due = d("2026-12-08")),
                ListTask("t3", "Undated old tick", done = true),
            ))),
            focus = mapOf(d("2026-12-09") to DayFocus("openWed", "i/openWed"), d("2026-12-10") to DayFocus("Rest", done = true)),
        )
        val r = Review.build(rv, mon, fri, zone)
        eq("done this week (by tick time, else by date)", r.done.map { it.key }.toSet(), setOf("i/doneMon", "i/doneLate", "i/walk", "l/l/t1"))
        eq("a repeating task counts its days", r.done.first { it.key == "i/walk" }.times, 2)
        eq("done count", r.doneCount, 5)
        eq("still open, oldest first", r.open.map { it.key }, listOf("i/openOld", "l/l/t2", "i/openWed"))
        eq("each day's focus", r.focus.map { it.title to it.done }, listOf("openWed" to false, "Rest" to true))
        check("next week: leave and load", r.next.first { it.date == d("2026-12-17") }.onLeave && r.next.first { it.date == d("2026-12-15") }.let { it.tasks == 1 && it.events == 1 }) { r.next.toString() }
        eq("busiest day", r.busiest?.date, d("2026-12-15"))
        eq("a past week shows only its own open tasks", Review.build(rv, d("2026-11-30"), fri, zone).open.map { it.key }, listOf("i/openOld"))
        check("a week ahead has nothing open", Review.build(rv, d("2026-12-14"), fri, zone).open.isEmpty())
        val txt = Review.text(rv.copy(masks = listOf(Mask("Hotel", "P1"))), r, fri)
        check("review text has every part", listOf("## Done (5)", "## Still open (3)", "## Focus each day", "## Next week", "Busiest day: Tue 15 Dec").all { txt.contains(it) }) { txt }
        check("review text is masked and ends with the ask", !txt.contains("Hotel") && txt.contains("P1") && txt.trim().endsWith("confirm any times with me."))
    }

}
