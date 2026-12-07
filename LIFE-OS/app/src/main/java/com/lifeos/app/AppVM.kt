package com.lifeos.app

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lifeos.app.core.*
import com.lifeos.app.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

data class PermState(val usage: Boolean = false, val accessibility: Boolean = false, val notifications: Boolean = false)

data class Report(
    val days: Int, val tasksDone: Int, val tasksTotal: Int, val plannedMin: Int, val doneMin: Int,
    val focusMin: Int, val focusSessions: Int, val practice: List<Pair<String, Int>>,
    val goalsDone: Int, val goalsActive: Int, val usage: List<DayUse>
)

@OptIn(ExperimentalCoroutinesApi::class)
class AppVM(private val app: Application) : AndroidViewModel(app) {
    private val db = AppDb.get(app)
    private val dao = db.dao()
    val settings = SettingsRepo(app)
    private val usageRepo = UsageRepo(app)
    private fun <T> Flow<T>.st(init: T) = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), init)

    val prefs = settings.flow.st(Prefs())
    val goals = dao.goals().st(emptyList())
    val skills = dao.skills().st(emptyList())
    val totals = dao.totals().st(emptyList())
    val practice = dao.practiceSince(LocalDate.now().minusDays(60).toString()).st(emptyList())
    val habits = dao.habits().st(emptyList())
    val habitLogs = dao.logsSince(LocalDate.now().minusDays(90).toString()).st(emptyList())
    val sessions = dao.sessions().st(emptyList())
    val cards = dao.cards().st(emptyList())
    val date = MutableStateFlow(today())
    val tasks = date.flatMapLatest { dao.tasks(it) }.st(emptyList())
    val todayTasks = dao.tasks(today()).st(emptyList())
    val focus = FocusStore.flow(app).st(FocusStore.read(app))

    private val _usage = MutableStateFlow(UsageUi())
    val usage = _usage.asStateFlow()
    private val _perms = MutableStateFlow(PermState())
    val perms = _perms.asStateFlow()
    private var loadingUsage = false

    init { viewModelScope.launch(Dispatchers.IO) { seed() } }

    private suspend fun seed() {
        if (dao.skillsOnce().none { it.builtIn }) {
            listOf("English" to 30, "Programming" to 45, "Mathematics" to 30, "Communication" to 20, "Reading" to 20)
                .forEach { dao.insertSkill(Skill(name = it.first, dailyMin = it.second, builtIn = true)) }
        }
    }

    // ---- lifecycle / permissions / usage -------------------------------------
    fun onResume() { refreshPerms(); refreshUsage() }

    fun refreshPerms() {
        _perms.value = PermState(usageRepo.hasAccess(), accessibilityOn(), NotificationManagerCompat.from(app).areNotificationsEnabled())
    }

    fun accessibilityOn(): Boolean {
        val s = Settings.Secure.getString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val cn = ComponentName(app, BlockerService::class.java)
        return s.split(':').any { it.equals(cn.flattenToString(), true) || it.equals(cn.flattenToShortString(), true) }
    }

    fun refreshUsage() {
        if (loadingUsage) return
        loadingUsage = true
        viewModelScope.launch {
            try {
                val u = usageRepo.load()
                if (u.hasAccess) {
                    val snaps = withContext(Dispatchers.IO) { dao.snapsOnce() }.associateBy { it.date }
                    val merged = u.days.map { d ->
                        if (d.totalMs == 0L) snaps[d.date]?.let { DayUse(d.date, it.totalMs, it.productiveMs, it.distractionMs) } ?: d else d
                    }
                    withContext(Dispatchers.IO) { u.days.filter { it.totalMs > 0 }.forEach { dao.upsertSnap(DailySnap(it.date, it.totalMs, it.productiveMs, it.distractionMs)) } }
                    _usage.value = u.copy(days = merged)
                } else _usage.value = u
            } finally { loadingUsage = false }
        }
    }

    suspend fun launchableApps(): List<AppEntry> = withContext(Dispatchers.Default) { usageRepo.launchableApps() }

    // ---- goals -----------------------------------------------------------------
    fun saveGoal(g: Goal) = viewModelScope.launch(Dispatchers.IO) {
        val saved = if (g.id == 0L) g.copy(id = dao.insertGoal(g)) else { dao.updateGoal(g); g }
        Reminders.schedule(app, saved)
    }
    fun deleteGoal(g: Goal) = viewModelScope.launch(Dispatchers.IO) { Reminders.cancel(app, g.id); dao.deleteGoal(g) }
    fun setGoalStatus(g: Goal, status: String) = saveGoal(g.copy(status = status, completedAt = if (status == "DONE") System.currentTimeMillis() else null))

    // ---- timetable -------------------------------------------------------------
    fun shiftDate(days: Int) { date.value = LocalDate.parse(date.value).plusDays(days.toLong()).toString() }

    fun saveTask(t: TaskItem) = viewModelScope.launch(Dispatchers.IO) { if (t.id == 0L) dao.insertTask(t) else dao.updateTask(t) }
    fun deleteTask(t: TaskItem) = viewModelScope.launch(Dispatchers.IO) { dao.deletePracticeForTask(t.id); dao.deleteTask(t) }

    fun toggleDone(t: TaskItem) = viewModelScope.launch(Dispatchers.IO) {
        val done = t.status != "DONE"
        dao.updateTask(t.copy(status = if (done) "DONE" else "TODO"))
        if (t.skillId != null && !t.isBreak) {
            if (done) dao.insertPractice(Practice(skillId = t.skillId, taskId = t.id, date = t.date, minutes = t.durationMin, note = "Timetable: ${t.title}"))
            else dao.deletePracticeForTask(t.id)
        }
    }

    fun move(from: Int, to: Int) = viewModelScope.launch(Dispatchers.IO) {
        val cur = tasks.value
        if (from !in cur.indices || to !in cur.indices || from == to) return@launch
        val starts = cur.map { it.startMin }.sorted()
        val order = cur.toMutableList().also { it.add(to, it.removeAt(from)) }
        dao.updateTasks(Planner.retime(order, starts))
    }

    suspend fun generatePlan(text: String, tasksText: String, block: Int, brk: Int): String = withContext(Dispatchers.IO) {
        val d = date.value
        val isToday = d == today()
        val busy = dao.tasksOnce(d).filter { it.status == "DONE" }.map { Slot(it.startMin, it.startMin + it.durationMin) }
        val slots = Planner.subtract(Planner.parseSlots(text, if (isToday) nowMin() else null), busy)
        if (slots.isEmpty()) return@withContext "I couldn't find free time to plan. Try: \"I have 2 hours in the morning and 3 hours in the evening.\""

        val skills = dao.skillsOnce().toMutableList()
        val recent = dao.practiceOnce(LocalDate.now().minusDays(7).toString()).groupBy { it.skillId }.mapValues { e -> e.value.sumOf { it.minutes } }
        val demands = mutableListOf<Demand>()
        Planner.parseTasks(tasksText).forEach { r -> demands += Demand(r.title, null, r.minutes, if (r.deadline == d) 3 else r.priority, true) }

        var topics = Planner.parseTopics(text)
        if (topics.isEmpty() && demands.isEmpty()) {
            topics = skills.sortedBy { (recent[it.id] ?: 0).toDouble() / (it.dailyMin * 7).coerceAtLeast(1) }.take(3).map { it.name }
        }
        topics.forEachIndexed { i, topic ->
            var sk = Planner.resolve(topic, skills)
            if (sk == null) {
                val name = topic.replaceFirstChar { it.uppercase() }
                sk = Skill(name = name, dailyMin = 30).let { it.copy(id = dao.insertSkill(it)) }
                skills += sk
            }
            val gap = 1.0 + (1.0 - ((recent[sk.id] ?: 0).toDouble() / (sk.dailyMin * 7).coerceAtLeast(1)).coerceAtMost(1.0)) * 0.5
            demands += Demand(topic.replaceFirstChar { it.uppercase() }, sk.id, 0, 2, false, (1.0 + (topics.size - i) * 0.15) * gap)
        }

        val hist = dao.history(LocalDate.now().minusDays(14).toString()).filter { it.skillId != null }.groupBy { it.skillId!! }
        val rate = hist.filter { it.value.size >= 3 }.mapValues { e -> e.value.count { it.status == "DONE" }.toDouble() / e.value.size }
        val res = Planner.plan(d, slots, demands, block.coerceIn(15, 90), brk.coerceIn(0, 30), rate)
        if (res.tasks.isEmpty()) return@withContext res.notes.joinToString("\n")
        dao.clearTodo(d); dao.insertTasks(res.tasks)
        val work = res.tasks.filter { !it.isBreak }.sumOf { it.durationMin }; val br = res.tasks.filter { it.isBreak }.sumOf { it.durationMin }
        "Planned ${res.tasks.count { !it.isBreak }} blocks (${fmtDur(work)} of work, ${fmtDur(br)} of breaks) with the on-device scheduling engine." +
            (if (res.notes.isEmpty()) "" else "\n" + res.notes.joinToString("\n"))
    }

    suspend fun rescheduleIncomplete(): String = withContext(Dispatchers.IO) {
        val td = today(); val tm = LocalDate.now().plusDays(1).toString()
        val r = Planner.reschedule(dao.tasksOnce(td), dao.tasksOnce(tm), nowMin(), td, tm)
        if (r.missed.isEmpty()) return@withContext "Nothing to reschedule: no unfinished block has passed yet."
        dao.updateTasks(r.missed)
        if (r.today.isNotEmpty()) dao.insertTasks(r.today)
        if (r.tomorrow.isNotEmpty()) dao.insertTasks(r.tomorrow)
        "Moved ${r.missed.size} unfinished block(s): ${r.today.size} later today, ${r.tomorrow.size} tomorrow. Missed blocks are logged and shape future plans."
    }

    // ---- skills / habits / cards -----------------------------------------------
    fun addSkill(name: String, daily: Int, hours: Int) = viewModelScope.launch(Dispatchers.IO) { dao.insertSkill(Skill(name = name.trim(), dailyMin = daily, targetHours = hours)) }
    fun updateSkill(s: Skill) = viewModelScope.launch(Dispatchers.IO) { dao.updateSkill(s) }
    fun deleteSkill(s: Skill) = viewModelScope.launch(Dispatchers.IO) { dao.deletePracticeForSkill(s.id); dao.deleteSkill(s) }
    fun logPractice(skillId: Long, minutes: Int, note: String) = viewModelScope.launch(Dispatchers.IO) {
        dao.insertPractice(Practice(skillId = skillId, date = today(), minutes = minutes, note = note.ifBlank { "Practice session" }))
    }

    fun addHabit(name: String, slot: String) = viewModelScope.launch(Dispatchers.IO) { dao.insertHabit(Habit(name = name.trim(), slot = slot)) }
    fun deleteHabit(h: Habit) = viewModelScope.launch(Dispatchers.IO) { dao.deleteLogsFor(h.id); dao.deleteHabit(h) }
    fun toggleHabit(h: Habit, d: String, done: Boolean) = viewModelScope.launch(Dispatchers.IO) {
        if (done) dao.deleteLog(h.id, d) else dao.insertLog(HabitLog(habitId = h.id, date = d))
    }

    fun addCards(c: List<Pair<String, String>>, skillId: Long?) = viewModelScope.launch(Dispatchers.IO) {
        dao.insertCards(c.map { Flashcard(front = it.first, back = it.second, skillId = skillId) })
    }
    fun deleteCard(c: Flashcard) = viewModelScope.launch(Dispatchers.IO) { dao.deleteCard(c) }

    // ---- focus -----------------------------------------------------------------
    fun startFocus(min: Int, brk: Int, label: String, skillId: Long, restricted: Set<String>) {
        FocusStore.setRestricted(app, restricted)
        FocusService.send(app, FocusService.ACT_START) { putExtra("min", min); putExtra("brk", brk); putExtra("label", label.ifBlank { "Deep focus" }); putExtra("skill", skillId) }
    }
    fun focusAction(a: String) = FocusService.send(app, a)
    fun setRestricted(s: Set<String>) = FocusStore.setRestricted(app, s)
    fun clearSummary() = FocusStore.clearSummary(app)

    // ---- AI Orb (local rules engine, not a language model) ---------------------
    suspend fun orb(text: String): String {
        val t = text.lowercase(); val u = _usage.value
        val hasSlots = Planner.parseSlots(text, nowMin()).isNotEmpty()
        return when {
            "reschedule" in t || "incomplete" in t -> rescheduleIncomplete()
            hasSlots || "timetable" in t || "plan my day" in t ->
                if (!hasSlots) "Tell me when you're free and what to study, e.g. \"I have 2 hours in the evening and want to improve English and Python.\" I'll build it on this phone."
                else { date.value = today(); generatePlan(text, "", 45, 10) }
            "wasted" in t || "waste" in t || "leak" in t -> when {
                !u.hasAccess -> "I need Usage Access to know how your time was spent. Open Analytics to enable it."
                u.todayDistraction == 0L -> "No distraction-app time recorded today so far."
                else -> {
                    val top = u.todayApps.filter { it.group == Group.DISTRACTION }.take(3).joinToString { "${it.label} ${fmtMs(it.ms)}" }
                    val alts = Opportunity.alternatives((u.todayDistraction / 60_000).toInt(), skills.value, 3).joinToString("\n") { "• ${it.skill}: ${it.text}" }
                    "Distraction apps today: ${fmtMs(u.todayDistraction)} ($top).\nSuggestions for the same time (estimates, not completed work):\n$alts"
                }
            }
            "analy" in t || "usage" in t || "phone" in t ->
                if (!u.hasAccess) "I need Usage Access to analyse your phone use. Open Analytics to enable it."
                else "Today: ${fmtMs(u.todayTotal)} on the phone. Productive ${fmtMs(u.todayProductive)}, distraction ${fmtMs(u.todayDistraction)}.\nTop apps: " +
                    u.todayApps.take(3).joinToString { "${it.label} ${fmtMs(it.ms)}" }
            "skill" in t || "improve" in t || "learn" in t -> {
                val week = practice.value.filter { it.date >= LocalDate.now().minusDays(6).toString() }.groupBy { it.skillId }.mapValues { e -> e.value.sumOf { it.minutes } }
                skills.value.sortedBy { (week[it.id] ?: 0).toDouble() / (it.dailyMin * 7).coerceAtLeast(1) }.take(3).joinToString("\n") {
                    val got = week[it.id] ?: 0
                    "• ${it.name}: $got of ${it.dailyMin * 7} target min this week. " + (Opportunity.alternatives(it.dailyMin, listOf(it), 1).firstOrNull()?.text ?: "")
                }.ifBlank { "Add skills in the Skill Tree first." }
            }
            else -> "I'm LIFE OS's on-device planner (rules and your own data, no cloud AI). Try: \"Make my timetable\", \"Analyse my phone usage\", \"Show my wasted time\", \"Suggest skills to improve\", or \"Reschedule my incomplete tasks\"."
        }
    }

    // ---- reports ---------------------------------------------------------------
    fun report(days: Int): Flow<Report> {
        val to = LocalDate.now(); val from = to.minusDays(days - 1L)
        val fromMs = from.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return combine(
            dao.tasksBetween(from.toString(), to.toString()), dao.sessionsBetween(fromMs, System.currentTimeMillis() + 1),
            dao.practiceBetween(from.toString(), to.toString()), goals, skills
        ) { t, s, p, g, sk ->
            val real = t.filter { !it.isBreak }
            val names = sk.associate { it.id to it.name }
            Report(days, real.count { it.status == "DONE" }, real.size, real.sumOf { it.durationMin }, real.filter { it.status == "DONE" }.sumOf { it.durationMin },
                s.sumOf { it.actualMin }, s.size, p.groupBy { it.skillId }.map { (id, l) -> (names[id] ?: "Other") to l.sumOf { it.minutes } }.sortedByDescending { it.second },
                g.count { it.status == "DONE" && (it.completedAt ?: 0) >= fromMs }, g.count { it.status == "ACTIVE" }, _usage.value.days.takeLast(days))
        }
    }

    // ---- appearance / data -----------------------------------------------------
    suspend fun importWallpaper(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            app.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
            var sample = 1
            while (maxOf(o.outWidth, o.outHeight) / sample > 1800) sample *= 2
            val bmp = app.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return@withContext false
            app.filesDir.listFiles { f -> f.name.startsWith("wallpaper_") }?.forEach(File::delete)
            val f = File(app.filesDir, "wallpaper_${System.currentTimeMillis()}.jpg")
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            settings.setWallpaper(f.absolutePath); true
        } catch (e: Exception) { false }
    }

    suspend fun backupTo(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").use { it.moveToFirst() }
            app.contentResolver.openOutputStream(uri)?.use { out -> app.getDatabasePath(AppDb.NAME).inputStream().use { it.copyTo(out) } } != null
        } catch (e: Exception) { false }
    }

    /** Replaces the database file. The caller must restart the process afterwards. */
    suspend fun restoreFrom(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            val tmp = File(app.cacheDir, "restore.db")
            app.contentResolver.openInputStream(uri)?.use { i -> tmp.outputStream().use { i.copyTo(it) } } ?: return@withContext false
            val head = tmp.inputStream().use { s -> ByteArray(15).also { s.read(it) } }
            if (String(head) != "SQLite format 3") { tmp.delete(); return@withContext false }
            AppDb.close()
            val target = app.getDatabasePath(AppDb.NAME)
            File(target.path + "-wal").delete(); File(target.path + "-shm").delete()
            tmp.copyTo(target, overwrite = true); tmp.delete(); true
        } catch (e: Exception) { false }
    }

    suspend fun clearAll() = withContext(Dispatchers.IO) {
        Reminders.cancelAll(app)
        FocusService.send(app, FocusService.ACT_STOP)
        db.clearAllTables()
        settings.clearAll()
        FocusStore.wipe(app)
        seed()
    }
}
