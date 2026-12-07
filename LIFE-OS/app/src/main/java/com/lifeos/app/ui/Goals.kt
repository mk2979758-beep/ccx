package com.lifeos.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeos.app.AppVM
import com.lifeos.app.core.fmtDur
import com.lifeos.app.data.*
import java.text.DateFormat
import java.util.Date

@Composable
fun GoalsScreen(vm: AppVM, back: () -> Unit) {
    val goals by vm.goals.collectAsState()
    var tab by remember { mutableStateOf("ACTIVE") }
    var editing by remember { mutableStateOf<Goal?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Goal?>(null) }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    val shown = goals.filter { if (tab == "DONE") it.status == "DONE" else it.status == tab }

    Page("Goals", back, actions = { IconBtn(Icons.Rounded.Add, "New goal", { creating = true }) }) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Active", tab == "ACTIVE", { tab = "ACTIVE" }); Pill("Paused", tab == "PAUSED", { tab = "PAUSED" }); Pill("Completed", tab == "DONE", { tab = "DONE" })
        }
        if (shown.isEmpty()) Glass(Modifier.fillMaxWidth()) { Sub(if (tab == "DONE") "No completed goals yet." else "No goals here. Tap + to create one with a date and exact time.") }
        shown.forEach { g ->
            Glass(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(g.name, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Sub(fmt.format(Date(g.targetAt)), size = 12)
                    }
                    Pill(listOf("", "Low", "Medium", "High")[g.priority.coerceIn(1, 3)], true, {}, color = when (g.priority) { 3 -> LC.Red; 1 -> LC.Mint; else -> LC.Coral })
                }
                if (g.description.isNotBlank()) { Spacer(Modifier.height(4.dp)); Sub(g.description) }
                Spacer(Modifier.height(8.dp)); Bar(g.percent() / 100f, LC.Mint); Sub("${g.percent()}% complete" + if (g.reminderMin > 0) " · reminder ${fmtDur(g.reminderMin)} before" else "", size = 11)
                g.items().forEachIndexed { i, (done, text) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(done, { vm.saveGoal(g.withToggled(i)) }, colors = CheckboxDefaults.colors(checkedColor = LC.Mint))
                        Text(text, color = if (done) LocalLife.current.sub else LocalLife.current.text)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GButton("Edit", { editing = g }, filled = false, small = true)
                    when (g.status) {
                        "ACTIVE" -> { GButton("Pause", { vm.setGoalStatus(g, "PAUSED") }, filled = false, small = true, color = LC.Coral); GButton("Done", { vm.setGoalStatus(g, "DONE") }, small = true, color = LC.Mint) }
                        "PAUSED" -> GButton("Resume", { vm.setGoalStatus(g, "ACTIVE") }, small = true)
                        else -> GButton("Reopen", { vm.setGoalStatus(g, "ACTIVE") }, filled = false, small = true)
                    }
                    GButton("Delete", { deleting = g }, filled = false, small = true, color = LC.Red)
                }
            }
        }
    }
    if (creating) GoalDialog(null, { creating = false }) { vm.saveGoal(it); creating = false }
    editing?.let { g -> GoalDialog(g, { editing = null }) { vm.saveGoal(it); editing = null } }
    deleting?.let { g -> GDialog("Delete goal?", { deleting = null }, "Delete", { vm.deleteGoal(g); deleting = null }) { Text("\"${g.name}\" will be removed permanently.") } }
}

@Composable
fun GoalDialog(initial: Goal?, onDismiss: () -> Unit, onSave: (Goal) -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var desc by remember { mutableStateOf(initial?.description ?: "") }
    var at by remember { mutableLongStateOf(initial?.targetAt ?: (System.currentTimeMillis() + 7 * 86400_000L)) }
    var prio by remember { mutableIntStateOf(initial?.priority ?: 2) }
    var rem by remember { mutableIntStateOf(initial?.reminderMin ?: 0) }
    var ms by remember { mutableStateOf((initial?.milestones ?: "")) }
    var prog by remember { mutableFloatStateOf((initial?.progress ?: 0).toFloat()) }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    GDialog(if (initial == null) "New goal" else "Edit goal", onDismiss, onConfirm = {
        if (name.isNotBlank()) onSave((initial ?: Goal(name = "", targetAt = at)).copy(name = name.trim(), description = desc.trim(), targetAt = at,
            priority = prio, reminderMin = rem, milestones = ms.trim(), progress = prog.toInt()))
    }) {
        Field(name, { name = it }, "Goal name")
        Field(desc, { desc = it }, "Description (optional)", singleLine = false, minLines = 2)
        GButton(fmt.format(Date(at)), { pickDateTime(ctx, at) { at = it } }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Event, filled = false)
        Sub("Priority"); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(1 to "Low", 2 to "Medium", 3 to "High").forEach { (v, t) -> Pill(t, prio == v, { prio = v }) } }
        Sub("Reminder before the target"); Flow { listOf(0 to "None", 10 to "10 min", 60 to "1 hr", 1440 to "1 day").forEach { (v, t) -> Pill(t, rem == v, { rem = v }) } }
        Field(ms, { ms = it }, "Milestones (one per line)", singleLine = false, minLines = 3)
        if (ms.isBlank()) { Sub("Progress: ${prog.toInt()}%"); Slider(prog, { prog = it }, valueRange = 0f..100f) }
    }
}
