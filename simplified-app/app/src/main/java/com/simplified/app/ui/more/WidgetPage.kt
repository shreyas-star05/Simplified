package com.simplified.app.ui.more

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.simplified.app.ui.Actions
import com.simplified.app.ui.components.Ic
import com.simplified.app.ui.components.Muted
import com.simplified.app.ui.components.Page
import com.simplified.app.ui.components.Panel
import com.simplified.app.ui.components.PillButton
import com.simplified.app.ui.components.SectionTitle
import com.simplified.app.ui.components.SwitchRow
import com.simplified.app.ui.theme.LocalTones
import com.simplified.app.widget.TodayWidget
import com.simplified.core.AppData

/** The Today widget: what it shows, a button to add it, and whether it shows task titles. */
@Composable
fun WidgetPage(data: AppData, actions: Actions) {
    val t = LocalTones.current
    val ctx = LocalContext.current
    val s = data.settings
    Page("Today widget", onBack = { actions.back() }) {
        Panel {
            Text("Today on your home screen", color = t.ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Muted("How many tasks are left today, then each open task as a speech bubble. High priority ones come first, lit in peach. Tick the ring on a bubble to finish it right on the home screen; tap anywhere else to open Today.", Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(14.dp))
            PillButton("Add to home screen", {
                if (!TodayWidget.requestPin(ctx)) actions.snack("Long-press your home screen, tap Widgets, then find Simplified")
            }, Modifier.fillMaxWidth().testTag("widget-pin"), icon = Ic.Add)
            Muted("Or long-press an empty spot on your home screen, tap Widgets and find Simplified. Drag its edges to show more tasks.", Modifier.padding(top = 10.dp), size = 12)
        }
        SectionTitle("Privacy")
        Panel(padding = 8.dp) {
            SwitchRow("Show task titles", s.widgetTitles, { v -> actions.settings { it.copy(widgetTitles = v) } },
                subtitle = "The fingerprint lock can't cover your home screen. Off shows the count and each task's time, without titles.", icon = Ic.Hide)
        }
    }
}
