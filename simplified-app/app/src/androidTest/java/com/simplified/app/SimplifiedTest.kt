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
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.simplified.app.security.AppLock
import com.simplified.app.sync.PhoneCalendar
import com.simplified.core.Freq
import com.simplified.core.Item
import com.simplified.core.ItemType
import com.simplified.core.Look
import com.simplified.core.Priority
import com.simplified.core.Roundness
import com.simplified.core.Samples
import com.simplified.core.Source
import com.simplified.core.ThemeMode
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
        val dir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let { File(it) }
            ?: ctx.getExternalFilesDir("screens")!!
        dir.mkdirs()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        Log.i("SimplifiedTest", "shot $name")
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
            put(Events.TITLE, "Terumo cadence")
            put(Events.DTSTART, fri)
            put(Events.DURATION, "PT1H")
            put(Events.RRULE, "FREQ=WEEKLY;BYDAY=FR")
            put(Events.EVENT_TIMEZONE, zone.id)
        })
        runBlocking { app.sync.syncNow("test: weekly") }
        val weekly: Item? = app.store.data.value.items.firstOrNull { it.title == "Terumo cadence" }
        assertNotNull(weekly)
        assertEquals(Freq.WEEKLY, weekly!!.repeat.freq)
        assertEquals(listOf(5), weekly.repeat.byDays)
        assertEquals(LocalTime.of(22, 0), weekly.endTime)

        // Nothing left to do on a second pass
        result = runBlocking { app.sync.syncNow("test: idle") }
        assertEquals("Up to date", result)
        rule.runOnUiThread { rule.activity.showDate(today) }
        tap("tab-more")
        tapText("Phone calendar link"); shot("19-claude-link-on")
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
