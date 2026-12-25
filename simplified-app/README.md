# Simplified

A calendar for Android, built around how Shreyas plans: multi-day plans as one outlined line with
dots for key moments, leave as a light tint, holidays and seasons as layers, lists whose dated tasks
land on the calendar, and a light Gantt-style timeline. It opens on Today: a greeting, the day's one
focus, pebbles that fill as tasks get done (green near the end), and a Friday review of the week to
send to Claude. A violet home-screen widget shows how many tasks are left and each open task as a
speech bubble (high priority ones first, lit in peach), with a ring to tick it. It links with Claude through
a private "Simplified" calendar on the phone. The mic button takes several tasks in one go: the phone's own
offline speech engine writes the words, plain rules (`core/Speech.kt`) split and clean them, and they are added
only after a yes. A time is never made up: "at 7" without AM or PM comes back as a question. No internet permission; data is encrypted on the phone.

## Install
Open **Releases**, pick the newest "Simplified build", download `Simplified.apk` on the phone and open it.
Every build is signed with the same key (`signing/`), so updates install over the old version and keep your data.

## What's in the code
- `core/` plain Kotlin, tested on any JVM: data model, repeats and RRULEs, month/week/timeline layouts,
  phone-calendar sync planning, export with masking, import codes, reminders planning, holidays.
- `app/` the Android app (Kotlin, Jetpack Compose): screens, encrypted store, phone-calendar sync,
  reminders, app lock, the Today widget (`widget/`).
- `ci/emulator.sh` on-device tests: screenshots of every screen in light, dark and other looks, the
  Claude link in both directions on a real calendar provider (including a focus set by Claude), the
  widget drawn and ticked through its real intent, and a real reminder.

## Build
`./gradlew :core:test :app:assembleRelease`

## Signing
The key in `signing/` is a convenience key: anyone with this repo could sign an APK as Simplified, so
only install Simplified from this repo's Releases. To switch to a private key, add the secrets
`SIMPLIFIED_KEYSTORE_B64` and `SIMPLIFIED_KEYSTORE_PASSWORD` and pass them in the workflow (a key change
means one reinstall: back up first, then restore).
