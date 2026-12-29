package com.simplified.app

import android.Manifest
import android.app.NotificationManager
import android.content.ContentUris
import android.content.ContentValues
import android.graphics.Bitmap
import android.provider.CalendarContract.Events
import android.util.Log
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.simplified.app.security.AppLock
import com.simplified.app.sync.PhoneCalendar
import com.simplified.app.widget.TodayWidget
import com.simplified.core.AppData
import com.simplified.core.CalendarIndex
import com.simplified.core.DayFocus
import com.simplified.core.Freq
import com.simplified.core.Item
import com.simplified.core.ItemType
import com.simplified.core.Look
import com.simplified.core.Priority
import com.simplified.core.Roundness
import com.simplified.core.Samples
import com.simplified.core.Source
import com.simplified.core.ThemeMode
import com.simplified.core.Today
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class SimplifiedTest {

    @get:Rule
    val permissions: GrantPermissionRule = GrantPermissionRule.grant(
        Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR, Manifest.permission.POST_NOTIFICATIONS,
    )

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val app get() = ctx.applicationContext as SimplifiedApp
    private val today = LocalDate.now()

    @Before
    fun seed() {
        AppLock.autoPrompt = false
        runBlocking { app.store.loaded.first { it } }
        rule.runOnUiThread {
            app.freshStart(com.simplified.core.CalView.MONTH)
            val sample = Samples.data(today)
            app.store.update { sample.copy(settings = sample.settings.copy(theme = ThemeMode.LIGHT, onboarded = true, phoneLink = false)) }
        }
        rule.waitForIdle()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("tab-calendar").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        Thread.sleep(350)
        rule.waitForIdle()
        val dialogs = rule.onAllNodes(isDialog()).fetchSemanticsNodes()
        val bitmap = try {
            if (dialogs.isNotEmpty()) rule.onAllNodes(isDialog())[0].captureToImage().asAndroidBitmap()
            else rule.onRoot(useUnmergedTree = true).captureToImage().asAndroidBitmap()
        } catch (e: Throwable) {
            rule.onRoot(useUnmergedTree = true).captureToImage().asAndroidBitmap()
        }
        save(name, bitmap)
    }

    private fun save(name: String, bitmap: Bitmap) {
        val dir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let { File(it) }
            ?: ctx.getExternalFilesDir("screens")!!
        dir.mkdirs()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        Log.i("SimplifiedTest", "shot $name")
    }

    /** Scrolls a row into view and clicks it through its click action: after scrolling it can sit under the floating bottom bar. */
    private fun tapTextScrolled(text: String) {
        rule.waitUntil(5_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText(text)[0].performScrollTo()
        rule.waitForIdle()
        rule.onAllNodesWithText(text)[0].performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    /** Clicks by tag through the click action (works even when the bottom bar covers the spot). */
    private fun click(tag: String) {
        rule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private fun tap(tag: String) {
        rule.onNodeWithTag(tag).performClick()
        rule.waitForIdle()
    }

    private fun tapText(text: String) {
        rule.waitUntil(5_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText(text)[0].performClick()
        rule.waitForIdle()
    }

    private fun tapScrolled(tag: String) {
        rule.onNodeWithTag(tag).performScrollTo()
        rule.waitForIdle()
        rule.onNodeWithTag(tag).performClick()
        rule.waitForIdle()
    }

    private fun scrollTodayTo(tag: String) {
        rule.onNodeWithTag("today-screen").performScrollToNode(hasTestTag(tag))
        rule.waitForIdle()
    }

    private fun tour(suffix: String) {
        tap("tab-today"); shot("00-today-$suffix")
        scrollTodayTo("today-coming"); shot("00b-today-lower-$suffix")
        tap("tab-calendar")
        shot("01-month-$suffix")
        tap("seg-week"); shot("02-week-$suffix")
        tap("seg-agenda"); shot("03-agenda-$suffix")
        tap("seg-year"); shot("04-year-$suffix")
        tap("seg-month")
        rule.runOnUiThread { rule.activity.showDate(today.plusDays(9)) }
        rule.waitForIdle()
        shot("05-month-trip-day-$suffix")
        tapText("Goa trip")
        rule.waitUntil(8_000) { rule.onAllNodesWithText("Edit").fetchSemanticsNodes().isNotEmpty() }
        shot("06-editor-trip-$suffix")
        back()
        tap("tab-timeline"); shot("07-timeline-$suffix")
        tap("seg-quarter"); shot("08-timeline-quarter-$suffix")
        tap("seg-month")
        tap("tab-lists"); shot("09-lists-$suffix")
        tapText("Before the trip"); shot("10-list-detail-$suffix")
        back()
        tap("tab-more"); shot("11-more-$suffix")
        tapText("Look and feel"); shot("12-customize-$suffix")
        back()
        tapText("Phone calendar link"); shot("13-claude-link-$suffix")
        back()
        tapText("Export for Claude"); shot("14-export-$suffix")
        back()
        tapTextScrolled("Friday review")
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("review-screen").fetchSemanticsNodes().isNotEmpty() }
        shot("14b-review-$suffix")
        back()
        tap("tab-calendar")
        tap("fab"); shot("15-editor-new-$suffix")
        back()
    }

    @Test
    fun a1_screens_light() = tour("light")

    @Test
    fun a2_screens_dark() {
        rule.runOnUiThread { app.store.settings { it.copy(theme = ThemeMode.DARK) } }
        rule.waitForIdle()
        tour("dark")
    }

    @Test
    fun a3_looks() {
        rule.runOnUiThread { app.store.settings { it.copy(accent = "ocean", font = "nunito", lineStyle = com.simplified.core.LineStyle.FILLED, roundness = com.simplified.core.Roundness.ROUND) } }
        rule.runOnUiThread { rule.activity.showDate(today.plusDays(9)) }
        shot("16-look-ocean-filled")
        rule.runOnUiThread { app.store.settings { it.copy(theme = ThemeMode.BLACK, accent = "saffron", font = "fraunces", lineStyle = com.simplified.core.LineStyle.SOFT, weekDays = 3) } }
        tap("seg-3-days"); shot("17-look-black-3days")
        tap("seg-month")
        rule.runOnUiThread { app.store.settings { it.copy(theme = ThemeMode.LIGHT, onboarded = false) } }
        shot("18-onboarding")
    }

    /** Several tasks in one go: typed, tidied, checked, added, undone. */
    @Test
    fun a5_speakTasks() {
        com.simplified.app.ui.speak.SpeakOptions.askForMic = false
        fun titles() = app.store.data.value.items.map { it.title }
        val before = app.store.data.value.items.size
        tap("tab-today")
        shot("40-today-mic")
        tap("mic")
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("speak-mic").fetchSemanticsNodes().isNotEmpty() }
        shot("41-speak-start")
        tap("speak-type")
        rule.onNodeWithTag("speak-field").performTextInput("um tomorrow I need to call the plumber and also buy bulbs then ring dad tomorrow at 7 oh and remind me to renew the car insurance on 15th January that's urgent")
        tap("speak-make")
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("draft-0").fetchSemanticsNodes().isNotEmpty() }
        shot("42-speak-check")
        assertEquals("nothing is saved before Add", before, app.store.data.value.items.size)
        // the hour with no AM or PM is a question
        rule.onNodeWithTag("speak-list").performScrollToNode(androidx.compose.ui.test.hasTestTag("draft-2"))
        rule.waitForIdle()
        rule.onNodeWithTag("draft-choice-2-1").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        rule.onNodeWithTag("draft-more-2").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        shot("43-speak-answered")
        tap("speak-add")
        // before 4 in the morning, "tomorrow" is offered as the day about to start
        val tomorrow = if (LocalTime.now().hour < 4) LocalDate.now() else LocalDate.now().plusDays(1)
        fun find(t: String) = app.store.data.value.items.firstOrNull { it.title == t }
        rule.waitUntil(5_000) { find("Call the plumber") != null }
        assertEquals("four tasks were added: ${titles().takeLast(5)}", before + 4, app.store.data.value.items.size)
        assertEquals(tomorrow, find("Call the plumber")!!.date)
        assertEquals("no time was said, so none is saved", null, find("Call the plumber")!!.time)
        assertEquals(LocalTime.of(19, 0), find("Ring dad")!!.time)
        find("Renew the car insurance")!!.let { assertEquals(Priority.HIGH, it.priority); assertEquals(listOf(0), it.reminders); assertEquals(15, it.date.dayOfMonth) }
        shot("44-speak-added")
        tapText("Undo")
        rule.waitUntil(5_000) { app.store.data.value.items.size == before }
    }

    /** The mic itself, with a stand-in speech engine in place of the phone's. */
    @Test
    fun a6_speakWithTheMic() {
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        ui.grantRuntimePermission(ctx.packageName, Manifest.permission.RECORD_AUDIO)
        runCatching { ui.grantRuntimePermission(ctx.packageName + ".test", Manifest.permission.RECORD_AUDIO) }
        com.simplified.app.speech.TaskMic.testEngine = android.content.ComponentName(ctx.packageName + ".test", "com.simplified.app.FakeSpeechService")
        try {
            tap("tab-today")
            tap("mic")
            rule.waitUntil(15_000) { rule.onAllNodesWithTag("speak-words").fetchSemanticsNodes().isNotEmpty() }
            shot("45-speak-listening")
            rule.waitUntil(15_000) { rule.onAllNodesWithText("electricity bill", substring = true).fetchSemanticsNodes().isNotEmpty() }
            Thread.sleep(1500)
            shot("46-speak-heard")
            tap("speak-mic")
            rule.waitUntil(8_000) { rule.onAllNodesWithTag("draft-3").fetchSemanticsNodes().isNotEmpty() || rule.onAllNodesWithTag("draft-0").fetchSemanticsNodes().isNotEmpty() }
            shot("47-speak-check-heard")
            tap("speak-add")
            rule.waitUntil(5_000) { app.store.data.value.items.any { it.title == "Pay the electricity bill" } }
            val names = app.store.data.value.items.map { it.title }
            assertTrue("both pieces became tasks: ${names.takeLast(5)}", listOf("Call the bank about my card", "Buy milk", "Pay the electricity bill").all { it in names })
        } finally {
            com.simplified.app.speech.TaskMic.testEngine = null
        }
    }

    @Test
    fun a4_today() {
        tap("tab-today")
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("today-hero").fetchSemanticsNodes().isNotEmpty() }
        assertTrue("Today shows the carried-over task", rule.onAllNodesWithText("Call the bank about the card").fetchSemanticsNodes().isNotEmpty() ||
            run { scrollTodayTo("today-carried"); rule.onAllNodesWithText("Call the bank about the card").fetchSemanticsNodes().isNotEmpty() })

        // Quick add: a task with a priority lands on today
        scrollTodayTo("today-schedule")
        rule.onNodeWithTag("quick-task").performTextInput("Book hotel near the hospital")
        rule.waitForIdle()
        tapScrolled("priority-high")
        shot("20-today-quick-add")
        tapScrolled("quick-add")
        val added = app.store.data.value.items.firstOrNull { it.title == "Book hotel near the hospital" }
        assertNotNull("quick add created a task", added)
        assertEquals(ItemType.TASK, added!!.type)
        assertEquals(Priority.HIGH, added.priority)
        assertEquals(today, added.date)

        // Carried over: move everything to today
        scrollTodayTo("today-carried")
        shot("21-today-carried")
        tap("move-all")
        assertEquals("the old task moved to today", today, app.store.data.value.items.first { it.title == "Call the bank about the card" }.date)

        // Name the day
        scrollTodayTo("today-hero")
        tap("day-name")
        rule.onNodeWithTag("day-name-field").performTextInput("Pune trip")
        tapText("Save")
        assertEquals("Pune trip", app.store.data.value.dayNames[today])

        // Another day from the week strip
        val weekStart = com.simplified.core.Dates.weekStartOf(today, app.store.data.value.settings.weekStart)
        val other = (0..6).map { weekStart.plusDays(it.toLong()) }.first { it != today }
        tap("day-$other")
        shot("22-today-other-day")
        tap("today-back")

        // The soft look, light and dark
        rule.runOnUiThread { app.store.settings { it.copy(look = Look.SOFT, roundness = Roundness.ROUND) } }
        scrollTodayTo("today-hero")
        shot("23-today-soft")
        scrollTodayTo("today-coming"); shot("24-today-soft-lower")
        tap("tab-calendar"); shot("25-month-soft")
        tap("tab-lists"); shot("26-lists-soft")
        rule.runOnUiThread { app.store.settings { it.copy(theme = ThemeMode.DARK) } }
        tap("tab-today"); scrollTodayTo("today-hero"); shot("27-today-soft-dark")
        tap("tab-calendar"); shot("28-month-soft-dark")
    }

    @Test
    fun a5_focus_finish_review() {
        tap("tab-today")
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("today-hero").fetchSemanticsNodes().isNotEmpty() }
        // The greeting has the name in it
        assertTrue("greeting with the name", rule.onAllNodesWithText("Shreyas", substring = true).fetchSemanticsNodes().isNotEmpty())

        // The sample focus is "Send the weekly report": ticking the focus ticks the task, with the time kept
        val report = app.store.data.value.items.first { it.title == "Send the weekly report" }
        // The tick box sits inside the card's own tap area, so it's found in the unmerged tree.
        rule.onNodeWithTag("focus-check", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        val ticked = app.store.data.value.item(report.id)!!
        assertTrue("ticking the focus ticked its task", ticked.done)
        assertTrue("the tick time is kept", ticked.doneAt > 0)
        shot("29-today-focus-done")

        // Your own words as the focus, then "Add to today's tasks"
        click("today-focus")
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("focus-field").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("focus-field").performTextInput("Pack for Pune")
        shot("30-focus-dialog")
        tap("focus-save")
        assertEquals(DayFocus("Pack for Pune"), app.store.data.value.focus[today])
        shot("31-today-focus-own")
        click("focus-add-task")
        val packed = app.store.data.value.items.firstOrNull { it.title == "Pack for Pune" }
        assertNotNull("the focus became a task", packed)
        assertEquals(Priority.HIGH, packed!!.priority)
        assertEquals("i/" + packed.id, app.store.data.value.focus[today]?.ref)

        // The finish moment: tick everything left today
        rule.runOnUiThread {
            val d = app.store.data.value
            Today.dayTasks(CalendarIndex(d, today, today), today).filter { !it.done }.forEach { app.store.setDone(it.key, today, true) }
        }
        rule.waitForIdle()
        scrollTodayTo("today-hero")
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("today-all-done").fetchSemanticsNodes().isNotEmpty() }
        shot("32-today-all-done")

        // The Friday review card (a week starting on Friday makes any day a review day)
        rule.runOnUiThread { app.store.settings { it.copy(weekStart = 5) } }
        scrollTodayTo("review-card")
        shot("33-today-review-card")
        click("review-card")
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("review-screen").fetchSemanticsNodes().isNotEmpty() }
        assertTrue("the review lists what got done", rule.onAllNodesWithText("Pack for Pune").fetchSemanticsNodes().isNotEmpty())
        shot("34-review")
        rule.onNodeWithTag("review-send").performScrollTo()
        shot("35-review-lower")
        back()
        rule.runOnUiThread { app.store.settings { it.copy(weekStart = 1) } }

        // Change the name from More
        tap("tab-more")
        tapTextScrolled("Your name")
        rule.onNodeWithTag("name-field").performTextClearance()
        rule.onNodeWithTag("name-field").performTextInput("Shrey")
        shot("36-name-dialog")
        tap("name-save")
        assertEquals("Shrey", app.store.data.value.settings.name)

        // The widget page
        tapTextScrolled("Today widget")
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("widget-pin").fetchSemanticsNodes().isNotEmpty() }
        shot("37-widget-page")
        back()
    }

    /** Draws the widget the way a launcher would, in each of its layouts, and ticks a task from it. */
    @Test
    fun a6_widget() {
        val density = ctx.resources.displayMetrics.density
        fun render(name: String, data: AppData, widthDp: Float, heightDp: Float, night: Boolean): android.view.View {
            val cfg = android.content.res.Configuration(ctx.resources.configuration).apply {
                uiMode = (uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK.inv()) or
                    (if (night) android.content.res.Configuration.UI_MODE_NIGHT_YES else android.content.res.Configuration.UI_MODE_NIGHT_NO)
            }
            val c = ctx.createConfigurationContext(cfg)
            val views = TodayWidget.buildFor(ctx, data, today, widthDp, heightDp)
            val w = (widthDp * density).toInt()
            val h = (heightDp * density).toInt()
            lateinit var v: android.view.View
            rule.runOnUiThread {
                v = views.apply(c, android.widget.FrameLayout(c))
                v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(h, android.view.View.MeasureSpec.EXACTLY))
                v.layout(0, 0, w, h)
                val pad = (12 * density).toInt()
                val bmp = Bitmap.createBitmap(w + 2 * pad, h + 2 * pad, Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(bmp)
                canvas.drawColor(if (night) 0xFF2B3440.toInt() else 0xFFC9D6E3.toInt())
                canvas.translate(pad.toFloat(), pad.toFloat())
                v.draw(canvas)
                save(name, bmp)
            }
            return v
        }
        val base = app.store.data.value.let { it.copy(settings = it.settings.copy(theme = ThemeMode.SYSTEM)) }
        // Every size builds (the launcher picks one)
        assertNotNull(TodayWidget.build(ctx, base, today))
        // A busier day, so the bubbles fill and "+N more" shows
        val busy = base.copy(items = base.items + (1..6).map { i ->
            Item("busy$i", listOf("Review the S&OP deck", "Call the plumber about the leak", "Gym", "Pay the electricity bill", "Reply to the landlord", "Plan the weekend")[i - 1],
                type = ItemType.TASK, category = "personal", date = today, time = if (i % 2 == 0) LocalTime.of(9 + i, 30) else null,
                priority = if (i == 2) Priority.HIGH else Priority.NONE)
        })
        render("40-widget-wide-light", base, 330f, 200f, night = false)
        render("41-widget-wide-dark", base, 330f, 200f, night = true)
        render("42-widget-small", busy, 180f, 200f, night = false)
        render("43-widget-tall", busy, 180f, 420f, night = false)
        render("44-widget-large", busy, 330f, 420f, night = false)
        render("45-widget-flat", busy, 330f, 110f, night = false)
        render("46-widget-wide-busy", busy, 330f, 200f, night = true)
        render("47-widget-titles-hidden", base.copy(settings = base.settings.copy(widgetTitles = false)), 330f, 280f, night = false)
        render("48-widget-small-short", base, 180f, 110f, night = false)

        // Tick the first bubble's ring: it goes through the real tap, intent and receiver, and the bubble leaves
        val first = Today.widgetTasks(CalendarIndex(base, today, today), today).first()
        val v = render("49-widget-before-tick", base, 330f, 280f, night = false)
        rule.runOnUiThread {
            val rows = v.findViewById<android.view.ViewGroup>(R.id.w_rows)
            rows.getChildAt(0).findViewById<android.view.View>(R.id.b_tick).performClick()
        }
        rule.waitUntil(10_000) { Today.dayTasks(CalendarIndex(app.store.data.value, today, today), today).first { it.key == first.key }.done }
        val after = app.store.data.value
        assertTrue("a ticked task leaves the bubbles", Today.widgetTasks(CalendarIndex(after, today, today), today).none { it.key == first.key })
        render("50-widget-after-tick", after.copy(settings = after.settings.copy(theme = ThemeMode.SYSTEM)), 330f, 280f, night = false)

        // All done: one peach bubble with a tick
        rule.runOnUiThread {
            Today.dayTasks(CalendarIndex(app.store.data.value, today, today), today).filter { !it.done }.forEach { app.store.setDone(it.key, today, true) }
        }
        rule.waitForIdle()
        val done = app.store.data.value.let { it.copy(settings = it.settings.copy(theme = ThemeMode.SYSTEM)) }
        render("51-widget-all-done", done, 330f, 420f, night = true)
        render("52-widget-all-done-small", done, 180f, 200f, night = false)
        render("53-widget-all-done-wide", done, 330f, 200f, night = false)
        render("54-widget-nothing-today", done.copy(items = done.items.filter { it.type != ItemType.TASK }, lists = emptyList()), 180f, 420f, night = false)
    }

    @Test
    fun b1_phone_calendar_link() {
        val cr = ctx.contentResolver
        val zone = ZoneId.systemDefault()
        rule.runOnUiThread { app.store.settings { it.copy(phoneLink = true) } }
        var result = runBlocking { app.sync.syncNow("test: first push") }
        Log.i("SimplifiedTest", "first sync: $result")
        val calId = PhoneCalendar.findCalendar(cr)
        assertNotNull("the Simplified calendar exists on the phone", calId)
        var rows = PhoneCalendar.readRows(cr, calId!!)
        val items = app.store.data.value.items
        assertEquals("every item has a row", items.size, rows.count { !it.deleted })
        assertTrue("rows carry titles", rows.any { it.title == "Goa trip" })
        assertTrue("every item knows its row", app.store.data.value.items.all { it.sync.eventId != null })

        // Claude adds an event (a normal app insert, not the sync adapter)
        val start = today.plusDays(3).atTime(16, 30).atZone(zone).toInstant().toEpochMilli()
        val uri = cr.insert(Events.CONTENT_URI, ContentValues().apply {
            put(Events.CALENDAR_ID, calId)
            put(Events.TITLE, "Dentist")
            put(Events.DESCRIPTION, "Bring the X-ray\ncategory: health\nfrom: Claude")
            put(Events.DTSTART, start)
            put(Events.DTEND, start + 45 * 60_000)
            put(Events.EVENT_TIMEZONE, zone.id)
        })!!
        val claudeRow = ContentUris.parseId(uri)
        result = runBlocking { app.sync.syncNow("test: claude added") }
        Log.i("SimplifiedTest", "after claude insert: $result")
        val dentist = app.store.data.value.items.firstOrNull { it.title == "Dentist" }
        assertNotNull("Claude's event came into the app", dentist)
        assertEquals("health", dentist!!.category)
        assertEquals(Source.CLAUDE, dentist.source)
        assertEquals(LocalTime.of(16, 30), dentist.time)
        assertEquals(LocalTime.of(17, 15), dentist.endTime)
        assertEquals("Bring the X-ray", dentist.notes)
        assertEquals(claudeRow, dentist.sync.eventId)

        // Claude moves it
        cr.update(ContentUris.withAppendedId(Events.CONTENT_URI, claudeRow), ContentValues().apply { put(Events.TITLE, "Dentist (moved)") }, null, null)
        runBlocking { app.sync.syncNow("test: claude edited") }
        assertEquals("Dentist (moved)", app.store.data.value.item(dentist.id)?.title)

        // The app edits it: the phone row follows
        rule.runOnUiThread { app.store.upsertItem(app.store.data.value.item(dentist.id)!!.copy(title = "Dentist check-up")) }
        runBlocking { app.sync.syncNow("test: app edited") }
        rows = PhoneCalendar.readRows(cr, calId)
        assertEquals("Dentist check-up", rows.first { it.eventId == claudeRow }.title)

        // Claude deletes it: it leaves the app
        cr.delete(ContentUris.withAppendedId(Events.CONTENT_URI, claudeRow), null, null)
        runBlocking { app.sync.syncNow("test: claude deleted") }
        assertNull("deleted on the phone means deleted in the app", app.store.data.value.item(dentist.id))

        // The app deletes an item: its row goes
        val goa = app.store.data.value.items.first { it.title == "Goa trip" }
        val goaRow = goa.sync.eventId!!
        rule.runOnUiThread { app.store.deleteItem(goa.id) }
        runBlocking { app.sync.syncNow("test: app deleted") }
        rows = PhoneCalendar.readRows(cr, calId)
        assertTrue("row removed", rows.none { it.eventId == goaRow })

        // A weekly event from Claude becomes a weekly item
        val fri = today.plusDays(((5 - today.dayOfWeek.value + 7) % 7).toLong()).atTime(21, 0).atZone(zone).toInstant().toEpochMilli()
        cr.insert(Events.CONTENT_URI, ContentValues().apply {
            put(Events.CALENDAR_ID, calId)
            put(Events.TITLE, "Client cadence")
            put(Events.DTSTART, fri)
            put(Events.DURATION, "PT1H")
            put(Events.RRULE, "FREQ=WEEKLY;BYDAY=FR")
            put(Events.EVENT_TIMEZONE, zone.id)
        })
        runBlocking { app.sync.syncNow("test: weekly") }
        val weekly: Item? = app.store.data.value.items.firstOrNull { it.title == "Client cadence" }
        assertNotNull(weekly)
        assertEquals(Freq.WEEKLY, weekly!!.repeat.freq)
        assertEquals(listOf(5), weekly.repeat.byDays)
        assertEquals(LocalTime.of(22, 0), weekly.endTime)

        // Claude sets the day's focus with a "focus: yes" line
        val focusStart = today.plusDays(1).atTime(11, 0).atZone(zone).toInstant().toEpochMilli()
        cr.insert(Events.CONTENT_URI, ContentValues().apply {
            put(Events.CALENDAR_ID, calId)
            put(Events.TITLE, "Finish the hospital forms")
            put(Events.DESCRIPTION, "focus: yes\ntype: task\nfrom: Claude")
            put(Events.DTSTART, focusStart)
            put(Events.DTEND, focusStart + 30 * 60_000)
            put(Events.EVENT_TIMEZONE, zone.id)
        })
        runBlocking { app.sync.syncNow("test: focus from Claude") }
        val forms = app.store.data.value.items.firstOrNull { it.title == "Finish the hospital forms" }
        assertNotNull("Claude's focus task came in", forms)
        assertEquals("i/" + forms!!.id, app.store.data.value.focus[today.plusDays(1)]?.ref)
        assertEquals(ItemType.TASK, forms.type)

        // Smart repeats: the phone calendar shows the same days as the app, holidays and all
        val off = app.store.data.value.daysOff
        fun smart(title: String, r: com.simplified.core.Repeat, time: LocalTime? = null) = com.simplified.core.Recurrence.aligned(
            Item("smart-$title", title, date = today, time = time, repeat = r, createdAt = 1), off)
        val rules = listOf(
            smart("Last working day", com.simplified.core.Repeat(Freq.MONTHLY, monthRule = com.simplified.core.MonthRule.WORKDAY, nth = -1)),
            smart("Second Saturday", com.simplified.core.Repeat(Freq.MONTHLY, monthRule = com.simplified.core.MonthRule.WEEKDAY, nth = 2, byDays = listOf(6))),
            smart("Month end", com.simplified.core.Repeat(Freq.MONTHLY, monthRule = com.simplified.core.MonthRule.LAST_DAY)),
            smart("Friday call", com.simplified.core.Repeat(Freq.WEEKLY, byDays = listOf(5), holiday = com.simplified.core.HolidayRule.BEFORE), LocalTime.of(21, 0)),
            smart("Working days", com.simplified.core.Repeat(Freq.DAILY, holiday = com.simplified.core.HolidayRule.SKIP), LocalTime.of(15, 0)),
        )
        rule.runOnUiThread { rules.forEach { app.store.upsertItem(it) } }
        runBlocking { app.sync.syncNow("test: smart repeats") }
        val until = today.plusMonths(6)
        for (r in rules) {
            val want = com.simplified.core.Recurrence.startDates(r, today.plusDays(1), until, off)
            val z = if (r.time == null) java.time.ZoneOffset.UTC else zone
            val row = app.store.data.value.item(r.id)!!.sync.eventId!!
            val uri2 = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon().also {
                ContentUris.appendId(it, today.atStartOfDay(zone).toInstant().toEpochMilli()); ContentUris.appendId(it, until.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli())
            }.build()
            val got = ArrayList<LocalDate>()
            cr.query(uri2, arrayOf("begin"), "event_id=?", arrayOf(row.toString()), "begin")!!.use { c -> while (c.moveToNext()) got += java.time.Instant.ofEpochMilli(c.getLong(0)).atZone(z).toLocalDate() }
            assertEquals(r.title, want, got.filter { it > today && it <= until })
        }

        // Nothing left to do on a second pass
        result = runBlocking { app.sync.syncNow("test: idle") }
        assertEquals("Up to date", result)
        rule.runOnUiThread { rule.activity.showDate(today) }
        tap("tab-more")
        tapText("Phone calendar link"); shot("19-claude-link-on")
    }

    @Test
    fun a7_smart_repeats_and_life() {
        // a repeat on the last working day, set in the editor
        rule.runOnUiThread { rule.activity.showDate(today) }
        rule.runOnUiThread { app.store.upsertItem(Item("ts", "Submit timesheet", "", ItemType.TASK, "work", today, repeat = com.simplified.core.Repeat(Freq.MONTHLY), createdAt = 1)) }
        tap("tab-today")
        // the row sits below the fold, and a lazy list only holds what is on screen
        rule.waitUntil(15_000) {
            runCatching { rule.onNodeWithTag("today-screen").performScrollToNode(hasText("Submit timesheet")) }
            rule.onAllNodesWithText("Submit timesheet").fetchSemanticsNodes().isNotEmpty()
        }
        tapTextScrolledToday("Submit timesheet")
        rule.waitUntil(8_000) { rule.onAllNodesWithText("A working day").fetchSemanticsNodes().isNotEmpty() }
        tapTextScrolled("A weekday"); tapTextScrolled("Skip it")
        rule.onNodeWithText("The last day").performScrollTo(); shot("60-repeat-weekday")
        tapTextScrolled("A working day")
        rule.onAllNodesWithText("Last working day of every month")[0].performScrollTo(); shot("61-repeat-last-working-day")
        tapText("Save")
        val saved = app.store.data.value.item("ts")!!
        assertEquals(com.simplified.core.MonthRule.WORKDAY, saved.repeat.monthRule)
        assertEquals("starts on a real last working day", app.store.data.value.daysOff.workingDayOf(saved.date, -1), saved.date)

        // the life grid, from the Year view
        tap("tab-calendar"); tap("seg-year"); shot("62-year-with-life"); click("open-life")
        rule.onNodeWithTag("life-birth").assertExists(); shot("63-life-empty")
        rule.runOnUiThread {
            app.store.update { d -> d.copy(life = com.simplified.core.Life(LocalDate.of(2000, 1, 1), 100, listOf(
                com.simplified.core.Chapter("a", "School", LocalDate.of(2005, 6, 1), LocalDate.of(2015, 5, 31), com.simplified.core.LifeGrid.COLORS[0]),
                com.simplified.core.Chapter("b", "College", LocalDate.of(2015, 8, 1), LocalDate.of(2021, 6, 30), com.simplified.core.LifeGrid.COLORS[1]),
                com.simplified.core.Chapter("c", "First job", LocalDate.of(2021, 8, 1), null, com.simplified.core.LifeGrid.COLORS[2])))) }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("life-week").assertExists(); shot("64-life-grid")
        rule.onNodeWithTag("life-grid").performTouchInput {
            // the row of age 12, counted in boxes: "height" here is only the part on screen
            val box = (width - 22 * density) / com.simplified.core.LifeGrid.COLS
            this.click(androidx.compose.ui.geometry.Offset(width * 0.5f, box * 12.5f))
        }
        rule.waitForIdle()
        rule.onNodeWithText("age 12", substring = true).assertExists(); rule.onNodeWithText("School", substring = true).assertExists()
        shot("65-life-tapped")
        rule.onNodeWithTag("life-add").performScrollTo(); shot("66-life-chapters")
        click("life-add"); rule.onNodeWithTag("chapter-name").performTextInput("New city"); shot("67-life-new-chapter"); click("chapter-save")
        assertTrue(app.store.data.value.life.chapters.any { it.name == "New city" })
        rule.runOnUiThread { app.store.settings { it.copy(theme = ThemeMode.DARK) } }
        rule.waitForIdle(); rule.onNodeWithTag("life-week").performScrollTo(); shot("68-life-dark")
        rule.runOnUiThread { app.store.settings { it.copy(theme = ThemeMode.LIGHT) } }
        back()
    }

    /** Today is a lazy list: bring the row into view first, then press it through its own action. */
    private fun tapTextScrolledToday(text: String) {
        runCatching { rule.onNodeWithTag("today-screen").performScrollToNode(hasText(text)) }
        rule.waitForIdle()
        rule.onAllNodesWithText(text)[0].performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    @Test
    fun c1_reminder_rings() {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.cancelAll()
        val at = java.time.LocalDateTime.now().plusMinutes(2).withSecond(0).withNano(0)
        rule.runOnUiThread {
            app.store.upsertItem(app.store.newItem(at.toLocalDate()).copy(title = "Reminder drill", time = at.toLocalTime(), reminders = listOf(0)))
        }
        val deadline = System.currentTimeMillis() + 200_000
        var found = false
        while (System.currentTimeMillis() < deadline && !found) {
            Thread.sleep(3_000)
            found = nm.activeNotifications.any { it.notification.extras.getString("android.title")?.contains("Reminder drill") == true }
        }
        assertTrue("the reminder notification appeared", found)
    }
}
