package com.lifeos.app.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeos.app.AppVM
import com.lifeos.app.Report
import com.lifeos.app.core.*
import java.time.LocalDate

private fun reportText(r: Report, name: String): String = buildString {
    appendLine("LIFE OS report: $name (last ${r.days} day(s))")
    appendLine("Timetable: ${r.tasksDone}/${r.tasksTotal} blocks done, ${fmtDur(r.doneMin)} of ${fmtDur(r.plannedMin)} planned")
    appendLine("Focus: ${r.focusSessions} session(s), ${fmtDur(r.focusMin)}")
    appendLine("Goals: ${r.goalsDone} completed, ${r.goalsActive} active")
    appendLine("Skill practice:"); r.practice.forEach { appendLine("  ${it.first}: ${fmtDur(it.second)}") }
    appendLine("Phone usage per day:"); r.usage.forEach { appendLine("  ${it.date}: total ${fmtMs(it.totalMs)}, productive ${fmtMs(it.productiveMs)}, distraction ${fmtMs(it.distractionMs)}") }
}

@Composable
fun ReportsScreen(vm: AppVM, back: () -> Unit) {
    val ctx = LocalContext.current; val l = LocalLife.current
    var tab by remember { mutableStateOf("Daily") }
    val days = when (tab) { "Daily" -> 1; "Weekly" -> 7; else -> 30 }
    val r by remember(days) { vm.report(days) }.collectAsState(null)
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val rep = r
        if (uri != null && rep != null) runCatching { ctx.contentResolver.openOutputStream(uri)?.use { it.write(reportText(rep, tab).toByteArray()) } }
            .also { Toast.makeText(ctx, if (it.isSuccess) "Report exported" else "Export failed", Toast.LENGTH_SHORT).show() }
    }
    Page("Reports", back, actions = { IconBtn(Icons.Rounded.Share, "Export report", { save.launch("lifeos-report-${LocalDate.now()}.txt") }) }) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("Daily", "Weekly", "Monthly").forEach { Pill(it, tab == it, { tab = it }) } }
        val rep = r ?: run { Glass(Modifier.fillMaxWidth()) { Sub("Loading…") }; return@Page }
        Glass(Modifier.fillMaxWidth()) {
            Title("Productivity"); Spacer(Modifier.height(8.dp))
            Text("${rep.tasksDone} of ${rep.tasksTotal} timetable blocks done", fontWeight = FontWeight.SemiBold)
            Bar(if (rep.tasksTotal > 0) rep.tasksDone / rep.tasksTotal.toFloat() else 0f, LC.Mint)
            Sub("${fmtDur(rep.doneMin)} of ${fmtDur(rep.plannedMin)} planned", size = 12)
        }
        Glass(Modifier.fillMaxWidth()) {
            Title("Focus sessions"); Spacer(Modifier.height(4.dp))
            Text("${rep.focusSessions} sessions · ${fmtDur(rep.focusMin)}", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Glass(Modifier.fillMaxWidth()) {
            Title("Goals"); Sub("${rep.goalsDone} completed · ${rep.goalsActive} active")
        }
        Glass(Modifier.fillMaxWidth()) {
            Title("Skill development"); Spacer(Modifier.height(6.dp))
            if (rep.practice.isEmpty()) Sub("No practice logged in this period.")
            val mx = (rep.practice.maxOfOrNull { it.second } ?: 1).toFloat()
            rep.practice.forEach { (n, m) -> Row { Text(n, Modifier.weight(1f)); Text(fmtDur(m), fontSize = 13.sp) }; Bar(m / mx, l.accent, Modifier.padding(bottom = 8.dp)) }
        }
        Glass(Modifier.fillMaxWidth()) {
            Title(if (days == 1) "Time distribution" else "Distraction trend"); Spacer(Modifier.height(8.dp))
            val u = rep.usage
            if (u.isEmpty() || u.all { it.totalMs == 0L }) Sub("No phone-usage data yet. Grant Usage Access in Analytics.")
            else if (days == 1) {
                val d = u.last()
                Row(Modifier.fillMaxWidth().height(12.dp)) {
                    val o = (d.totalMs - d.productiveMs - d.distractionMs).coerceAtLeast(0)
                    if (d.productiveMs > 0) Box(Modifier.weight(d.productiveMs.toFloat()).fillMaxHeight().background0(LC.Mint))
                    if (o > 0) Box(Modifier.weight(o.toFloat()).fillMaxHeight().background0(l.accent.copy(alpha = 0.45f)))
                    if (d.distractionMs > 0) Box(Modifier.weight(d.distractionMs.toFloat()).fillMaxHeight().background0(LC.Red))
                }
                Sub("Productive ${fmtMs(d.productiveMs)} · Distraction ${fmtMs(d.distractionMs)} · Total ${fmtMs(d.totalMs)}", size = 12)
            } else {
                StackBars(u.map { listOf(it.distractionMs / 3.6e6f) }, listOf(LC.Red),
                    u.mapIndexed { i, d -> if (days == 7) LocalDate.parse(d.date).dayOfWeek.name.take(1) else if (i % 5 == 0) LocalDate.parse(d.date).dayOfMonth.toString() else "" })
                Sub("Hours per day on distraction apps", size = 11)
            }
        }
    }
}

private fun Modifier.background0(c: androidx.compose.ui.graphics.Color): Modifier = this.background(c)
