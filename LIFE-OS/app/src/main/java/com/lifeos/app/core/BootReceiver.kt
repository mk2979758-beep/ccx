package com.lifeos.app.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** After a restart, resume (or finalise) a focus session that was still recorded as active. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Intent.ACTION_BOOT_COMPLETED && FocusStore.read(c).phase != Phase.IDLE) {
            FocusService.send(c, null)
        }
    }
}
