package com.simplified.app.ui.onboarding

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.simplified.app.SimplifiedApp
import com.simplified.app.sync.CalendarChangeJob
import com.simplified.app.ui.components.Muted
import com.simplified.app.ui.components.PillButton
import com.simplified.app.ui.theme.LocalTones
import com.simplified.app.ui.theme.LocalUi
import kotlinx.coroutines.launch

@Composable
fun Onboarding(app: SimplifiedApp) {
    val t = LocalTones.current
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by remember { mutableIntStateOf(0) }
    fun finish() = app.store.settings { it.copy(onboarded = true) }
    val calendarAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.all { it }) {
            app.store.settings { it.copy(phoneLink = true) }
            CalendarChangeJob.schedule(ctx)
            scope.launch { app.sync.syncNow("linked during setup") }
        }
        step = 2
    }
    val notifyAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { finish() }

    Column(Modifier.fillMaxSize().background(t.bg).statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp)) {
        Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (0..2).forEach { i -> Box(Modifier.height(4.dp).width(if (i == step) 28.dp else 12.dp).clip(RoundedCornerShape(2.dp)).background(if (i <= step) t.accent else t.line)) }
        }
        AnimatedContent(
            targetState = step, modifier = Modifier.weight(1f),
            transitionSpec = { (slideInHorizontally { it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 3 } + fadeOut()) },
            label = "onboarding",
        ) { s ->
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                when (s) {
                    0 -> {
                        Hero()
                        Spacer(Modifier.height(28.dp))
                        Text("Simplified", color = t.ink, fontFamily = ui.wide, fontWeight = FontWeight.ExtraBold, fontSize = 40.sp)
                        Spacer(Modifier.height(8.dp))
                        Muted("Your plans as lines with dots for the moments that matter, leave as a soft tint, lists that land on the calendar, and a light timeline to see months at once.", size = 16)
                    }
                    1 -> {
                        Text("Link with Claude", color = t.ink, fontFamily = ui.wide, fontWeight = FontWeight.ExtraBold, fontSize = 32.sp)
                        Spacer(Modifier.height(10.dp))
                        Muted("Simplified keeps its own calendar on this phone. When you chat in the Claude app, Claude can add plans to it or read them back, always after asking you.", size = 16)
                        Spacer(Modifier.height(10.dp))
                        Muted("It needs calendar access for that. Nothing goes online: Simplified has no internet permission at all.", size = 14)
                    }
                    else -> {
                        Text("Reminders", color = t.ink, fontFamily = ui.wide, fontWeight = FontWeight.ExtraBold, fontSize = 32.sp)
                        Spacer(Modifier.height(10.dp))
                        Muted("Set a reminder on anything (at the time, 15 minutes before, a day before) and Simplified rings even when it's closed. Nothing rings unless you ask.", size = 16)
                    }
                }
            }
        }
        Column(Modifier.padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (step) {
                0 -> PillButton("Get started", { step = 1 }, Modifier.fillMaxWidth())
                1 -> {
                    PillButton("Link with Claude", { calendarAsk.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)) }, Modifier.fillMaxWidth())
                    PillButton("Not now", { step = 2 }, Modifier.fillMaxWidth(), filled = false, color = t.ink)
                }
                else -> {
                    PillButton("Allow notifications", { notifyAsk.launch(Manifest.permission.POST_NOTIFICATIONS) }, Modifier.fillMaxWidth())
                    PillButton("Not now", { finish() }, Modifier.fillMaxWidth(), filled = false, color = t.ink)
                }
            }
        }
    }
}

/** A tiny drawing of what Simplified does: a week with a line, dots and a tinted leave day. */
@Composable
private fun Hero() {
    val t = LocalTones.current
    Canvas(Modifier.fillMaxWidth().height(150.dp)) {
        val cw = size.width / 7f
        val ch = size.height / 2f
        for (r in 0..1) for (c in 0..6) {
            val tl = Offset(c * cw + 3f, r * ch + 3f)
            val bg = when {
                r == 1 && c in 1..3 -> t.leave
                r == 0 && c == 5 -> t.holiday
                else -> t.sunken
            }
            drawRoundRect(bg, tl, Size(cw - 6f, ch - 6f), CornerRadius(14.dp.toPx()))
        }
        val y = ch * 0.62f
        val h = 16.dp.toPx()
        drawRoundRect(t.accent, Offset(cw * 1.5f, y - h / 2), Size(cw * 3.2f, h), CornerRadius(h / 2), style = Stroke(2.5.dp.toPx()))
        listOf(1.9f, 3.1f, 4.4f).forEach { x ->
            drawCircle(t.bg, 7.dp.toPx(), Offset(cw * x, y))
            drawCircle(t.accent, 5.dp.toPx(), Offset(cw * x, y))
        }
        val y2 = ch * 1.55f
        drawRoundRect(t.ink2, Offset(cw * 4.2f, y2 - h / 2), Size(cw * 2.5f, h), CornerRadius(h / 2), style = Stroke(2.dp.toPx()))
    }
}

@Composable
fun LockScreen(message: String?, onUnlock: () -> Unit) {
    val t = LocalTones.current
    val ui = LocalUi.current
    Column(Modifier.fillMaxSize().background(t.bg), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(t.accent), contentAlignment = Alignment.Center) {
            androidx.compose.material3.Icon(com.simplified.app.ui.components.Ic.Lock, null, tint = t.onAccent, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text("Simplified is locked", color = t.ink, fontFamily = ui.wide, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
        if (message != null) Muted(message, Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(20.dp))
        PillButton("Unlock", onUnlock)
    }
}
