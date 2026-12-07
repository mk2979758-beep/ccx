package com.lifeos.app.core

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.lifeos.app.MainActivity
import com.lifeos.app.R
import com.lifeos.app.data.AppDb
import com.lifeos.app.data.FocusSession
import com.lifeos.app.data.Practice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Foreground service that keeps a focus session alive while the app is minimised.
 *  The countdown shown in the notification is rendered by the system chronometer, so the
 *  service does no per-second work and costs almost no battery. */
class FocusService : Service() {
    companion object {
        const val ACT_START = "lifeos.start"
        const val ACT_PAUSE = "lifeos.pause"
        const val ACT_RESUME = "lifeos.resume"
        const val ACT_FINISH = "lifeos.finish"
        const val ACT_STOP = "lifeos.stop"
        const val ACT_SKIP_BREAK = "lifeos.skipbreak"
        private const val CH = "focus"
        private const val CH_DONE = "focus_done"
        private const val ID = 101
        private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun send(c: Context, action: String?, extras: Intent.() -> Unit = {}) {
            val i = Intent(c, FocusService::class.java).setAction(action).apply(extras)
            ContextCompat.startForegroundService(c, i)
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val tick = Runnable { complete(FocusStore.read(this)); refresh() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        when (i?.action) {
            ACT_START -> FocusStore.start(this, i.getIntExtra("min", 25), i.getIntExtra("brk", 5),
                i.getStringExtra("label") ?: "Focus", i.getLongExtra("skill", -1))
            ACT_PAUSE -> FocusStore.pause(this)
            ACT_RESUME -> FocusStore.resume(this)
            ACT_FINISH -> finishEarly()
            ACT_STOP -> FocusStore.reset(this, "")
            ACT_SKIP_BREAK -> FocusStore.reset(this, FocusStore.read(this).summary)
        }
        refresh()
        return START_STICKY
    }

    private fun refresh() {
        handler.removeCallbacks(tick)
        var s = FocusStore.read(this)
        if ((s.phase == Phase.FOCUS || s.phase == Phase.BREAK) && s.endAt <= System.currentTimeMillis()) {
            complete(s); s = FocusStore.read(this)   // finished while the service was not running
        }
        channels()
        ServiceCompat.startForeground(this, ID, buildNotification(s), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        if (s.phase == Phase.IDLE) {
            stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return
        }
        if (s.phase == Phase.FOCUS || s.phase == Phase.BREAK)
            handler.postDelayed(tick, (s.endAt - System.currentTimeMillis()).coerceAtLeast(0))
    }

    private fun complete(s: FocusState) {
        if (s.phase == Phase.FOCUS) {
            record(s, s.plannedMin, true)
            val summary = "${s.plannedMin}|${s.label}|1"
            if (s.breakMin > 0) {
                FocusStore.beginBreak(this, summary); done("Focus complete", "Take a ${s.breakMin} min break.")
            } else {
                FocusStore.reset(this, summary); done("Focus complete", "${s.plannedMin} min of ${s.label} finished.")
            }
        } else if (s.phase == Phase.BREAK) {
            FocusStore.reset(this, s.summary); done("Break over", "Ready for another session?")
        }
    }

    private fun finishEarly() {
        val s = FocusStore.read(this)
        if (s.phase == Phase.FOCUS || s.phase == Phase.PAUSED) {
            val elapsed = ((s.plannedMin * 60_000L - s.leftMs()) / 60_000L).toInt().coerceAtLeast(0)
            record(s, elapsed, false)
            FocusStore.reset(this, "$elapsed|${s.label}|0")
        } else FocusStore.reset(this, s.summary)
    }

    private fun record(s: FocusState, minutes: Int, ok: Boolean) {
        if (minutes <= 0) return
        val app = applicationContext
        io.launch {
            val dao = AppDb.get(app).dao()
            dao.insertSession(FocusSession(startedAt = s.startedAt, plannedMin = s.plannedMin, actualMin = minutes,
                label = s.label, skillId = s.skillId.takeIf { it > 0 }, completed = ok))
            if (s.skillId > 0) dao.insertPractice(Practice(skillId = s.skillId, date = LocalDate.now().toString(),
                minutes = minutes, note = "Focus: ${s.label}"))
        }
    }

    private fun channels() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Focus session", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_DONE, "Focus results", NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun done(title: String, text: String) {
        channels()
        val n = NotificationCompat.Builder(this, CH_DONE).setSmallIcon(R.drawable.ic_notif).setContentTitle(title)
            .setContentText(text).setAutoCancel(true).setContentIntent(openApp()).build()
        getSystemService(NotificationManager::class.java).notify(102, n)
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun action(label: String, act: String) = NotificationCompat.Action(0, label,
        PendingIntent.getForegroundService(this, act.hashCode(), Intent(this, FocusService::class.java).setAction(act),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))

    private fun buildNotification(s: FocusState): Notification {
        val b = NotificationCompat.Builder(this, CH).setSmallIcon(R.drawable.ic_notif).setOngoing(true)
            .setOnlyAlertOnce(true).setContentIntent(openApp())
        when (s.phase) {
            Phase.FOCUS -> b.setContentTitle("Focus: ${s.label}")
                .setContentText(if (s.restricted.isEmpty()) "Session running" else "Session running · ${s.restricted.size} apps restricted")
                .setUsesChronometer(true).setChronometerCountDown(true).setWhen(s.endAt).setShowWhen(true)
                .addAction(action("Pause", ACT_PAUSE)).addAction(action("Finish", ACT_FINISH))
            Phase.PAUSED -> b.setContentTitle("Focus paused: ${s.label}")
                .setContentText("${(s.remainingMs / 60_000).coerceAtLeast(0)} min left")
                .addAction(action("Resume", ACT_RESUME)).addAction(action("Finish", ACT_FINISH))
            Phase.BREAK -> b.setContentTitle("Break time").setContentText("Next session when you're ready")
                .setUsesChronometer(true).setChronometerCountDown(true).setWhen(s.endAt).setShowWhen(true)
                .addAction(action("Skip break", ACT_SKIP_BREAK))
            else -> b.setContentTitle("LIFE OS").setContentText("No active session")
        }
        return b.build()
    }

    override fun onDestroy() { handler.removeCallbacks(tick); super.onDestroy() }
}
