package com.lifeos.app.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeos.app.AppVM
import com.lifeos.app.core.*
import com.lifeos.app.data.Skill
import java.time.LocalDate

@Composable
fun AnalyticsScreen(vm: AppVM) {
    val ctx = LocalContext.current; val l = LocalLife.current
    val u by vm.usage.collectAsState(); val skills by vm.skills.collectAsState()
    var range by remember { mutableStateOf("Today") }
    Page("Analytics", bottomPad = 110.dp) {
        if (!u.hasAccess) {
            Glass(Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Lock, null, tint = l.accent, modifier = Modifier.size(32.dp))
                Spacer(Modifier.height(8.dp)); Title("Usage Access needed")
                Spacer(Modifier.height(6.dp))
                Text("To show real phone-usage numbers, Android requires you to grant “Usage access” to LIFE OS in system settings. " +
                    "LIFE OS reads only how long each app was in the foreground. Nothing is uploaded; it stays on this phone. " +
                    "Until you allow it, no usage numbers are shown. We never display made-up data.", fontSize = 14.sp)
                Spacer(Modifier.height(12.dp))
                GButton("Open Usage Access settings", { ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }, Modifier.fillMaxWidth())
            }
            return@Page
        }
        if (!u.loaded || u.days.isEmpty()) { Glass(Modifier.fillMaxWidth()) { Sub("Loading usage…") }; return@Page }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("Today", "Week", "Month").forEach { Pill(it, range == it, { range = it }) } }
        val n = when (range) { "Today" -> 1; "Week" -> 7; else -> 30 }
        val apps = when (range) { "Today" -> u.todayApps; "Week" -> u.weekApps; else -> u.monthApps }
        val days = u.days.takeLast(n)
        val total = apps.sumOf { it.ms }
        val prod = apps.filter { it.group == Group.PRODUCTIVE }.sumOf { it.ms }
        val dist = apps.filter { it.group == Group.DISTRACTION }.sumOf { it.ms }
        val other = total - prod - dist

        Glass(Modifier.fillMaxWidth()) {
            Sub("Total phone usage · $range")
            Text(fmtMs(total), fontSize = 34.sp, fontWeight = FontWeight.Bold)
            if (n > 1) Sub("Average ${fmtMs(total / n)} per day", size = 12)
            Spacer(Modifier.height(10.dp))
            if (total > 0) {
                Row(Modifier.fillMaxWidth().height(10.dp)) {
                    if (prod > 0) Box(Modifier.weight(prod.toFloat()).fillMaxHeight().background(LC.Mint))
                    if (other > 0) Box(Modifier.weight(other.toFloat()).fillMaxHeight().background(l.accent.copy(alpha = 0.45f)))
                    if (dist > 0) Box(Modifier.weight(dist.toFloat()).fillMaxHeight().background(LC.Red))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Productive ${fmtMs(prod)}", color = LC.Mint, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("Entertainment ${fmtMs(dist)}", color = LC.Red, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Glass(Modifier.fillMaxWidth()) {
            Title(if (n == 1) "Time of day" else "Daily usage")
            Spacer(Modifier.height(10.dp))
            if (n == 1) StackBars(u.hourly.map { listOf(it / 60000f) }, listOf(l.accent), (0..23).map { if (it % 6 == 0) "$it" else "" })
            else StackBars(days.map { listOf(it.productiveMs / 3.6e6f, (it.totalMs - it.productiveMs - it.distractionMs) / 3.6e6f, it.distractionMs / 3.6e6f) },
                listOf(LC.Mint, l.accent.copy(alpha = 0.45f), LC.Red),
                days.mapIndexed { i, d -> if (n == 7) LocalDate.parse(d.date).dayOfWeek.name.take(1) else if (i % 5 == 0) LocalDate.parse(d.date).dayOfMonth.toString() else "" })
            if (n > 1) Sub("Hours per day · green productive, red distraction", size = 11)
        }

        if (dist > 0) OpportunityCard(u, skills, apps)

        Glass(Modifier.fillMaxWidth()) {
            Title("Categories")
            Spacer(Modifier.height(8.dp))
            apps.groupBy { it.category }.map { it.key to it.value }.sortedByDescending { e -> e.second.sumOf { it.ms } }.forEach { (cat, list) ->
                val ms = list.sumOf { it.ms }; val c = when (list.first().group) { Group.PRODUCTIVE -> LC.Mint; Group.DISTRACTION -> LC.Red; else -> l.accent }
                Row { Text(cat, Modifier.weight(1f), fontSize = 14.sp); Text("${fmtMs(ms)} · ${if (total > 0) ms * 100 / total else 0}%", fontSize = 13.sp) }
                Bar(if (total > 0) ms / total.toFloat() else 0f, c, Modifier.padding(bottom = 8.dp))
            }
        }

        Glass(Modifier.fillMaxWidth()) {
            Title("Most-used apps")
            Spacer(Modifier.height(8.dp))
            val top = apps.take(8); val mx = (top.firstOrNull()?.ms ?: 1L).toFloat()
            if (top.isEmpty()) Sub("No app usage recorded for this period.")
            top.forEach { a ->
                val c = when (a.group) { Group.PRODUCTIVE -> LC.Mint; Group.DISTRACTION -> LC.Red; else -> l.accent }
                Row { Text(a.label, Modifier.weight(1f), fontSize = 14.sp, maxLines = 1); Text(fmtMs(a.ms), fontSize = 13.sp) }
                Bar(a.ms / mx, c, Modifier.padding(bottom = 8.dp))
            }
        }

        Glass(Modifier.fillMaxWidth()) {
            Title("Usage history")
            Spacer(Modifier.height(6.dp))
            u.days.filter { it.totalMs > 0 }.takeLast(10).reversed().forEach { d ->
                val dt = LocalDate.parse(d.date)
                Row(Modifier.padding(vertical = 3.dp)) {
                    Text("${dt.dayOfWeek.name.take(3)} ${dt.dayOfMonth} ${dt.month.name.take(3)}", Modifier.weight(1f), fontSize = 14.sp)
                    Text(fmtMs(d.totalMs), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Sub("Android keeps detailed usage for only about a week; LIFE OS stores daily totals so history keeps growing.", size = 11)
        }
    }
}


/** Opportunity cost: green = productive, rose red = distraction alert, pink glass = suggestions.
 *  Everything under "Suggestions" is an estimate, never completed progress. */
@Composable
fun OpportunityCard(u: UsageUi, skills: List<Skill>, apps: List<AppUse> = u.todayApps) {
    val l = LocalLife.current
    val dist = apps.filter { it.group == Group.DISTRACTION }
    val top = dist.firstOrNull() ?: return
    val minutes = (dist.sumOf { it.ms } / 60_000).toInt()
    Glass(Modifier.fillMaxWidth(), tint = LC.Red) {
        Text("Distraction alert", color = LC.Red, fontWeight = FontWeight.Bold)
        Text("${fmtMs(top.ms)} spent on ${top.label}.", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        if (dist.size > 1) Sub("${fmtDur(minutes)} across ${dist.size} distraction apps.", size = 12)
        Spacer(Modifier.height(10.dp))
        Glass(Modifier.fillMaxWidth(), tint = l.accent, corner = 18.dp, pad = 12.dp) {
            Text("Suggestions with that time", fontWeight = FontWeight.SemiBold)
            Sub("Estimates only. This is not progress you have made.", size = 11)
            Spacer(Modifier.height(6.dp))
            Opportunity.alternatives(minutes, skills, 5).forEach { Text("• ${it.skill}: ${it.text}", fontSize = 13.sp, modifier = Modifier.padding(vertical = 2.dp)) }
        }
    }
}
