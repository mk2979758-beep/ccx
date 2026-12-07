package com.lifeos.app.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeos.app.AppVM
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun SettingsScreen(vm: AppVM, back: () -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    val perms by vm.perms.collectAsState()
    var confirmClear by remember { mutableStateOf(false) }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) scope.launch { Toast.makeText(ctx, if (vm.backupTo(uri)) "Backup saved" else "Backup failed", Toast.LENGTH_SHORT).show() }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            if (vm.restoreFrom(uri)) {
                Toast.makeText(ctx, "Restored. Restarting…", Toast.LENGTH_SHORT).show()
                ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)?.let { ctx.startActivity(it) }
                Runtime.getRuntime().exit(0)
            } else Toast.makeText(ctx, "That isn't a valid LIFE OS backup", Toast.LENGTH_LONG).show()
        }
    }
    fun open(a: String) = ctx.startActivity(Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    Page("Privacy & data", back) {
        Glass(Modifier.fillMaxWidth(), tint = LC.Mint) {
            Title("Privacy Center"); Spacer(Modifier.height(6.dp))
            Text("Everything LIFE OS knows stays on this phone. There is no server, no account, no analytics or ad SDK, no API key and no subscription. The app does not request internet access at all.", fontSize = 14.sp)
        }
        Glass(Modifier.fillMaxWidth()) {
            Title("Permission overview"); Spacer(Modifier.height(8.dp))
            PermRow("Usage access", "Reads per-app foreground time for Analytics and the Opportunity Cost card.", perms.usage) { open(Settings.ACTION_USAGE_ACCESS_SETTINGS) }
            PermRow("Accessibility (Focus Guard)", "Optional. Sees only which app just opened, during a focus session, for apps you chose.", perms.accessibility) { open(Settings.ACTION_ACCESSIBILITY_SETTINGS) }
            PermRow("Notifications", "Focus timer notification, session results and goal reminders.", perms.notifications) {
                ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        Glass(Modifier.fillMaxWidth()) {
            Title("Backup & restore"); Spacer(Modifier.height(4.dp))
            Sub("Saves your goals, timetable, skills, habits, sessions and usage history to a file you choose. Appearance settings aren't included.", size = 12)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GButton("Back up", { backup.launch("lifeos-backup-${LocalDate.now()}.db") }, small = true)
                GButton("Restore", { restore.launch(arrayOf("*/*")) }, filled = false, small = true)
            }
            Sub("Restoring replaces current data and restarts the app. Reports can be exported from the Reports screen.", size = 11)
        }
        Glass(Modifier.fillMaxWidth(), tint = LC.Red) {
            Title("Clear local data"); Sub("Deletes everything LIFE OS stored on this device, including settings and the wallpaper.", size = 12)
            Spacer(Modifier.height(8.dp)); GButton("Clear all data", { confirmClear = true }, filled = false, color = LC.Red, small = true)
        }
        Glass(Modifier.fillMaxWidth()) {
            Title("About limitations"); Spacer(Modifier.height(4.dp))
            Sub("App blocking relies on an Android accessibility service. Android, OEM battery managers or you can switch it off, so it is a best-effort guard, not an unbreakable lock. Usage history is limited by what Android retains.", size = 12)
        }
    }
    if (confirmClear) GDialog("Clear all data?", { confirmClear = false }, "Delete everything", {
        confirmClear = false; scope.launch { vm.clearAll(); Toast.makeText(ctx, "All local data cleared", Toast.LENGTH_SHORT).show() }
    }) { Text("This can't be undone. Consider making a backup first.") }
}

@Composable
private fun PermRow(name: String, why: String, granted: Boolean, onOpen: () -> Unit) {
    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, fontWeight = FontWeight.SemiBold)
            Sub(why, size = 11)
            Text(if (granted) "Granted" else "Not granted", color = if (granted) LC.Mint else LC.Red, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        GButton("Manage", onOpen, filled = false, small = true)
    }
}
