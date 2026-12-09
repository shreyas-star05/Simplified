package com.simplified.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/** Made-up data for tests and screenshots. Never loaded for a real user. */
object Samples {
    fun data(today: LocalDate, now: Long = 0L): AppData {
        var d = Holidays.seed(AppData())
        fun id() = Defaults.newId()
        val friday = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.FRIDAY))
        val tripStart = today.plusDays(9)
        val reportId = id()
        val items = listOf(
            Item(id(), "Goa trip", "🏖️", ItemType.EVENT, "travel", tripStart, LocalTime.of(13, 0), tripStart.plusDays(4), LocalTime.of(18, 0),
                milestones = listOf(
                    Milestone(id(), tripStart, LocalTime.of(13, 0), "Train"),
                    Milestone(id(), tripStart.plusDays(1), LocalTime.of(10, 0), "Check-in"),
                    Milestone(id(), tripStart.plusDays(3), null, "Boat ride"),
                ), createdAt = now, updatedAt = now),
            Item(id(), "Leave", "", ItemType.EVENT, "leave", tripStart.minusDays(1), endDate = tripStart.plusDays(5), createdAt = now, updatedAt = now),
            Item(id(), "Client cadence check", "📊", ItemType.EVENT, "work", friday, LocalTime.of(21, 0), endTime = LocalTime.of(21, 45),
                repeat = Repeat(Freq.WEEKLY), reminders = listOf(15), createdAt = now, updatedAt = now),
            Item(id(), "Sprint demo", "", ItemType.EVENT, "work", today.plusDays(2), LocalTime.of(16, 30), endTime = LocalTime.of(17, 30), createdAt = now, updatedAt = now),
            Item(id(), "Pay credit card bills", "💳", ItemType.TASK, "finance", today.withDayOfMonth(1), repeat = Repeat(Freq.MONTHLY), createdAt = now, updatedAt = now),
            Item(id(), "Loan EMI reminder", "", ItemType.TASK, "finance", today.withDayOfMonth(8), repeat = Repeat(Freq.MONTHLY), createdAt = now, updatedAt = now),
            Item(id(), "Family dinner", "🍲", ItemType.EVENT, "family", today.plusDays(1), LocalTime.of(20, 0), createdAt = now, updatedAt = now),
            Item(id(), "Gym", "", ItemType.EVENT, "health", today, LocalTime.of(7, 0), endTime = LocalTime.of(8, 0),
                repeat = Repeat(Freq.WEEKLY, byDays = listOf(1, 3, 5)), createdAt = now, updatedAt = now),
            Item(id(), "Book cab to station", "", ItemType.TASK, "travel", tripStart.minusDays(2), createdAt = now, updatedAt = now),
            Item(id(), "Interview prep sprint", "🎯", ItemType.EVENT, "personal", today.plusDays(16), endDate = today.plusDays(22), tentative = true,
                milestones = listOf(Milestone(id(), today.plusDays(22), null, "Mock interview")), createdAt = now, updatedAt = now),
            Item(id(), "Ideas for the weekend", "", ItemType.NOTE, "personal", today.plusDays(3), notes = "Try the new café", createdAt = now, updatedAt = now),
            Item(reportId, "Send the weekly report", "", ItemType.TASK, "work", today, LocalTime.of(18, 0), priority = Priority.MEDIUM, createdAt = now, updatedAt = now),
            Item(id(), "Morning walk", "", ItemType.TASK, "health", today, done = true, createdAt = now, updatedAt = now),
            Item(id(), "Call the bank about the card", "", ItemType.TASK, "finance", today.minusDays(2), priority = Priority.HIGH, createdAt = now, updatedAt = now),
        )
        val list = TaskList(
            id(), "Before the trip", "travel", "🧳", listOf("Bookings", "Packing"),
            listOf(
                ListTask(id(), "Train tickets", "Bookings", today.minusDays(1), done = true),
                ListTask(id(), "Hotel near the beach", "Bookings", today.plusDays(2), priority = Priority.HIGH),
                ListTask(id(), "Travel insurance", "Bookings", today.plusDays(5), priority = Priority.MEDIUM),
                ListTask(id(), "Sunscreen and hats", "Packing", tripStart.minusDays(1)),
                ListTask(id(), "Chargers", "Packing"),
            ), now,
        )
        val list2 = TaskList(
            id(), "December admin", "finance", "🗂️", emptyList(),
            listOf(
                ListTask(id(), "Submit investment proofs", due = today, priority = Priority.HIGH),
                ListTask(id(), "Renew health policy", due = today.plusDays(12), remind = true),
                ListTask(id(), "Update budget sheet", done = true),
            ), now,
        )
        val layers = listOf(
            LayerEntry(id(), LayerKind.SEASON, "Wedding season", today.plusDays(4), today.plusDays(40)),
            LayerEntry(id(), LayerKind.GOAL, "Finish course module", today.plusDays(13)),
            LayerEntry(id(), LayerKind.OFFICE, "Office holiday", today.plusDays(19)),
        )
        d = d.copy(items = items, lists = listOf(list, list2), layers = d.layers + layers, settings = d.settings.copy(onboarded = true),
            focus = mapOf(today to DayFocus("Send the weekly report", "i/$reportId")))
        return d
    }
}
