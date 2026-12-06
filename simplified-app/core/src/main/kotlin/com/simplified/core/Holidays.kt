package com.simplified.core

import java.time.LocalDate

/**
 * Maharashtra public holidays. 2026 is the official list (GAD notification, 5 Dec 2025).
 * 2027 is an estimate until the state publishes its list; moon-based dates can move by a day.
 */
object Holidays {
    const val VERSION = 1

    private val official2026 = listOf(
        "2026-01-26" to "Republic Day", "2026-02-15" to "Mahashivratri", "2026-02-19" to "Chhatrapati Shivaji Maharaj Jayanti",
        "2026-03-03" to "Holi (second day)", "2026-03-19" to "Gudhi Padwa", "2026-03-21" to "Ramzan-Id",
        "2026-03-26" to "Ram Navami", "2026-03-31" to "Mahavir Janmakalyanak", "2026-04-03" to "Good Friday",
        "2026-04-14" to "Dr. Babasaheb Ambedkar Jayanti", "2026-05-01" to "Maharashtra Din", "2026-05-01" to "Buddha Pournima",
        "2026-05-28" to "Bakri Id", "2026-06-26" to "Moharrum", "2026-08-15" to "Independence Day",
        "2026-08-15" to "Parsi New Year", "2026-08-26" to "Id-e-Milad", "2026-09-14" to "Ganesh Chaturthi",
        "2026-10-02" to "Mahatma Gandhi Jayanti", "2026-10-20" to "Dasara", "2026-11-08" to "Diwali (Laxmi Pujan)",
        "2026-11-10" to "Diwali (Bali Pratipada)", "2026-11-24" to "Guru Nanak Jayanti", "2026-12-25" to "Christmas",
    )

    private val estimate2027 = listOf(
        Triple("2027-01-26", "Republic Day", false), Triple("2027-02-19", "Chhatrapati Shivaji Maharaj Jayanti", false),
        Triple("2027-03-06", "Mahashivratri", true), Triple("2027-03-10", "Ramzan-Id", true), Triple("2027-03-22", "Holi (second day)", true),
        Triple("2027-03-26", "Good Friday", true), Triple("2027-04-07", "Gudhi Padwa", true), Triple("2027-04-14", "Dr. Babasaheb Ambedkar Jayanti", false),
        Triple("2027-04-15", "Ram Navami", true), Triple("2027-04-18", "Mahavir Jayanti", true), Triple("2027-05-01", "Maharashtra Din", false),
        Triple("2027-05-17", "Bakri Id", true), Triple("2027-05-20", "Buddha Pournima", true), Triple("2027-06-16", "Moharrum", true),
        Triple("2027-08-15", "Independence Day", false), Triple("2027-08-15", "Id-e-Milad", true), Triple("2027-09-04", "Ganesh Chaturthi", true),
        Triple("2027-10-02", "Mahatma Gandhi Jayanti", false), Triple("2027-10-09", "Dasara", true), Triple("2027-10-29", "Diwali (Laxmi Pujan)", true),
        Triple("2027-11-13", "Guru Nanak Jayanti", true), Triple("2027-12-25", "Christmas", false),
    )

    fun builtIn(): List<LayerEntry> {
        val out = ArrayList<LayerEntry>()
        official2026.forEachIndexed { i, (d, t) ->
            out += LayerEntry("h26-$i", LayerKind.HOLIDAY, t, LocalDate.parse(d), note = "", builtIn = true)
        }
        estimate2027.forEachIndexed { i, (d, t, est) ->
            out += LayerEntry("h27-$i", LayerKind.HOLIDAY, t, LocalDate.parse(d), note = if (est) "est." else "", builtIn = true)
        }
        return out
    }

    /** Adds built-in holidays the user does not have yet, without bringing back ones they deleted. */
    fun seed(data: AppData): AppData {
        if (data.holidaysSeeded >= VERSION) return data
        val have = data.layers.map { it.id }.toSet()
        return data.copy(layers = data.layers + builtIn().filter { it.id !in have }, holidaysSeeded = VERSION)
    }
}
