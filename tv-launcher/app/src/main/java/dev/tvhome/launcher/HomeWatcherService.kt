package dev.tvhome.launcher

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/**
 * Fire OS hard-wires Amazon's launcher as the Home app and ignores any other
 * HOME activity, so this service swaps Home Base in when Amazon's home appears.
 *
 * The catch: on Fire OS 8, Amazon's search, Find, Live and app store pages are
 * all tabs inside the same activity as its home screen
 * (com.amazon.tv.launcher/.ui.HomeActivity_vNext). Jumping on every launcher
 * window would make the store and search unusable. So we only jump when the
 * launcher appears because the user wanted to go home:
 *
 *  1. The Home button was just pressed (seen through key-event filtering), or
 *  2. They backed out of / closed a regular app and landed on Amazon's home, or
 *  3. It's the first time the launcher shows after the service starts (boot).
 *
 * If the launcher shows up right after Home Base itself, the Appstore, search,
 * the keyboard or another launcher tab, we leave it alone.
 *
 * It only reads package names of foreground windows and watches for the Home
 * key; it never consumes keys or reads screen content. Enable it with:
 *   adb shell settings put secure enabled_accessibility_services \
 *     dev.tvhome.launcher/dev.tvhome.launcher.HomeWatcherService
 *   adb shell settings put secure accessibility_enabled 1
 */
class HomeWatcherService : AccessibilityService() {

    private var lastLaunch = 0L
    private var homePressedAt = 0L
    private var previousPackage: String? = null
    private var firstLauncherSinceStart = true

    override fun onServiceConnected() {
        firstLauncherSinceStart = true
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_HOME && event.action == KeyEvent.ACTION_UP) {
            homePressedAt = SystemClock.elapsedRealtime()
        }
        return false // never swallow keys
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        val previous = previousPackage
        if (pkg != previous) previousPackage = pkg
        if (pkg !in AMAZON_HOME_PACKAGES) return
        if (pkg == previous) return // moving between Amazon's own tabs

        val now = SystemClock.elapsedRealtime()
        val homePressed = now - homePressedAt < HOME_PRESS_WINDOW_MS
        val cameFromApp = previous != null && isRegularApp(previous)
        val shouldJump = homePressed || cameFromApp || firstLauncherSinceStart
        firstLauncherSinceStart = false
        if (!shouldJump) return

        // Amazon's launcher can fire several events in a row; only react once.
        if (now - lastLaunch < DEBOUNCE_MS) return
        lastLaunch = now
        homePressedAt = 0L

        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        )
    }

    /**
     * An app the user opened to watch something: launchable from a TV home
     * screen, and not one of the Amazon screens that hand off to the launcher.
     */
    private fun isRegularApp(pkg: String): Boolean {
        if (pkg in WATCHING_PACKAGES) return true
        if (pkg == packageName || pkg in PASS_THROUGH_PACKAGES) return false
        val pm = packageManager
        return pm.getLeanbackLaunchIntentForPackage(pkg) != null ||
            pm.getLaunchIntentForPackage(pkg) != null
    }

    override fun onInterrupt() = Unit

    companion object {
        private const val DEBOUNCE_MS = 800L
        private const val HOME_PRESS_WINDOW_MS = 2_000L

        /** Package names of the stock home screen on Fire TV devices. */
        val AMAZON_HOME_PACKAGES = setOf(
            "com.amazon.tv.launcher",
        )

        /** Amazon players that aren't launchable apps but where leaving means "go home" (HDMI/cable). */
        val WATCHING_PACKAGES = setOf(
            "com.amazon.tv.livetv",
            "com.amazon.tv.inputpreference.service", // HDMI input player
        )

        /**
         * Amazon screens that open things *inside* the launcher (store, search,
         * voice, settings). Landing on the launcher after these is not "going home".
         */
        val PASS_THROUGH_PACKAGES = setOf(
            "com.amazon.venezia",          // Appstore
            "com.amazon.tv.settings.v2",   // Settings
            "com.amazon.vizzini",          // Alexa voice overlay
            "com.amazon.alexa.externalmediaplayer.fireos",
        )
    }
}
