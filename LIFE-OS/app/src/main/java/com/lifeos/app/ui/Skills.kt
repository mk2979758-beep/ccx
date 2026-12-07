package com.lifeos.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeos.app.AppVM
import com.lifeos.app.core.fmtDur
import com.lifeos.app.data.Skill
import java.time.LocalDate
import kotlin.math.sqrt

/** Level n needs 20 * n^2 total minutes of logged practice: 20, 80, 180, 320 … */
private fun level(total: Int) = sqrt(total / 20.0).toInt()
private fun needed(level: Int) = 20 * level * level

@Composable
fun SkillsScreen(vm: AppVM) {
    val l = LocalLife.current
    val skills by vm.skills.collectAsState(); val totals by vm.totals.collectAsState(); val practice by vm.practice.collectAsState()
    val tot = totals.associate { it.skillId to it.minutes }
    var open by remember { mutableStateOf<Long?>(null) }
    var log by remember { mutableStateOf<Skill?>(null) }; var edit by remember { mutableStateOf<Skill?>(null) }; var add by remember { mutableStateOf(false) }
    val today = LocalDate.now().toString()

    Page("Skill Tree", actions = { IconBtn(Icons.Rounded.Add, "Add skill", { add = true }) }, bottomPad = 110.dp) {
        Sub("Level up by logging real practice. Progress only counts time you record; nothing is added automatically unless you finish a linked focus session or tick a timetable block.", size = 12)
        skills.forEachIndexed { i, s ->
            val total = tot[s.id] ?: 0; val lv = level(total)
            val next = needed(lv + 1); val prev = needed(lv)
            val todayMin = practice.filter { it.skillId == s.id && it.date == today }.sumOf { it.minutes }
            Row {
                Canvas(Modifier.width(28.dp).height(if (open == s.id) 260.dp else 150.dp)) {
                    val x = size.width / 2
                    if (i > 0) drawLine(l.accent.copy(alpha = 0.4f), Offset(x, 0f), Offset(x, 22.dp.toPx()), 3.dp.toPx())
                    if (i < skills.lastIndex) drawLine(l.accent.copy(alpha = 0.4f), Offset(x, 22.dp.toPx()), Offset(x, size.height), 3.dp.toPx())
                    drawCircle(l.accent, 10.dp.toPx(), Offset(x, 22.dp.toPx()))
                }
                Glass(Modifier.weight(1f).padding(bottom = 10.dp), onClick = { open = if (open == s.id) null else s.id }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(s.name, Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text("Lv $lv", color = l.accent, fontWeight = FontWeight.Bold)
                    }
                    Sub("${fmtDur(total)} total" + if (s.targetHours > 0) " of ${s.targetHours} hr target" else "", size = 12)
                    Spacer(Modifier.height(6.dp)); Bar((total - prev) / (next - prev).toFloat(), l.accent, h = 6.dp)
                    Sub("${next - total} min to level ${lv + 1}", size = 11)
                    Spacer(Modifier.height(6.dp))
                    Row { Text("Today", Modifier.weight(1f), fontSize = 13.sp); Text("$todayMin / ${s.dailyMin} min", fontSize = 13.sp, color = if (todayMin >= s.dailyMin) LC.Mint else l.sub, fontWeight = FontWeight.SemiBold) }
                    Bar(todayMin / s.dailyMin.coerceAtLeast(1).toFloat(), LC.Mint, h = 6.dp)
                    if (open == s.id) {
                        Spacer(Modifier.height(10.dp)); Sub("Last 7 days (minutes)", size = 11)
                        val days = (6 downTo 0).map { LocalDate.now().minusDays(it.toLong()) }
                        StackBars(days.map { d -> listOf(practice.filter { it.skillId == s.id && it.date == d.toString() }.sumOf { it.minutes }.toFloat()) }, listOf(l.accent),
                            days.map { it.dayOfWeek.name.take(1) }, Modifier.fillMaxWidth().height(70.dp))
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            GButton("Log practice", { log = s }, small = true); GButton("Targets", { edit = s }, filled = false, small = true)
                        }
                        val recent = practice.filter { it.skillId == s.id }.take(3)
                        recent.forEach { Sub("${it.date} · ${it.minutes} min · ${it.note}", size = 11) }
                    }
                }
            }
        }
    }
    log?.let { s -> LogDialog(s, { log = null }) { m, n -> vm.logPractice(s.id, m, n); log = null } }
    edit?.let { s -> SkillDialog(s, { edit = null }, { vm.deleteSkill(s); edit = null }) { vm.updateSkill(it); edit = null } }
    if (add) SkillDialog(null, { add = false }, {}) { vm.addSkill(it.name, it.dailyMin, it.targetHours); add = false }
}

@Composable
private fun LogDialog(s: Skill, onDismiss: () -> Unit, onSave: (Int, String) -> Unit) {
    var m by remember { mutableStateOf("30") }; var n by remember { mutableStateOf("") }
    GDialog("Log practice · ${s.name}", onDismiss, onConfirm = { m.toIntOrNull()?.takeIf { it in 1..600 }?.let { onSave(it, n) } }) {
        Field(m, { m = it.filter(Char::isDigit) }, "Minutes practised", number = true); Field(n, { n = it }, "Note (optional)")
    }
}

@Composable
private fun SkillDialog(s: Skill?, onDismiss: () -> Unit, onDelete: () -> Unit, onSave: (Skill) -> Unit) {
    var name by remember { mutableStateOf(s?.name ?: "") }; var daily by remember { mutableStateOf((s?.dailyMin ?: 30).toString()) }
    var hours by remember { mutableStateOf((s?.targetHours ?: 0).toString()) }
    GDialog(if (s == null) "New skill" else "Skill targets", onDismiss, onConfirm = {
        if (name.isNotBlank()) onSave((s ?: Skill(name = "")).copy(name = name.trim(), dailyMin = daily.toIntOrNull()?.coerceIn(5, 600) ?: 30, targetHours = hours.toIntOrNull() ?: 0))
    }) {
        Field(name, { name = it }, "Skill name"); Field(daily, { daily = it.filter(Char::isDigit) }, "Daily goal (minutes)", number = true)
        Field(hours, { hours = it.filter(Char::isDigit) }, "Total target (hours, 0 = none)", number = true)
        if (s != null && !s.builtIn) GButton("Delete skill and its history", onDelete, Modifier.fillMaxWidth(), filled = false, color = LC.Red)
    }
}
