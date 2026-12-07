package com.lifeos.app.core

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.*
import com.lifeos.app.R
import com.lifeos.app.data.Goal
import java.util.concurrent.TimeUnit

class ReminderWorker(c: Context, p: WorkerParameters) : Worker(c, p) {
    override fun doWork(): Result {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("reminders", "Goal reminders", NotificationManager.IMPORTANCE_DEFAULT))
        val title = inputData.getString("title") ?: "Goal"
        val min = inputData.getInt("min", 0)
        val n = NotificationCompat.Builder(applicationContext, "reminders").setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("Goal reminder: $title")
            .setContentText(if (min >= 60) "Due in ${min / 60} hr" else "Due in $min min").setAutoCancel(true).build()
        nm.notify((System.currentTimeMillis() % 100000).toInt() + 1000, n)
        return Result.success()
    }
}

object Reminders {
    fun schedule(c: Context, g: Goal) {
        cancel(c, g.id)
        if (g.reminderMin <= 0 || g.status != "ACTIVE") return
        val delay = g.targetAt - g.reminderMin * 60_000L - System.currentTimeMillis()
        if (delay <= 0) return
        val req = OneTimeWorkRequestBuilder<ReminderWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf("title" to g.name, "min" to g.reminderMin)).build()
        WorkManager.getInstance(c).enqueueUniqueWork("goal_${g.id}", ExistingWorkPolicy.REPLACE, req)
    }
    fun cancel(c: Context, id: Long) { WorkManager.getInstance(c).cancelUniqueWork("goal_$id") }
    fun cancelAll(c: Context) { WorkManager.getInstance(c).cancelAllWork() }
}
