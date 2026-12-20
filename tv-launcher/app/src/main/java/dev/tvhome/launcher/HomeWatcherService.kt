package dev.tvhome.launcher

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent

/**
 * Fire OS hard-wires Amazon's launcher as the Home app and ignores any other
 * HOME activity. Since a regular app cannot change that, this service watches
 * which window comes to the front. When it is Amazon's home screen (after the
 * Home button, a reboot, or backing out of an app) it opens ours on top.
 *
 * It only reads the package name of the foreground window. Enable it with:
 *   adb shell settings put secure enabled_accessibility_services \
 *     dev.tvhome.launcher/dev.tvhome.launcher.HomeWatcherService
 *   adb shell settings put secure accessibility_enabled 1
 */
class HomeWatcherService : AccessibilityService() {

    private var lastLaunch = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg !in AMAZON_HOME_PACKAGES) return

        // Amazon's launcher can fire several events in a row; only react once.
        val now = SystemClock.elapsedRealtime()
        if (now - lastLaunch < DEBOUNCE_MS) return
        lastLaunch = now

        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        )
    }

    override fun onInterrupt() = Unit

    companion object {
        private const val DEBOUNCE_MS = 800L

        /** Package names of the stock home screen on Fire TV devices. */
        val AMAZON_HOME_PACKAGES = setOf(
            "com.amazon.tv.launcher",
        )
    }
}
