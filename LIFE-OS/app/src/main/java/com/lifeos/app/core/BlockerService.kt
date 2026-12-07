package com.lifeos.app.core

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent

/** Opt-in accessibility service. It only looks at the package name of the window that just
 *  opened (never screen content) and only acts while a FOCUS session is running and the app
 *  is on the list the user chose. Android may let users or the system bypass or stop an
 *  accessibility service, so this is a best-effort guard and not a hard lock. */
class BlockerService : AccessibilityService() {
    private var last = 0L

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e == null || e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg == packageName) return
        val s = FocusStore.read(this)
        if (s.phase != Phase.FOCUS || pkg !in s.restricted) return
        val now = SystemClock.elapsedRealtime()
        if (now - last < 1500) return
        last = now
        startActivity(Intent(this, BlockActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra("pkg", pkg))
    }

    override fun onInterrupt() {}
}
