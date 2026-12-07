package com.lifeos.app.core

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Process
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

enum class Group { PRODUCTIVE, DISTRACTION, NEUTRAL }

data class AppUse(val pkg: String, val label: String, val ms: Long, val group: Group, val category: String)
data class DayUse(val date: String, val totalMs: Long, val productiveMs: Long, val distractionMs: Long)

data class UsageUi(
    val hasAccess: Boolean = false,
    val loaded: Boolean = false,
    val todayApps: List<AppUse> = emptyList(),
    val weekApps: List<AppUse> = emptyList(),
    val monthApps: List<AppUse> = emptyList(),
    val hourly: List<Long> = List(24) { 0L },
    /** Oldest to newest, 30 days, today last. */
    val days: List<DayUse> = emptyList()
) {
    val todayTotal get() = todayApps.sumOf { it.ms }
    val todayProductive get() = todayApps.filter { it.group == Group.PRODUCTIVE }.sumOf { it.ms }
    val todayDistraction get() = todayApps.filter { it.group == Group.DISTRACTION }.sumOf { it.ms }
}

data class AppEntry(val pkg: String, val label: String)

/** Reads real data from Android's UsageStatsManager. Needs the user to grant Usage Access. */
class UsageRepo(private val c: Context) {
    private val usm = c.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
    private val pm = c.packageManager
    private val zone = ZoneId.systemDefault()
    private val cache = HashMap<String, Map<String, Long>>()
    private val appCache = HashMap<String, Triple<String, Group, String>>()

    private val ignored: Set<String> by lazy {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val launchers = pm.queryIntentActivities(home, 0).map { it.activityInfo.packageName }
        (launchers + listOf(c.packageName, "android", "com.android.systemui")).toSet()
    }

    fun hasAccess(): Boolean = try {
        val ops = c.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= 29)
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName)
        else @Suppress("DEPRECATION") ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName)
        mode == AppOpsManager.MODE_ALLOWED
    } catch (e: Exception) { false }

    suspend fun load(): UsageUi = withContext(Dispatchers.Default) {
        if (!hasAccess()) return@withContext UsageUi(hasAccess = false, loaded = true)
        try {
            val today = LocalDate.now()
            val perDay = ArrayList<Pair<String, Map<String, Long>>>()
            var hourly = LongArray(24)
            for (i in 29 downTo 0) {
                val d = today.minusDays(i.toLong()); val key = d.toString()
                if (i == 0) {
                    val (m, h) = dayEvents(d); hourly = h; perDay += key to m
                } else perDay += key to cache.getOrPut(key) { dayEvents(d).first }
            }
            fun aggregate(n: Int): List<AppUse> {
                val sum = HashMap<String, Long>()
                perDay.takeLast(n).forEach { (_, m) -> m.forEach { (p, v) -> sum[p] = (sum[p] ?: 0) + v } }
                return sum.filter { it.value >= 30_000 }.map { (p, v) -> use(p, v) }.sortedByDescending { it.ms }
            }
            val days = perDay.map { (date, m) ->
                val uses = m.map { (p, v) -> use(p, v) }
                DayUse(date, uses.sumOf { it.ms }, uses.filter { it.group == Group.PRODUCTIVE }.sumOf { it.ms },
                    uses.filter { it.group == Group.DISTRACTION }.sumOf { it.ms })
            }
            UsageUi(true, true, aggregate(1), aggregate(7), aggregate(30), hourly.toList(), days)
        } catch (e: Exception) { UsageUi(hasAccess = true, loaded = true) }   // never crash if the system API misbehaves
    }

    private fun use(pkg: String, ms: Long): AppUse {
        val (label, group, cat) = appCache.getOrPut(pkg) { describe(pkg) }
        return AppUse(pkg, label, ms, group, cat)
    }

    private fun describe(pkg: String): Triple<String, Group, String> {
        val info = try { pm.getApplicationInfo(pkg, 0) } catch (e: Exception) { null }
        val label = info?.let { pm.getApplicationLabel(it).toString() } ?: pkg
        val p = pkg.lowercase()
        fun has(vararg k: String) = k.any { p.contains(it) }
        return when {
            has("whatsapp", "telegram", "messaging", "dialer", "contacts", "mms", "gmail", "outlook", "signal") ->
                Triple(label, Group.NEUTRAL, "Communication")
            has("instagram", "tiktok", "facebook", "snapchat", "twitter", "reddit", "pinterest", "sharechat", "moj", "josh") ->
                Triple(label, Group.DISTRACTION, "Social")
            has("youtube", "netflix", "hotstar", "primevideo", "mxtech", "jio.media") -> Triple(label, Group.DISTRACTION, "Video")
            has("duolingo", "khanacademy", "coursera", "udemy", "byjus", "unacademy", "classroom", "photomath", "wolfram",
                "pydroid", "termux", "leetcode", "notion", "onenote", "docs", "sheets", "slides", "apps.books", "kindle", "keep") ->
                Triple(label, Group.PRODUCTIVE, "Learning & work")
            else -> when (info?.category ?: ApplicationInfo.CATEGORY_UNDEFINED) {
                ApplicationInfo.CATEGORY_GAME -> Triple(label, Group.DISTRACTION, "Games")
                ApplicationInfo.CATEGORY_VIDEO -> Triple(label, Group.DISTRACTION, "Video")
                ApplicationInfo.CATEGORY_SOCIAL -> Triple(label, Group.DISTRACTION, "Social")
                ApplicationInfo.CATEGORY_PRODUCTIVITY -> Triple(label, Group.PRODUCTIVE, "Learning & work")
                ApplicationInfo.CATEGORY_AUDIO -> Triple(label, Group.NEUTRAL, "Audio")
                ApplicationInfo.CATEGORY_NEWS -> Triple(label, Group.NEUTRAL, "News")
                ApplicationInfo.CATEGORY_IMAGE -> Triple(label, Group.NEUTRAL, "Photos")
                ApplicationInfo.CATEGORY_MAPS -> Triple(label, Group.NEUTRAL, "Maps")
                else -> Triple(label, Group.NEUTRAL, "Other")
            }
        }
    }

    /** Foreground time per package for one calendar day, plus an hour-of-day histogram. */
    private fun dayEvents(day: LocalDate): Pair<Map<String, Long>, LongArray> {
        val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = minOf(day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), System.currentTimeMillis())
        val totals = HashMap<String, Long>(); val hours = LongArray(24)
        if (end <= start) return totals to hours
        val ev = usm.queryEvents(start, end) ?: return totals to hours
        val e = UsageEvents.Event()
        var cur: String? = null; var curStart = 0L; var pendEnd = -1L

        fun add(pkg: String, from: Long, to: Long) {
            if (to <= from || pkg in ignored) return
            totals[pkg] = (totals[pkg] ?: 0) + (to - from)
            var t = from
            while (t < to) {
                val z = Instant.ofEpochMilli(t).atZone(zone)
                val next = z.truncatedTo(ChronoUnit.HOURS).plusHours(1).toInstant().toEpochMilli()
                val seg = minOf(to, next) - t
                hours[z.hour] += seg; t += seg
            }
        }
        while (ev.hasNextEvent()) {
            ev.getNextEvent(e)
            val pkg = e.packageName ?: continue
            when (e.eventType) {
                1 -> if (cur == pkg) pendEnd = -1 else {                       // activity resumed
                    cur?.let { add(it, curStart, if (pendEnd > 0) pendEnd else e.timeStamp) }
                    cur = pkg; curStart = e.timeStamp; pendEnd = -1
                }
                2 -> if (cur == pkg) pendEnd = e.timeStamp                      // activity paused
                17 -> { cur?.let { add(it, curStart, if (pendEnd > 0) pendEnd else e.timeStamp) }; cur = null; pendEnd = -1 } // screen off
            }
        }
        cur?.let { add(it, curStart, if (pendEnd > 0) pendEnd else end) }
        return totals to hours
    }

    fun launchableApps(): List<AppEntry> {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(i, 0).map { AppEntry(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .filter { it.pkg != c.packageName }.distinctBy { it.pkg }.sortedBy { it.label.lowercase() }
    }
}
