package com.lifeos.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lifeos.app.AppVM
import com.lifeos.app.data.Habit
import java.time.LocalDate

@Composable
fun HabitsScreen(vm: AppVM, back: () -> Unit) {
    val l = LocalLife.current
    val habits by vm.habits.collectAsState(); val logs by vm.habitLogs.collectAsState()
    var add by remember { mutableStateOf(false) }; var del by remember { mutableStateOf<Habit?>(null) }
    val done = logs.groupBy { it.habitId }.mapValues { e -> e.value.map { it.date }.toSet() }
    val today = LocalDate.now()
    val slots = listOf("Morning", "Afternoon", "Evening", "Anytime")

    Page("Habits & Routine", back, actions = { IconBtn(Icons.Rounded.Add, "New habit", { add = true }) }) {
        if (habits.isEmpty()) Glass(Modifier.fillMaxWidth()) { Sub("No habits yet. Add one and assign it to a part of your day to build a routine.") }
        else {
            val all = habits.size; val ok = habits.count { today.toString() in (done[it.id] ?: emptySet()) }
            Glass(Modifier.fillMaxWidth()) { Text("Today: $ok of $all done", fontWeight = FontWeight.Bold); Spacer(Modifier.height(6.dp)); Bar(ok / all.toFloat(), LC.Mint) }
        }
        slots.forEach { slot ->
            val list = habits.filter { it.slot == slot }
            if (list.isNotEmpty()) {
                Title(slot)
                list.forEach { h ->
                    val set = done[h.id] ?: emptySet()
                    val isDone = today.toString() in set
                    var streak = 0; var d = if (isDone) today else today.minusDays(1)
                    while (d.toString() in set) { streak++; d = d.minusDays(1) }
                    Glass(Modifier.fillMaxWidth(), tint = if (isDone) LC.Mint else null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconBtn(if (isDone) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, "Toggle", { vm.toggleHabit(h, today.toString(), isDone) }, tint = if (isDone) LC.Mint else l.sub)
                            Column(Modifier.weight(1f)) { Text(h.name, fontWeight = FontWeight.SemiBold); Sub(if (streak > 0) "$streak-day streak" else "No streak yet", size = 11) }
                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                (6 downTo 0).forEach { i ->
                                    val on = today.minusDays(i.toLong()).toString() in set
                                    Box(Modifier.size(9.dp).background0(if (on) LC.Mint else l.sub.copy(alpha = 0.25f)))
                                }
                            }
                            IconBtn(Icons.Rounded.Delete, "Delete habit", { del = h }, tint = l.sub)
                        }
                    }
                }
            }
        }
    }
    if (add) {
        var name by remember { mutableStateOf("") }; var slot by remember { mutableStateOf("Anytime") }
        GDialog("New habit", { add = false }, onConfirm = { if (name.isNotBlank()) { vm.addHabit(name, slot); add = false } }) {
            Field(name, { name = it }, "Habit (e.g. Drink water, Review notes)")
            Flow { slots.forEach { Pill(it, slot == it, { slot = it }) } }
        }
    }
    del?.let { h -> GDialog("Delete habit?", { del = null }, "Delete", { vm.deleteHabit(h); del = null }) { Text("\"${h.name}\" and its history will be removed.") } }
}

private fun Modifier.background0(c: androidx.compose.ui.graphics.Color): Modifier =
    this.then(Modifier.background(c, androidx.compose.foundation.shape.CircleShape))
