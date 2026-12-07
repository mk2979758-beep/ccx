package com.lifeos.app.ui

import android.widget.Toast
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeos.app.AppVM
import com.lifeos.app.core.*
import com.lifeos.app.data.Goal
import com.lifeos.app.data.percent
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun HomeScreen(vm: AppVM, go: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val goals by vm.goals.collectAsState(); val tasks by vm.todayTasks.collectAsState()
    val usage by vm.usage.collectAsState(); val focus by vm.focus.collectAsState()
    val sessions by vm.sessions.collectAsState(); val skills by vm.skills.collectAsState()
    var orbOpen by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf<Goal?>(null) }
    var remove by remember { mutableStateOf<Goal?>(null) }

    val startDay = remember { LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() }
    val focusToday = sessions.filter { it.startedAt >= startDay }.sumOf { it.actualMin }
    val real = tasks.filter { !it.isBreak }
    val planned = real.sumOf { it.durationMin }; val doneMin = real.filter { it.status == "DONE" }.sumOf { it.durationMin }
    val progress = if (planned > 0) doneMin / planned.toFloat() else 0f
    val productiveMin = focusToday + doneMin
    val now = System.currentTimeMillis()
    val active = goals.filter { it.status == "ACTIVE" }
    val shown = active.filter { it.targetAt >= now }.minByOrNull { it.targetAt } ?: active.maxByOrNull { it.targetAt }

    Page("LIFE OS", actions = { IconBtn(Icons.Rounded.Settings, "Settings & privacy", { go("settings") }) }, bottomPad = 110.dp) {
        // Countdown appears only when a goal with a date/time exists.
        if (shown != null) CountdownCard(shown, onEdit = { edit = shown }, onRemove = { remove = shown })

        AiOrb(onClick = { orbOpen = true })

        Glass(Modifier.fillMaxWidth()) {
            Title("Today's focus")
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Ring(progress, 120.dp, 12.dp, LocalLife.current.accent) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${(progress * 100).toInt()}%", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        Sub("of target", size = 11)
                    }
                }
                Spacer(Modifier.width(18.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column {
                        Sub("Daily target", size = 12)
                        Text(if (planned > 0) "${fmtDur(doneMin)} of ${fmtDur(planned)}" else "No plan yet", fontWeight = FontWeight.SemiBold)
                    }
                    Column {
                        Sub("Productive time", size = 12)
                        Text(fmtDur(productiveMin), color = LC.Mint, fontWeight = FontWeight.SemiBold)
                    }
                    Column {
                        Sub("Distraction time", size = 12)
                        if (usage.hasAccess) Text(fmtMs(usage.todayDistraction), color = LC.Red, fontWeight = FontWeight.SemiBold)
                        else Text("Enable usage access", color = LocalLife.current.accent, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.pointerInput(Unit) { detectTapGestures { go("analytics") } })
                    }
                }
            }
            if (planned == 0) { Spacer(Modifier.height(8.dp)); Sub("Plan your day in the Timetable to start tracking your target.", size = 12) }
        }

        if (focus.phase != Phase.IDLE) {
            Glass(Modifier.fillMaxWidth(), tint = LC.Mint, onClick = { go("focus") }) {
                Text("Focus session is ${if (focus.phase == Phase.BREAK) "on a break" else "running"}", fontWeight = FontWeight.Bold)
                Sub("Tap to open", size = 12)
            }
        }

        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GButton("Start Deep Focus", { go("focus") }, icon = Icons.Rounded.Timer, small = true)
            GButton("Check Distractions", { go("analytics") }, icon = Icons.Rounded.Visibility, filled = false, color = LC.Red, small = true)
            GButton("Auto-Reschedule", {
                scope.launch { Toast.makeText(ctx, vm.rescheduleIncomplete(), Toast.LENGTH_LONG).show() }
            }, icon = Icons.Rounded.Refresh, filled = false, color = LC.Coral, small = true)
        }

        if (usage.hasAccess && usage.todayDistraction > 0) OpportunityCard(usage, skills)

        Title("More")
        Flow {
            Pill("Goals", false, { go("goals") })
            Pill("Habits", false, { go("habits") })
            Pill("Reports", false, { go("reports") })
            Pill("Appearance", false, { go("appearance") })
            Pill("Privacy & data", false, { go("settings") })
        }
    }

    if (orbOpen) OrbSheet(vm, onDismiss = { orbOpen = false }, go = { orbOpen = false; go(it) })
    edit?.let { g -> GoalDialog(g, { edit = null }) { vm.saveGoal(it); edit = null } }
    remove?.let { g ->
        GDialog("Remove target?", { remove = null }, "Remove", { vm.deleteGoal(g); remove = null }) { Text("\"${g.name}\" and its countdown will be deleted.") }
    }
}

@Composable
fun CountdownCard(g: Goal, onEdit: () -> Unit, onRemove: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(g.id) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    val left = (g.targetAt - now).coerceAtLeast(0) / 1000
    val parts = listOf(left / 86400 to "days", left % 86400 / 3600 to "hours", left % 3600 / 60 to "min", left % 60 to "sec")
    Glass(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(g.name, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1)
                Sub(if (g.targetAt < now) "Target time reached" else "Time remaining", size = 12)
            }
            IconBtn(Icons.Rounded.Edit, "Edit target", onEdit); IconBtn(Icons.Rounded.Close, "Remove target", onRemove)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            parts.forEach { (v, u) ->
                Glass(Modifier.weight(1f), corner = 18.dp, pad = 10.dp) {
                    Text("%02d".format(v), Modifier.fillMaxWidth(), fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Sub(u, Modifier.fillMaxWidth(), 11)
                }
            }
        }
        Spacer(Modifier.height(8.dp)); Bar(g.percent() / 100f, LC.Mint); Sub("${g.percent()}% complete", size = 11)
    }
}

/** Glowing pink-white orb. Breathing is a single cheap transition; ripples only run on touch. */
@Composable
fun AiOrb(onClick: () -> Unit) {
    val l = LocalLife.current
    val t = rememberInfiniteTransition(label = "orb")
    val breathe by t.animateFloat(0.95f, 1.05f, infiniteRepeatable(tween(3200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b")
    val ripple = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(130.dp).pointerInput(Unit) {
            detectTapGestures { scope.launch { ripple.snapTo(0.01f); ripple.animateTo(1f, tween(700)); ripple.snapTo(0f) }; onClick() }
        }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().scale(breathe)) {
                val c = center; val r = size.minDimension / 2
                drawCircle(Brush.radialGradient(listOf(l.accent.copy(alpha = 0.40f), Color.Transparent), c, r), r)
                drawCircle(Brush.radialGradient(listOf(Color.White, l.accent.copy(alpha = 0.85f), l.accent.copy(alpha = 0.35f)), Offset(c.x - r * 0.12f, c.y - r * 0.15f), r * 0.55f), r * 0.5f, c)
                if (ripple.value > 0f) drawCircle(l.accent.copy(alpha = 0.5f * (1 - ripple.value)), r * (0.5f + 0.5f * ripple.value), c, style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx()))
            }
        }
        Sub("Ask LIFE OS · on-device planner", size = 12)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrbSheet(vm: AppVM, onDismiss: () -> Unit, go: (String) -> Unit) {
    val l = LocalLife.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var reply by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun ask(q: String) { if (q.isBlank() || busy) return; busy = true; reply = null
        scope.launch { reply = vm.orb(q); busy = false } }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = if (l.dark) Color(0xFF1E1E26) else Color(0xFFFFF7FA)) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Title("Ask LIFE OS")
            Sub("Answers come from rules and your own data on this phone. No cloud AI is used.", size = 12)
            Flow {
                listOf("Make my timetable", "Analyse my phone usage", "Show my wasted time", "Suggest skills to improve", "Reschedule my incomplete tasks")
                    .forEach { c -> Pill(c, false, { text = c; ask(c) }) }
            }
            Field(text, { text = it }, "Type a command, e.g. I have 2 hours in the evening…", minLines = 2, singleLine = false)
            GButton(if (busy) "Thinking…" else "Ask", { ask(text) }, Modifier.fillMaxWidth())
            reply?.let {
                Glass(Modifier.fillMaxWidth(), tint = l.accent) { Text(it) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GButton("Open Timetable", { go("timetable") }, filled = false, small = true)
                    GButton("Open Analytics", { go("analytics") }, filled = false, small = true)
                }
            }
        }
    }
}
