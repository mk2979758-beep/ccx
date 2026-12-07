package com.lifeos.app.core

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeos.app.MainActivity
import com.lifeos.app.data.AppDb
import com.lifeos.app.data.Prefs
import com.lifeos.app.data.SettingsRepo
import com.lifeos.app.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Shown over a restricted app during a focus session: a gentle stop, an optional learning
 *  question, and a clear emergency exit. */
class BlockActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) { override fun handleOnBackPressed() = leave() })
        setContent {
            val prefs by SettingsRepo(this).flow.collectAsState(Prefs())
            LifeTheme(prefs) {
                val l = LocalLife.current
                Box(Modifier.fillMaxSize()) {
                    AppBackground(prefs, l)
                    BlockContent(onLeave = { leave() }, onEmergency = { FocusService.send(this@BlockActivity, FocusService.ACT_STOP); finish() })
                }
            }
        }
    }

    private fun leave() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    @Composable
    private fun BlockContent(onLeave: () -> Unit, onEmergency: () -> Unit) {
        val l = LocalLife.current
        var state by remember { mutableStateOf(FocusStore.read(this)) }
        LaunchedEffect(Unit) { while (true) { state = FocusStore.read(this@BlockActivity); if (state.phase != Phase.FOCUS) finish(); delay(1000) } }
        var quiz by remember { mutableStateOf<Quiz?>(null) }
        var picked by remember { mutableStateOf(-1) }
        var confirm by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { quiz = Learning.pick(withContext(Dispatchers.IO) { AppDb.get(applicationContext).dao().cardsOnce() }) }
        val left = state.leftMs() / 1000
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(24.dp))
            Text("Focus mode is on", fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Sub("“${state.label}” · ${left / 60}:%02d left".format(left % 60))
            Glass(Modifier.fillMaxWidth(), tint = l.accent) {
                Text("Optional challenge", fontWeight = FontWeight.SemiBold); Spacer(Modifier.height(6.dp))
                quiz?.let { q ->
                    Text(q.q, fontSize = 16.sp); Spacer(Modifier.height(8.dp))
                    q.opts.forEachIndexed { i, o ->
                        val c = when { picked == -1 -> null; i == q.answer -> LC.Mint; i == picked -> LC.Red; else -> null }
                        Pill(o, picked == i || (picked != -1 && i == q.answer), { if (picked == -1) picked = i }, color = c ?: l.accent)
                        Spacer(Modifier.height(6.dp))
                    }
                    if (picked != -1) Text(if (picked == q.answer) "Correct. Nice. Now back to your focus." else "Not quite. Keep learning, then get back to it.", fontSize = 13.sp)
                }
            }
            GButton("Back to home", onLeave, Modifier.fillMaxWidth())
            GButton("Emergency exit", { confirm = true }, Modifier.fillMaxWidth(), filled = false, color = LC.Red)
            Sub("Emergency exit ends the focus session. You can disable Focus Guard any time in Android Accessibility settings.", size = 11)
        }
        if (confirm) GDialog("End focus session?", { confirm = false }, "End session", onEmergency) { Text("Restrictions stop immediately and this session isn't logged.") }
    }
}
