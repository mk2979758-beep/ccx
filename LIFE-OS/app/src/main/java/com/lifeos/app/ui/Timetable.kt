package com.lifeos.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.lifeos.app.AppVM
import com.lifeos.app.core.*
import com.lifeos.app.data.TaskItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

private val ROW_H = 84.dp

@Composable
fun TimetableScreen(vm: AppVM) {
    val l = LocalLife.current
    val tasks by vm.tasks.collectAsState(); val date by vm.date.collectAsState(); val skills by vm.skills.collectAsState()
    val scope = rememberCoroutineScope(); val ctx = LocalContext.current
    var now by remember { mutableIntStateOf(nowMin()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = nowMin() } }
    var planOpen by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf<TaskItem?>(null) }
    var msg by remember { mutableStateOf<String?>(null) }
    val isToday = date == today()
    val real = tasks.filter { !it.isBreak }
    val planned = real.sumOf { it.durationMin }; val done = real.filter { it.status == "DONE" }.sumOf { it.durationMin }
    val skillName = remember(skills) { skills.associate { it.id to it.name } }
    val rowPx = with(LocalDensity.current) { ROW_H.toPx() }

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 130.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Timetable", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 26.sp)
                    IconBtn(Icons.Rounded.ChevronLeft, "Previous day", { vm.shiftDate(-1) })
                    Text(if (isToday) "Today" else LocalDate.parse(date).let { "${it.dayOfMonth} ${it.month.name.take(3)}" }, fontWeight = FontWeight.SemiBold)
                    IconBtn(Icons.Rounded.ChevronRight, "Next day", { vm.shiftDate(1) })
                }
                Glass(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${fmtDur(done)} of ${fmtDur(planned)} done", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                        Text(if (planned > 0) "${done * 100 / planned}%" else "–", color = l.accent, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(8.dp)); Bar(if (planned > 0) done / planned.toFloat() else 0f, LC.Mint)
                    Spacer(Modifier.height(8.dp))
                    Sub("Planned by an on-device scheduling engine (rules + your history). No cloud AI is involved. Long-press a card, then drag to reorder.", size = 11)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GButton("Plan my day", { planOpen = true }, icon = Icons.Rounded.AutoAwesome, small = true)
                    GButton("Add", { edit = TaskItem(date = date, title = "", startMin = if (isToday) ceil5(now + 5) else 9 * 60, durationMin = 30) }, icon = Icons.Rounded.Add, filled = false, small = true)
                    GButton("Reschedule", { scope.launch { msg = vm.rescheduleIncomplete() } }, icon = Icons.Rounded.Refresh, filled = false, color = LC.Coral, small = true)
                }
                msg?.let { Glass(Modifier.fillMaxWidth(), tint = l.accent, onClick = { msg = null }) { Text(it, fontSize = 13.sp) } }
                if (tasks.isEmpty()) Glass(Modifier.fillMaxWidth()) { Sub("Nothing scheduled. Tap “Plan my day” and describe your free time, e.g. “I have 2 hours in the morning and 3 in the evening. I want to improve English, Python and Mathematics.”") }
                Spacer(Modifier.height(6.dp))
            }
        }
        itemsIndexed(tasks, key = { _, t -> t.id }) { idx, t ->
            TaskRow(t, idx, tasks.size, isToday, now, t.skillId?.let { skillName[it] }, rowPx,
                onMove = { a, b -> vm.move(a, b) }, onToggle = { vm.toggleDone(t) }, onEdit = { edit = t })
        }
    }

    if (planOpen) PlanDialog(onDismiss = { planOpen = false }) { text, tasksText, block, brk ->
        planOpen = false; scope.launch { msg = vm.generatePlan(text, tasksText, block, brk) }
    }
    edit?.let { t -> TaskDialog(t, skills.map { it.id to it.name }, { edit = null }, { vm.deleteTask(it); edit = null }) { vm.saveTask(it); edit = null } }
}

@Composable
private fun TaskRow(t: TaskItem, idx: Int, count: Int, isToday: Boolean, now: Int, skill: String?, rowPx: Float,
                    onMove: (Int, Int) -> Unit, onToggle: () -> Unit, onEdit: () -> Unit) {
    val l = LocalLife.current
    val off = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var dragging by remember { mutableStateOf(false) }
    var pending by remember { mutableIntStateOf(0) }
    // After the list reorders, keep the card under the finger then spring it into its slot.
    LaunchedEffect(idx) { if (pending != 0) { off.snapTo(off.value - pending * rowPx); pending = 0; off.animateTo(0f, spring(0.7f, 300f)) } }

    val end = t.startMin + t.durationMin
    val active = isToday && t.status == "TODO" && now in t.startMin until end
    val overdue = isToday && t.status == "TODO" && now >= end
    val color = when { t.status == "DONE" -> LC.Mint; t.status == "MISSED" || overdue -> LC.Red; active -> l.accent; else -> l.sub }
    val label = when { t.status == "DONE" -> "Completed"; t.status == "MISSED" -> "Missed"; overdue -> "Overdue"; active -> "Active now"; else -> "Upcoming" }

    Row(Modifier.fillMaxWidth().height(ROW_H).zIndex(if (dragging) 1f else 0f)
        .graphicsLayer { translationY = off.value; scaleX = if (dragging) 1.03f else 1f; scaleY = if (dragging) 1.03f else 1f }) {
        Column(Modifier.width(48.dp).padding(top = 14.dp)) { Text(fmtTime(t.startMin), fontWeight = FontWeight.SemiBold, fontSize = 13.sp); Sub(fmtTime(end), size = 11) }
        Canvas(Modifier.width(20.dp).fillMaxHeight()) {
            drawLine(color.copy(alpha = 0.35f), Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 3.dp.toPx())
            drawCircle(color, if (active) 7.dp.toPx() else 5.dp.toPx(), Offset(size.width / 2, 28.dp.toPx()))
        }
        Glass(Modifier.weight(1f).fillMaxHeight().padding(vertical = 4.dp)
            .pointerInput(t.id, idx) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { dragging = true },
                    onDragEnd = {
                        val to = (idx + (off.value / rowPx).roundToInt()).coerceIn(0, count - 1)
                        dragging = false
                        if (to != idx) { pending = to - idx; onMove(idx, to) } else scope.launch { off.animateTo(0f, spring(0.7f, 300f)) }
                    },
                    onDragCancel = { dragging = false; scope.launch { off.animateTo(0f) } },
                    onDrag = { c, d -> c.consume(); scope.launch { off.snapTo(off.value + d.y) } }
                )
            },
            tint = if (t.isBreak) null else color, pad = 10.dp, corner = 20.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp)
                    Sub("${fmtDur(t.durationMin)}${skill?.let { " · $it" } ?: ""} · $label", size = 11)
                }
                if (!t.isBreak) IconBtn(if (t.status == "DONE") Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, "Toggle done", onToggle, tint = if (t.status == "DONE") LC.Mint else l.sub)
                IconBtn(Icons.Rounded.Edit, "Edit", onEdit)
            }
            if (active) { Spacer(Modifier.height(2.dp)); Bar((now - t.startMin) / t.durationMin.toFloat(), l.accent, h = 5.dp) }
        }
    }
}

@Composable
private fun PlanDialog(onDismiss: () -> Unit, onGo: (String, String, Int, Int) -> Unit) {
    var text by remember { mutableStateOf("") }; var tasks by remember { mutableStateOf("") }
    var block by remember { mutableIntStateOf(45) }; var brk by remember { mutableIntStateOf(10) }
    GDialog("Plan my day", onDismiss, "Generate", { if (text.isNotBlank()) onGo(text, tasks, block, brk) }) {
        Sub("On-device engine. It reads your free time and subjects, then arranges blocks and breaks. This replaces unfinished blocks for the selected day; completed ones are kept.", size = 12)
        Field(text, { text = it }, "Your day (free time + what to improve)", singleLine = false, minLines = 3)
        Field(tasks, { tasks = it }, "Important tasks, one per line (optional)", singleLine = false, minLines = 2)
        Sub("e.g. “Finish report 45 min high by 2026-12-09”", size = 11)
        Sub("Study block length"); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(25, 45, 60).forEach { Pill("$it min", block == it, { block = it }) } }
        Sub("Break length"); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(5, 10, 15).forEach { Pill("$it min", brk == it, { brk = it }) } }
    }
}

@Composable
private fun TaskDialog(t: TaskItem, skills: List<Pair<Long, String>>, onDismiss: () -> Unit, onDelete: (TaskItem) -> Unit, onSave: (TaskItem) -> Unit) {
    val ctx = LocalContext.current
    var title by remember { mutableStateOf(t.title) }; var start by remember { mutableIntStateOf(t.startMin) }
    var dur by remember { mutableStateOf(t.durationMin.toString()) }; var prio by remember { mutableIntStateOf(t.priority) }
    var skill by remember { mutableStateOf(t.skillId) }
    GDialog(if (t.id == 0L) "Add block" else "Edit block", onDismiss, onConfirm = {
        val d = dur.toIntOrNull()?.coerceIn(5, 600)
        if (title.isNotBlank() && d != null) onSave(t.copy(title = title.trim(), startMin = start, durationMin = d, priority = prio, skillId = skill))
    }) {
        Field(title, { title = it }, "Title")
        GButton("Starts ${fmtTime(start)}", { pickTime(ctx, start) { start = it } }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Schedule, filled = false)
        Field(dur, { dur = it.filter(Char::isDigit) }, "Duration (minutes)", number = true)
        Sub("Priority"); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(1 to "Low", 2 to "Medium", 3 to "High").forEach { (v, n) -> Pill(n, prio == v, { prio = v }) } }
        Sub("Skill (progress is logged when you tick it done)")
        Flow { Pill("None", skill == null, { skill = null }); skills.forEach { (id, n) -> Pill(n, skill == id, { skill = id }) } }
        if (t.id != 0L) GButton("Delete block", { onDelete(t) }, Modifier.fillMaxWidth(), filled = false, color = LC.Red)
    }
}
