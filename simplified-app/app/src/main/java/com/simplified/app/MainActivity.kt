package com.simplified.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import androidx.fragment.app.FragmentActivity
import com.simplified.app.security.AppLock
import com.simplified.app.ui.AppRoot
import kotlinx.coroutines.launch
import java.time.LocalDate

class MainActivity : FragmentActivity() {
    private val pendingShare = mutableStateOf<String?>(null)
    private val pendingDate = mutableStateOf<LocalDate?>(null)
    private val pendingToday = mutableStateOf<LocalDate?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handle(intent)
        val app = application as SimplifiedApp
        // Small encrypted file: reading it first means the lock screen (if on) shows before anything else.
        app.store.loadBlocking()
        if (savedInstanceState == null) app.freshStart(app.store.data.value.settings.defaultView)
        AppLock.onStart(app.store.data.value.settings.appLock)
        setContent { AppRoot(app, pendingShare, pendingDate, pendingToday) }
    }

    /** Shows a date on the calendar (used by reminder taps and tests). */
    fun showDate(d: LocalDate) { pendingDate.value = d }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        if (intent == null) return
        if (intent.action == Intent.ACTION_SEND) {
            intent.getStringExtra(Intent.EXTRA_TEXT)?.let { pendingShare.value = it }
        }
        intent.getStringExtra("openDate")?.let { s -> runCatching { LocalDate.parse(s) }.getOrNull()?.let { pendingDate.value = it } }
        // From the home-screen widget: show that day on Today.
        intent.getStringExtra("openToday")?.let { s -> runCatching { LocalDate.parse(s) }.getOrNull()?.let { pendingToday.value = it } }
    }

    override fun onStart() {
        super.onStart()
        val app = application as SimplifiedApp
        AppLock.onStart(app.store.data.value.settings.appLock)
    }

    override fun onResume() {
        super.onResume()
        val app = application as SimplifiedApp
        app.sync.requestSync("app opened", 300)
    }

    override fun onStop() {
        super.onStop()
        AppLock.onStop()
        val app = application as SimplifiedApp
        app.appScope.launch { app.store.saveNow() }
    }
}
