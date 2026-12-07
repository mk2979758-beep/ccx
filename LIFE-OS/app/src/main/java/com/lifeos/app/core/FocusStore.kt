package com.lifeos.app.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

object Phase { const val IDLE = "IDLE"; const val FOCUS = "FOCUS"; const val PAUSED = "PAUSED"; const val BREAK = "BREAK" }

data class FocusState(
    val phase: String = Phase.IDLE,
    val endAt: Long = 0,
    val remainingMs: Long = 0,
    val plannedMin: Int = 0,
    val breakMin: Int = 0,
    val startedAt: Long = 0,
    val label: String = "",
    val skillId: Long = -1,
    val restricted: Set<String> = emptySet(),
    /** "minutes|label|completed(1/0)" of the last finished session; cleared once the UI shows it. */
    val summary: String = ""
) {
    fun leftMs(now: Long = System.currentTimeMillis()): Long = when (phase) {
        Phase.FOCUS, Phase.BREAK -> (endAt - now).coerceAtLeast(0)
        Phase.PAUSED -> remainingMs
        else -> 0
    }
}

/** Single source of truth for the focus session. Stored in SharedPreferences so it survives
 *  process death and reboots and can be read synchronously by the accessibility service. */
object FocusStore {
    private fun sp(c: Context): SharedPreferences = c.applicationContext.getSharedPreferences("focus_state", Context.MODE_PRIVATE)

    fun read(c: Context): FocusState {
        val p = sp(c)
        return FocusState(
            p.getString("phase", Phase.IDLE) ?: Phase.IDLE, p.getLong("endAt", 0), p.getLong("remaining", 0),
            p.getInt("planned", 0), p.getInt("break", 0), p.getLong("startedAt", 0), p.getString("label", "") ?: "",
            p.getLong("skill", -1), p.getStringSet("restricted", emptySet()) ?: emptySet(), p.getString("summary", "") ?: ""
        )
    }

    fun flow(c: Context): Flow<FocusState> = callbackFlow {
        val p = sp(c)
        val l = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(read(c)) }
        p.registerOnSharedPreferenceChangeListener(l)
        trySend(read(c))
        awaitClose { p.unregisterOnSharedPreferenceChangeListener(l) }
    }

    fun start(c: Context, minutes: Int, brk: Int, label: String, skill: Long) {
        val now = System.currentTimeMillis()
        sp(c).edit().putString("phase", Phase.FOCUS).putLong("endAt", now + minutes * 60_000L).putInt("planned", minutes)
            .putInt("break", brk).putLong("startedAt", now).putString("label", label).putLong("skill", skill)
            .putString("summary", "").apply()
    }

    fun pause(c: Context) {
        val s = read(c)
        if (s.phase == Phase.FOCUS) sp(c).edit().putString("phase", Phase.PAUSED).putLong("remaining", s.leftMs()).apply()
    }

    fun resume(c: Context) {
        val s = read(c)
        if (s.phase == Phase.PAUSED) sp(c).edit().putString("phase", Phase.FOCUS).putLong("endAt", System.currentTimeMillis() + s.remainingMs).apply()
    }

    fun beginBreak(c: Context, summary: String) {
        val s = read(c)
        sp(c).edit().putString("phase", Phase.BREAK).putLong("endAt", System.currentTimeMillis() + s.breakMin * 60_000L)
            .putString("summary", summary).apply()
    }

    fun reset(c: Context, summary: String) {
        sp(c).edit().putString("phase", Phase.IDLE).putLong("endAt", 0).putLong("remaining", 0).putString("summary", summary).apply()
    }

    fun clearSummary(c: Context) { sp(c).edit().putString("summary", "").apply() }
    fun setRestricted(c: Context, set: Set<String>) { sp(c).edit().putStringSet("restricted", HashSet(set)).apply() }
    fun wipe(c: Context) { sp(c).edit().clear().apply() }
}
