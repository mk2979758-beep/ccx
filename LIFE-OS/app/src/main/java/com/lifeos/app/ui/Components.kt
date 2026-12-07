package com.lifeos.app.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.input.KeyboardType
import kotlinx.coroutines.launch
import java.util.Calendar

/** Water-ripple tap feedback: a soft circle expands from the touch point, with a light haptic tick. */
fun Modifier.waterRipple(color: Color, action: () -> Unit): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val prog = remember { Animatable(0f) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val cb by rememberUpdatedState(action)
    this.drawWithContent {
        drawContent()
        if (prog.value > 0f && prog.value < 1f) drawCircle(color.copy(alpha = 0.30f * (1f - prog.value)), size.maxDimension * prog.value, origin)
    }.pointerInput(Unit) {
        detectTapGestures(onTap = { pos ->
            origin = pos
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            scope.launch { prog.snapTo(0.01f); prog.animateTo(1f, tween(450, easing = FastOutSlowInEasing)); prog.snapTo(0f) }
            cb()
        })
    }.semantics(mergeDescendants = true) { role = Role.Button; onClick { cb(); true } }
}

@Composable
fun Glass(
    modifier: Modifier = Modifier, tint: Color? = null, corner: Dp? = null, pad: Dp = 16.dp,
    onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit
) {
    val l = LocalLife.current
    val shape = RoundedCornerShape(corner ?: l.corner)
    val base = if (l.dark) Color(0xFF2E2E3A) else Color.White
    Column(
        modifier.shadow(10.dp, shape, ambientColor = l.accent.copy(alpha = 0.25f), spotColor = l.accent.copy(alpha = 0.25f))
            .clip(shape)
            .background(base.copy(alpha = l.alpha))
            .then(if (tint != null) Modifier.background(tint.copy(alpha = 0.16f)) else Modifier)
            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = if (l.dark) 0.06f else 0.35f), Color.Transparent)))
            .border(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = if (l.dark) 0.30f else 0.95f), Color.White.copy(alpha = 0.12f))), shape)
            .then(if (onClick != null) Modifier.waterRipple(l.accent, onClick) else Modifier)
            .padding(pad),
        content = content
    )
}

@Composable
fun GButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null,
            filled: Boolean = true, color: Color? = null, small: Boolean = false) {
    val l = LocalLife.current; val c = color ?: l.accent; val shape = RoundedCornerShape(50)
    Row(
        modifier.clip(shape)
            .then(if (filled) Modifier.background(Brush.horizontalGradient(listOf(c, c.copy(alpha = 0.78f))))
            else Modifier.background(c.copy(alpha = 0.14f)).border(1.dp, c.copy(alpha = 0.4f), shape))
            .waterRipple(if (filled) Color.White else c, onClick)
            .padding(horizontal = if (small) 14.dp else 20.dp, vertical = if (small) 8.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp), tint = if (filled) Color.White else c); Spacer(Modifier.width(6.dp)) }
        Text(text, color = if (filled) Color.White else c, fontWeight = FontWeight.SemiBold, fontSize = if (small) 13.sp else 15.sp, maxLines = 1)
    }
}

@Composable
fun Pill(text: String, selected: Boolean, onClick: () -> Unit, color: Color? = null) {
    val l = LocalLife.current; val c = color ?: l.accent; val shape = RoundedCornerShape(50)
    Box(Modifier.clip(shape).background(if (selected) c else c.copy(alpha = 0.12f)).waterRipple(c, onClick).padding(horizontal = 14.dp, vertical = 8.dp)) {
        Text(text, color = if (selected) Color.White else l.text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Flow(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
fun IconBtn(icon: ImageVector, desc: String, onClick: () -> Unit, tint: Color? = null) {
    IconButton(onClick) { Icon(icon, desc, tint = tint ?: LocalLife.current.text) }
}

@Composable fun Sub(text: String, modifier: Modifier = Modifier, size: Int = 13) =
    Text(text, modifier, color = LocalLife.current.sub, fontSize = size.sp)

@Composable fun Title(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, fontWeight = FontWeight.Bold, fontSize = 18.sp)

@Composable
fun Bar(p: Float, color: Color, modifier: Modifier = Modifier, h: Dp = 8.dp) {
    Box(modifier.fillMaxWidth().height(h).clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.15f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(p.coerceIn(0f, 1f)).clip(RoundedCornerShape(50)).background(color))
    }
}

@Composable
fun Field(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier.fillMaxWidth(),
          number: Boolean = false, singleLine: Boolean = true, minLines: Int = 1) {
    val l = LocalLife.current
    OutlinedTextField(value, onChange, modifier, label = { Text(label) }, singleLine = singleLine, minLines = minLines,
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text),
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = l.accent, focusedLabelColor = l.accent, cursorColor = l.accent))
}

@Composable
fun GDialog(title: String, onDismiss: () -> Unit, confirm: String = "Save", onConfirm: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    val l = LocalLife.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = if (l.dark) Color(0xFF24242C) else Color.White,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp), content = content) },
        confirmButton = { if (onConfirm != null) TextButton(onConfirm) { Text(confirm, color = l.accent, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onDismiss) { Text(if (onConfirm == null) "Close" else "Cancel", color = l.sub) } }
    )
}

@Composable
fun Page(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {},
         bottomPad: Dp = 24.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) { IconBtn(Icons.Rounded.ArrowBack, "Back", onBack); Spacer(Modifier.width(4.dp)) }
            Text(title, Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 26.sp)
            actions()
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            content()
            Spacer(Modifier.height(bottomPad)); Spacer(Modifier.navigationBarsPadding())
        }
    }
}

@Composable
fun Ring(progress: Float, diameter: Dp, stroke: Dp, color: Color, content: @Composable BoxScope.() -> Unit = {}) {
    val p by animateFloatAsState(progress.coerceIn(0f, 1f), spring(stiffness = Spring.StiffnessLow), label = "ring")
    Box(Modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = stroke.toPx(); val d = this.size.minDimension - s
            drawArc(color.copy(alpha = 0.15f), -90f, 360f, false, Offset(s / 2, s / 2), Size(d, d), style = Stroke(s, cap = StrokeCap.Round))
            if (p > 0f) drawArc(color, -90f, 360f * p, false, Offset(s / 2, s / 2), Size(d, d), style = Stroke(s, cap = StrokeCap.Round))
        }
        content()
    }
}

@Composable
fun StackBars(data: List<List<Float>>, colors: List<Color>, labels: List<String>, modifier: Modifier = Modifier.fillMaxWidth().height(150.dp)) {
    val l = LocalLife.current
    val max = (data.maxOfOrNull { it.sum() } ?: 0f).coerceAtLeast(0.0001f)
    Column(modifier) {
        Canvas(Modifier.weight(1f).fillMaxWidth()) {
            val n = data.size.coerceAtLeast(1); val gap = size.width / n; val bw = gap * 0.62f
            data.forEachIndexed { i, seg ->
                var y = size.height
                seg.forEachIndexed { j, v ->
                    val h = size.height * (v / max)
                    if (h > 0.5f) { drawRoundRect(colors[j % colors.size], Offset(i * gap + (gap - bw) / 2, y - h), Size(bw, h), CornerRadius(bw / 4)); y -= h }
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            labels.forEach { Text(it, Modifier.weight(1f), fontSize = 9.sp, textAlign = TextAlign.Center, color = l.sub, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip) }
        }
    }
}

data class DockItem(val route: String, val label: String, val icon: ImageVector)

/** Floating bottom dock with a soft pink droplet that springs behind the active icon. */
@Composable
fun Dock(items: List<DockItem>, current: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val l = LocalLife.current
    val haptic = LocalHapticFeedback.current
    Glass(modifier, corner = 32.dp, pad = 8.dp) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
            items.forEach { it0 ->
                val sel = it0.route == current
                val k by animateFloatAsState(if (sel) 1f else 0f, spring(dampingRatio = 0.5f, stiffness = 380f), label = "drop")
                Column(
                    Modifier.weight(1f).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onSelect(it0.route)
                    }.padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize()) {
                            val r = size.minDimension / 2 * (0.55f + 0.45f * k)
                            drawCircle(Brush.radialGradient(listOf(l.accent.copy(alpha = 0.45f * k), l.accent.copy(alpha = 0.10f * k), Color.Transparent)), r * 1.15f)
                        }
                        Icon(it0.icon, it0.label, tint = if (sel) l.accent else l.sub, modifier = Modifier.size(24.dp))
                    }
                    Text(it0.label, fontSize = 11.sp, color = if (sel) l.accent else l.sub, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}

fun pickTime(ctx: Context, initial: Int, onPick: (Int) -> Unit) {
    TimePickerDialog(ctx, { _, h, m -> onPick(h * 60 + m) }, initial / 60, initial % 60, true).show()
}

fun pickDateTime(ctx: Context, initialMs: Long, onPick: (Long) -> Unit) {
    val c = Calendar.getInstance().apply { timeInMillis = initialMs }
    DatePickerDialog(ctx, { _, y, mo, d ->
        TimePickerDialog(ctx, { _, h, mi ->
            onPick(Calendar.getInstance().apply { set(y, mo, d, h, mi, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis)
        }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show()
    }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
}
