package com.lifeos.app.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeos.app.AppVM
import com.lifeos.app.core.*
import com.lifeos.app.data.Flashcard
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

@Composable
fun FocusScreen(vm: AppVM, back: () -> Unit) {
    val focus by vm.focus.collectAsState()
    var summary by remember { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(focus.summary) { if (focus.summary.isNotBlank()) { summary = focus.summary.split('|'); vm.clearSummary() } }
    if (focus.phase == Phase.IDLE) FocusSetup(vm, back) else StudyScreen(vm, focus, back)
    summary?.let { s ->
        val ok = s.getOrNull(2) == "1"
        GDialog("Session summary", { summary = null }, onConfirm = null) {
            Text(if (ok) "Completed" else "Ended early", fontWeight = FontWeight.Bold, color = if (ok) LC.Mint else LC.Coral)
            Text("${s.getOrNull(0) ?: 0} min on “${s.getOrNull(1) ?: "Focus"}”")
            Sub("Linked skill practice, if any, was logged automatically.", size = 12)
        }
    }
}

@Composable
private fun FocusSetup(vm: AppVM, back: () -> Unit) {
    val ctx = LocalContext.current; val l = LocalLife.current
    val perms by vm.perms.collectAsState(); val skills by vm.skills.collectAsState(); val hist by vm.sessions.collectAsState()
    val saved = remember { FocusStore.read(ctx).restricted }
    var label by remember { mutableStateOf("") }; var minutes by remember { mutableStateOf("25") }; var brk by remember { mutableIntStateOf(5) }
    var skill by remember { mutableLongStateOf(-1L) }
    var chosen by remember { mutableStateOf(saved) }
    var apps by remember { mutableStateOf<List<AppEntry>>(emptyList()) }
    var q by remember { mutableStateOf("") }
    var explain by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { apps = vm.launchableApps() }
    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.refreshPerms() }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }

    Page("Focus Mode", back) {
        Glass(Modifier.fillMaxWidth()) {
            Field(label, { label = it }, "What are you working on?")
            Spacer(Modifier.height(8.dp))
            Field(minutes, { minutes = it.filter(Char::isDigit).take(3) }, "Focus minutes", number = true)
            Spacer(Modifier.height(6.dp)); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(15, 25, 45, 60, 90).forEach { Pill("$it", minutes == "$it", { minutes = "$it" }) } }
            Spacer(Modifier.height(10.dp)); Sub("Break after the session"); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(0, 5, 10, 15).forEach { Pill(if (it == 0) "None" else "$it min", brk == it, { brk = it }) } }
            Spacer(Modifier.height(10.dp)); Sub("Log practice to a skill (optional)")
            Flow { Pill("None", skill == -1L, { skill = -1L }); skills.forEach { Pill(it.name, skill == it.id, { skill = it.id }) } }
        }

        Glass(Modifier.fillMaxWidth()) {
            Title("Restrict apps during focus")
            Spacer(Modifier.height(4.dp))
            if (perms.accessibility) Text("Focus Guard is on. ${chosen.size} app(s) selected.", color = LC.Mint, fontWeight = FontWeight.SemiBold)
            else {
                Text("Blocking needs Android's Accessibility permission. LIFE OS Focus Guard only sees which app just opened, and only during a session you start, to show a focus screen for apps you pick. It doesn't read content, and nothing leaves your phone. You can switch it off any time, and there is an emergency exit on the focus screen. Android may still let some apps or users bypass it.", fontSize = 13.sp)
                Spacer(Modifier.height(8.dp)); GButton("Review & enable", { explain = true }, Modifier.fillMaxWidth(), filled = false)
            }
            Spacer(Modifier.height(8.dp))
            Field(q, { q = it }, "Search apps")
            Spacer(Modifier.height(6.dp))
            Column(Modifier.heightIn(max = 280.dp)) {
                LazyColumn {
                    items(apps.filter { q.isBlank() || it.label.contains(q, true) }.take(60), key = { it.pkg }) { a ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(a.pkg in chosen, { on -> chosen = if (on) chosen + a.pkg else chosen - a.pkg; vm.setRestricted(chosen) })
                            Text(a.label, maxLines = 1, fontSize = 14.sp)
                        }
                    }
                }
            }
        }

        val min = minutes.toIntOrNull() ?: 0
        GButton("Start session", {
            if (Build.VERSION.SDK_INT >= 33 && !perms.notifications) notif.launch(Manifest.permission.POST_NOTIFICATIONS)
            vm.startFocus(min.coerceIn(1, 600), brk, label, skill, chosen)
        }, Modifier.fillMaxWidth(), icon = Icons.Rounded.PlayArrow)
        if (min <= 0) Sub("Enter at least 1 minute.", size = 12)

        if (hist.isNotEmpty()) Glass(Modifier.fillMaxWidth()) {
            Title("Session history"); Spacer(Modifier.height(6.dp))
            hist.take(8).forEach { s ->
                Row(Modifier.padding(vertical = 3.dp)) {
                    Column(Modifier.weight(1f)) { Text(s.label, fontSize = 14.sp, maxLines = 1); Sub(fmt.format(Date(s.startedAt)), size = 11) }
                    Text("${s.actualMin}/${s.plannedMin} min", color = if (s.completed) LC.Mint else l.sub, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
    if (explain) GDialog("Enable Focus Guard", { explain = false }, "Open settings", {
        explain = false; ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }) {
        Text("In the next screen, open “Installed apps” (or “Downloaded apps”), choose LIFE OS Focus Guard and turn it on. Android will show its own warning; this is expected for any accessibility service.")
        Sub("LIFE OS Focus Guard reads only the name of the app that opens. Turn it off any time in the same place.", size = 12)
    }
}

@Composable
private fun StudyScreen(vm: AppVM, s: FocusState, back: () -> Unit) {
    val l = LocalLife.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(s.phase) { while (s.phase == Phase.FOCUS || s.phase == Phase.BREAK) { now = System.currentTimeMillis(); delay(1000) } }
    val left = s.leftMs(now) / 1000
    val total = (if (s.phase == Phase.BREAK) s.breakMin else s.plannedMin) * 60f
    var notes by remember { mutableStateOf(false) }
    var confirmEnd by remember { mutableStateOf(false) }
    val accent = if (s.phase == Phase.BREAK) LC.Mint else l.accent

    Column(Modifier.fillMaxSize().statusBarsPadding().padding(20.dp).navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Icons.Rounded.ArrowBack, "Back (session keeps running)", back)
            Spacer(Modifier.weight(1f)); IconBtn(Icons.Rounded.Notes, "AI notes", { notes = true })
        }
        Spacer(Modifier.weight(1f))
        Text(if (s.phase == Phase.BREAK) "Break" else s.label, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Sub(when (s.phase) { Phase.PAUSED -> "Paused"; Phase.BREAK -> "Recharge, then return"; else -> "Stay with it" })
        Glass(corner = 200.dp, pad = 28.dp) {
            Ring(if (total > 0) 1f - left / total else 0f, 260.dp, 14.dp, accent) {
                Text("%02d:%02d".format(left / 60, left % 60), fontSize = 54.sp, fontWeight = FontWeight.Light)
            }
        }
        Sub("Session progress ${if (total > 0) ((1f - left / total) * 100).toInt() else 0}%")
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            when (s.phase) {
                Phase.FOCUS -> GButton("Pause", { vm.focusAction(FocusService.ACT_PAUSE) }, icon = Icons.Rounded.Pause, filled = false)
                Phase.PAUSED -> GButton("Resume", { vm.focusAction(FocusService.ACT_RESUME) }, icon = Icons.Rounded.PlayArrow)
                else -> GButton("Skip break", { vm.focusAction(FocusService.ACT_SKIP_BREAK) }, color = LC.Mint)
            }
            if (s.phase != Phase.BREAK) GButton("Finish", { confirmEnd = true }, icon = Icons.Rounded.Check, color = LC.Mint)
        }
        if (s.phase != Phase.BREAK) GButton("Emergency exit", { vm.focusAction(FocusService.ACT_STOP) }, filled = false, color = LC.Red, small = true)
        Sub("Emergency exit ends the session without logging it.", size = 11)
    }
    if (notes) NotesSheet(vm) { notes = false }
    if (confirmEnd) GDialog("Finish now?", { confirmEnd = false }, "Finish", { confirmEnd = false; vm.focusAction(FocusService.ACT_FINISH) }) {
        Text("The minutes you've focused so far will be saved.")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotesSheet(vm: AppVM, onDismiss: () -> Unit) {
    val l = LocalLife.current
    val cards by vm.cards.collectAsState()
    var tab by remember { mutableStateOf("Notes") }
    var text by remember { mutableStateOf("") }
    var summary by remember { mutableStateOf<List<String>>(emptyList()) }
    var idx by remember { mutableIntStateOf(0) }; var flipped by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = if (l.dark) Color0 else Color1) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("Notes", tab == "Notes", { tab = "Notes" }); Pill("Flashcards (${cards.size})", tab == "Cards", { tab = "Cards" }) }
            if (tab == "Notes") {
                Sub("Paste study material. LIFE OS picks the key sentences on this phone, with no cloud AI.", size = 12)
                Field(text, { text = it }, "Study text", singleLine = false, minLines = 4)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GButton("Summarise", { summary = TextTools.summarize(text) }, small = true)
                    GButton("Make flashcards", { vm.addCards(TextTools.cards(text), null); tab = "Cards" }, filled = false, small = true)
                }
                if (summary.isEmpty() && text.isNotBlank()) Sub("Press Summarise. Text needs a few full sentences.", size = 11)
                summary.forEach { Text("• $it", fontSize = 14.sp) }
            } else {
                if (cards.isEmpty()) Sub("No flashcards yet. Create some from your notes.")
                else {
                    val c: Flashcard = cards[idx.coerceIn(0, cards.lastIndex)]
                    Glass(Modifier.fillMaxWidth().heightIn(min = 120.dp), tint = l.accent, onClick = { flipped = !flipped }) {
                        Sub(if (flipped) "Answer" else "Question (tap to flip)", size = 11)
                        Text(if (flipped) c.back else c.front, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        GButton("Prev", { idx = (idx - 1 + cards.size) % cards.size; flipped = false }, filled = false, small = true)
                        GButton("Next", { idx = (idx + 1) % cards.size; flipped = false }, small = true)
                        GButton("Delete", { vm.deleteCard(c); idx = 0; flipped = false }, filled = false, color = LC.Red, small = true)
                        Sub("${idx.coerceIn(0, cards.lastIndex) + 1}/${cards.size}")
                    }
                }
            }
        }
    }
}

private val Color0 = androidx.compose.ui.graphics.Color(0xFF1E1E26)
private val Color1 = androidx.compose.ui.graphics.Color(0xFFFFF7FA)
