@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.simplified.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.simplified.app.ui.theme.LocalTones
import com.simplified.app.ui.theme.LocalUi
import com.simplified.core.Priority
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

// ------------------------------------------------------------------ feedback

@Composable
fun rememberTick(): () -> Unit {
    val h = LocalHapticFeedback.current
    val on = LocalUi.current.haptics
    return remember(h, on) { { if (on) h.performHapticFeedback(HapticFeedbackType.TextHandleMove) } }
}

@Composable
fun rememberThud(): () -> Unit {
    val h = LocalHapticFeedback.current
    val on = LocalUi.current.haptics
    return remember(h, on) { { if (on) h.performHapticFeedback(HapticFeedbackType.LongPress) } }
}

// ------------------------------------------------------------------ text

@Composable
fun Title(text: String, modifier: Modifier = Modifier, size: Int = 30, color: Color = LocalTones.current.ink) {
    Text(text, modifier, color = color, fontFamily = LocalUi.current.wide, fontWeight = FontWeight.ExtraBold, fontSize = size.sp,
        lineHeight = (size * 1.08).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
fun Label(text: String, modifier: Modifier = Modifier, color: Color = LocalTones.current.ink2) {
    Text(text.uppercase(), modifier, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, maxLines = 1)
}

@Composable
fun Muted(text: String, modifier: Modifier = Modifier, size: Int = 13, maxLines: Int = Int.MAX_VALUE) {
    Text(text, modifier, color = LocalTones.current.ink2, fontSize = size.sp, lineHeight = (size * 1.35).sp, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

// ------------------------------------------------------------------ containers

@Composable
fun Panel(modifier: Modifier = Modifier, padding: Dp = LocalUi.current.pad, content: @Composable ColumnScope.() -> Unit) {
    val t = LocalTones.current
    val ui = LocalUi.current
    Column(
        modifier
            .fillMaxWidth()
            .softCard(RoundedCornerShape(ui.corner))
            .padding(padding),
        content = content,
    )
}

/**
 * A card's background and edge. Classic: a hairline border. Soft (light): no border, a gentle
 * shadow, so cards float on the warm page. Soft (dark): a faint border, since shadows vanish there.
 */
@Composable
fun Modifier.softCard(shape: androidx.compose.ui.graphics.Shape, color: Color = LocalTones.current.surface): Modifier {
    val t = LocalTones.current
    return if (t.soft && !t.dark) this.shadow(10.dp, shape, clip = false, ambientColor = Color(0x14000000), spotColor = Color(0x1F3A2A1A)).clip(shape).background(color)
    else this.clip(shape).background(color).border(1.dp, t.line, shape)
}

// ------------------------------------------------------------------ priority

/** The colour of a priority dot, or null for no priority. */
@Composable
fun priorityColor(p: Priority): Color? {
    val t = LocalTones.current
    return when (p) {
        Priority.HIGH -> t.danger
        Priority.MEDIUM -> if (t.dark) Color(0xFFF2BB4F) else Color(0xFFC98A12)
        Priority.LOW -> if (t.dark) Color(0xFF72B7FF) else Color(0xFF0B63B5)
        Priority.NONE -> null
    }
}

fun priorityName(p: Priority): String = when (p) {
    Priority.HIGH -> "High"
    Priority.MEDIUM -> "Medium"
    Priority.LOW -> "Low"
    Priority.NONE -> "None"
}

/** High / Medium / Low / None as chips with coloured dots. */
@Composable
fun PriorityChips(selected: Priority, onSelect: (Priority) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(Priority.HIGH, Priority.MEDIUM, Priority.LOW, Priority.NONE).forEach { p ->
            Chip(priorityName(p), selected == p, { onSelect(p) }, Modifier.testTag("priority-" + p.name.lowercase()), dot = priorityColor(p))
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(text, Modifier.weight(1f))
        action?.invoke()
    }
}

/** A full-screen page with a back button, used for the editor and every settings page. */
@Composable
fun Page(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    backIcon: ImageVector = Ic.Back,
    actions: @Composable RowScope.() -> Unit = {},
    scroll: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val t = LocalTones.current
    val ui = LocalUi.current
    Column(modifier.fillMaxSize().background(t.bg)) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(start = 6.dp, end = 10.dp, top = 6.dp, bottom = 4.dp).heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBtn(backIcon, "Back", onBack)
            Text(title, Modifier.weight(1f).padding(start = 4.dp), fontFamily = ui.wide, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp,
                color = t.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            actions()
        }
        val inner = Modifier.fillMaxSize().padding(horizontal = ui.pad)
        if (scroll) {
            Column(inner.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp), content = content)
        } else {
            Column(inner.navigationBarsPadding(), content = content)
        }
    }
}

// ------------------------------------------------------------------ buttons

@Composable
fun IconBtn(icon: ImageVector, desc: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = LocalTones.current.ink, size: Dp = 44.dp, background: Color = Color.Transparent) {
    Box(
        modifier.size(size).clip(CircleShape).background(background).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, tint = tint, modifier = Modifier.size(22.dp)) }
}

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    filled: Boolean = true,
    enabled: Boolean = true,
    color: Color = LocalTones.current.accent,
) {
    val t = LocalTones.current
    val bg = if (!filled) Color.Transparent else if (enabled) color else t.line
    val fg = if (!filled) (if (enabled) color else t.ink3) else if (enabled) (if (color == t.accent) t.onAccent else Color.White) else t.ink3
    Row(
        modifier
            .heightIn(min = 46.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .then(if (!filled) Modifier.border(1.5.dp, if (enabled) color.copy(alpha = 0.5f) else t.line, RoundedCornerShape(50)) else Modifier)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) { Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, color = fg, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
    }
}

@Composable
fun Chip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dot: Color? = null,
    leading: String? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val t = LocalTones.current
    val bg by animateColorAsState(if (selected) t.ink else t.surface, label = "chipbg")
    val fg by animateColorAsState(if (selected) t.bg else t.ink, label = "chipfg")
    Row(
        modifier
            .heightIn(min = 36.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(1.dp, if (selected) t.ink else t.line, RoundedCornerShape(50))
            .then(
                if (onLongClick != null) Modifier.combinedClickableCompat(onClick, onLongClick) else Modifier.clickable(onClick = onClick),
            )
            .padding(horizontal = 13.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) { Box(Modifier.size(9.dp).clip(CircleShape).background(dot)); Spacer(Modifier.width(7.dp)) }
        if (leading != null) { Text(leading, fontSize = 14.sp); Spacer(Modifier.width(6.dp)) }
        Text(text, color = fg, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.combinedClickableCompat(onClick: () -> Unit, onLongClick: () -> Unit): Modifier =
    this.combinedClickable(onClick = onClick, onLongClick = onLongClick)

/** Pill-shaped switcher with a sliding highlight. */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val t = LocalTones.current
    val tick = rememberTick()
    BoxWithConstraints(
        modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(50)).background(t.sunken).padding(3.dp),
    ) {
        val w = maxWidth / options.size
        val x by animateDpAsState(w * selected, spring(dampingRatio = 0.8f, stiffness = 500f), label = "seg")
        Box(Modifier.offset(x = x).width(w).fillMaxHeight().clip(RoundedCornerShape(50)).background(t.surface).border(1.dp, t.line, RoundedCornerShape(50)))
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { i, o ->
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(50)).testTag("seg-" + o.lowercase().replace(' ', '-'))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { if (i != selected) { tick(); onSelect(i) } },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(o, color = if (i == selected) t.ink else t.ink2, fontSize = 13.5.sp, fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ rows for settings

@Composable
fun SettingRow(title: String, subtitle: String? = null, onClick: (() -> Unit)? = null, icon: ImageVector? = null, trailing: @Composable (() -> Unit)? = null) {
    val t = LocalTones.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(t.sunken), contentAlignment = Alignment.Center) { Icon(icon, null, tint = t.ink, modifier = Modifier.size(19.dp)) }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = t.ink, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) Muted(subtitle, size = 13)
        }
        if (trailing != null) { Spacer(Modifier.width(10.dp)); trailing() }
    }
}

@Composable
fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, subtitle: String? = null, icon: ImageVector? = null) {
    val t = LocalTones.current
    SettingRow(title, subtitle, onClick = { onChange(!checked) }, icon = icon) {
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = t.accent, checkedThumbColor = t.onAccent, uncheckedTrackColor = t.sunken, uncheckedBorderColor = t.line),
        )
    }
}

@Composable
fun SliderRow(title: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int, label: String, onChange: (Float) -> Unit) {
    val t = LocalTones.current
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp, horizontal = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = t.ink, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(label, color = t.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range, steps = steps)
    }
}

@Composable
fun ChoiceRow(title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit, subtitle: String? = null) {
    val t = LocalTones.current
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 4.dp)) {
        Text(title, color = t.ink, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
        if (subtitle != null) Muted(subtitle)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEachIndexed { i, o -> Chip(o, i == selected, { onSelect(i) }) }
        }
    }
}

@Composable
fun Divider(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(LocalTones.current.line))
}

// ------------------------------------------------------------------ text field

@Composable
fun Field(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    size: Int = 16,
    weight: FontWeight = FontWeight.Normal,
    minLines: Int = 1,
    capitalize: Boolean = true,
) {
    val t = LocalTones.current
    val ui = LocalUi.current
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = singleLine,
        minLines = minLines,
        textStyle = TextStyle(color = t.ink, fontSize = size.sp, fontWeight = weight, fontFamily = ui.body, lineHeight = (size * 1.35).sp),
        cursorBrush = SolidColor(t.accent),
        keyboardOptions = KeyboardOptions(capitalization = if (capitalize) KeyboardCapitalization.Sentences else KeyboardCapitalization.None),
        modifier = modifier,
        decorationBox = { inner ->
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(ui.cornerSm)).background(t.sunken).padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                if (value.isEmpty()) Text(placeholder, color = t.ink3, fontSize = size.sp, fontWeight = weight)
                inner()
            }
        },
    )
}

// ------------------------------------------------------------------ small pieces

@Composable
fun Dot(color: Color, size: Dp = 9.dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(CircleShape).background(color))
}

@Composable
fun Tag(text: String, color: Color = LocalTones.current.ink2, bg: Color = LocalTones.current.sunken) {
    Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(bg).padding(horizontal = 7.dp, vertical = 2.dp))
}

@Composable
fun EmptyNote(title: String, text: String, modifier: Modifier = Modifier) {
    val t = LocalTones.current
    Column(modifier.fillMaxWidth().padding(vertical = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(54.dp).clip(CircleShape).background(t.sunken), contentAlignment = Alignment.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(26.dp).height(9.dp).border(2.dp, t.ink3, RoundedCornerShape(50)))
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(title, color = t.ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Muted(text, Modifier.padding(top = 2.dp).widthIn(max = 300.dp))
    }
}

// ------------------------------------------------------------------ pickers

/** [typed] opens on typing the date, for days that are years away. */
@Composable
fun DatePickDialog(initial: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit, typed: Boolean = false) {
    val state = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        initialDisplayMode = if (typed) androidx.compose.material3.DisplayMode.Input else androidx.compose.material3.DisplayMode.Picker)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                onDismiss()
            }) { Text("Done") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) { DatePicker(state = state) }
}

@Composable
fun TimePickDialog(initial: LocalTime?, use24h: Boolean, onPick: (LocalTime) -> Unit, onClear: (() -> Unit)?, onDismiss: () -> Unit) {
    val start = initial ?: LocalTime.of(9, 0)
    val state = rememberTimePickerState(initialHour = start.hour, initialMinute = start.minute, is24Hour = use24h)
    var typing by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onPick(LocalTime.of(state.hour, state.minute)); onDismiss() }) { Text("Done") } },
        dismissButton = {
            Row {
                if (onClear != null) TextButton(onClick = { onClear(); onDismiss() }) { Text("No time") }
                TextButton(onClick = { typing = !typing }) { Text(if (typing) "Clock" else "Type") }
            }
        },
        text = {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (typing) TimeInput(state = state) else TimePicker(state = state)
            }
        },
    )
}

val EmojiSet = listOf(
    "✨", "💼", "📊", "📞", "💻", "🎯", "📚", "✍️", "🧠", "🏆",
    "✈️", "🚆", "🚗", "🏖️", "🏔️", "🗺️", "🧳", "🏨", "⛺", "🚌",
    "🏡", "👪", "🎂", "🎉", "💍", "🍲", "☕", "🍿", "🎬", "🎶",
    "💪", "🏃", "🧘", "🏥", "💊", "🦷", "🩺", "🥗", "🛌", "🚴",
    "₹", "💳", "🏦", "📈", "🧾", "🛒", "🎁", "🔧", "🧹", "🌱",
    "🙏", "🪔", "🌙", "🌧️", "☀️", "❄️", "📌", "⭐", "❤️", "⚠️",
)

@Composable
fun EmojiDialog(current: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val t = LocalTones.current
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = { if (current.isNotEmpty()) TextButton(onClick = { onPick(""); onDismiss() }) { Text("Remove") } },
        title = { Text("Pick a sticker") },
        text = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                EmojiSet.forEach { e ->
                    Box(
                        Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)).background(if (e == current) t.accentSoft else Color.Transparent)
                            .clickable { onPick(e); onDismiss() },
                        contentAlignment = Alignment.Center,
                    ) { Text(e, fontSize = 22.sp) }
                }
            }
        },
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, danger: Boolean = false) {
    val t = LocalTones.current
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text(confirm, color = if (danger) t.danger else t.accent, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text(title) },
        text = { Text(text) },
    )
}

/** Converts dp to px inside composables. */
@Composable
fun Dp.px(): Float = with(LocalDensity.current) { this@px.toPx() }

val NoPadding = PaddingValues(0.dp)
