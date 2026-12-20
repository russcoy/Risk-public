package dev.tvhome.launcher

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/**
 * Fire OS hard-wires Amazon's launcher as the Home app and ignores any other
 * HOME activity, so this service swaps Home Base in when Amazon's home appears.
 *
 * The catch: on Fire OS 8, Amazon's search, Find, Live and app store pages are
 * all tabs inside the same activity as its home screen
 * (com.amazon.tv.launcher/.ui.HomeActivity_vNext). Jumping on every launcher
 * window would make the store and search unusable. So when Amazon's launcher
 * comes to the front we jump to Home Base, *unless*:
 *
 *  - Home Base itself just opened Amazon's home or store on purpose
 *    ([allowAmazonFor]), or
 *  - it came straight from the Appstore, voice search or the keyboard
 *    ([PASS_THROUGH_PACKAGES]), i.e. the user is browsing Amazon.
 *
 * Moving between Amazon's own tabs doesn't fire a new event, so it's left alone.
 * A Home key press (when Fire OS lets us see it) or boot always jumps.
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
        if (event.keyCode == KeyEvent.KEYCODE_HOME) {
            Log.d(TAG, "Home key action=${event.action}")
            homePressedAt = SystemClock.elapsedRealtime()
            allowAmazonUntil = 0L
            // Already on Amazon's home: no new window event will come, so jump now.
            if (event.action == KeyEvent.ACTION_UP && previousPackage in AMAZON_HOME_PACKAGES) {
                openHomeBase(homePressedAt)
            }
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
        val openedOnPurpose = now < allowAmazonUntil
        // Amazon's launcher showing up right after its store, voice search or the
        // on-screen keyboard means the user is browsing Amazon, not going home.
        val cameFromAmazonFlow = previous != null && previous in PASS_THROUGH_PACKAGES
        val shouldJump = homePressed ||
            firstLauncherSinceStart ||
            (!openedOnPurpose && !cameFromAmazonFlow)
        Log.d(TAG, "launcher shown: previous=$previous homePressed=$homePressed " +
            "onPurpose=$openedOnPurpose amazonFlow=$cameFromAmazonFlow first=$firstLauncherSinceStart -> jump=$shouldJump")
        firstLauncherSinceStart = false
        if (!shouldJump) return

        openHomeBase(now)
    }

    private fun openHomeBase(now: Long) {
        // Amazon's launcher can fire several events in a row; only react once.
        if (now - lastLaunch < DEBOUNCE_MS) return
        lastLaunch = now
        homePressedAt = 0L
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        )
    }

    override fun onInterrupt() = Unit

    companion object {
        private const val DEBOUNCE_MS = 800L
        private const val HOME_PRESS_WINDOW_MS = 2_000L

        /** Package names of the stock home screen on Fire TV devices. */
        val AMAZON_HOME_PACKAGES = setOf(
            "com.amazon.tv.launcher",
        )

        /**
         * Amazon screens that open things *inside* the launcher (store, voice
         * search, keyboard). Landing on the launcher after these is not "going home".
         */
        val PASS_THROUGH_PACKAGES = setOf(
            "com.amazon.venezia",          // Appstore
            "com.amazon.vizzini",          // Alexa voice overlay / voice search
            "com.amazon.alexa.externalmediaplayer.fireos",
            "com.amazon.tv.ime",           // on-screen keyboard
            "com.amazon.tv.keyboard",
        )

        /** Set by Home Base when it opens Amazon's home/store on purpose. */
        @Volatile
        var allowAmazonUntil = 0L

        fun allowAmazonFor(ms: Long = 60_000L) {
            allowAmazonUntil = SystemClock.elapsedRealtime() + ms
        }

        private const val TAG = "HomeWatcher"
    }
}
