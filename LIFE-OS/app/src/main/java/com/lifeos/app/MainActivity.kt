package com.lifeos.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.lifeos.app.ui.*

class MainActivity : ComponentActivity() {
    private val vm: AppVM by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { vm.refreshPerms() }
                .launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            val prefs by vm.prefs.collectAsState()
            LifeTheme(prefs) { Root(vm, prefs) }
        }
    }

    override fun onResume() { super.onResume(); vm.onResume() }
}

private val MAIN = listOf("home", "timetable", "analytics", "skills")

private fun go(nav: NavHostController, r: String) {
    if (r in MAIN) nav.navigate(r) { popUpTo("home") { saveState = true }; launchSingleTop = true; restoreState = true }
    else nav.navigate(r) { launchSingleTop = true }
}

@Composable
private fun Root(vm: AppVM, prefs: com.lifeos.app.data.Prefs) {
    val l = LocalLife.current
    val nav = rememberNavController()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route ?: "home"
    val back: () -> Unit = { nav.popBackStack() }
    Box(Modifier.fillMaxSize()) {
        AppBackground(prefs, l)
        NavHost(nav, "home",
            enterTransition = { fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) + scaleIn(spring(stiffness = Spring.StiffnessMediumLow), initialScale = 0.97f) },
            exitTransition = { fadeOut(tween(120)) },
            popEnterTransition = { fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) + scaleIn(spring(stiffness = Spring.StiffnessMediumLow), initialScale = 0.97f) },
            popExitTransition = { fadeOut(tween(120)) }) {
            composable("home") { HomeScreen(vm) { go(nav, it) } }
            composable("timetable") { TimetableScreen(vm) }
            composable("analytics") { AnalyticsScreen(vm) }
            composable("skills") { SkillsScreen(vm) }
            composable("focus") { FocusScreen(vm, back) }
            composable("goals") { GoalsScreen(vm, back) }
            composable("habits") { HabitsScreen(vm, back) }
            composable("reports") { ReportsScreen(vm, back) }
            composable("appearance") { AppearanceScreen(vm, back) }
            composable("settings") { SettingsScreen(vm, back) }
        }
        AnimatedVisibility(route in MAIN, Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()) {
            Dock(listOf(DockItem("home", "Home", Icons.Rounded.Home), DockItem("timetable", "Timetable", Icons.Rounded.CalendarMonth),
                DockItem("analytics", "Analytics", Icons.Rounded.BarChart), DockItem("skills", "Skill Tree", Icons.Rounded.AccountTree)),
                route, { go(nav, it) }, Modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 12.dp))
        }
    }
}
