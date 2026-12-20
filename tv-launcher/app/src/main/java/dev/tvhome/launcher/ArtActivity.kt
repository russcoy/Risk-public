package dev.tvhome.launcher

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager

/**
 * Art mode: full-screen public-domain paintings, like a "frame" TV.
 * Opens from the Art tile, or by itself after Home Base sits idle.
 *
 * Remote: ◀ ▶ previous/next painting, Select shows/hides the caption,
 * any other button returns to Home Base.
 */
class ArtActivity : Activity() {

    private lateinit var show: ArtShow
    private val handler = Handler(Looper.getMainLooper())
    /** After [MAX_ON_MS] with nobody touching the remote, let the TV go to sleep as usual. */
    private val allowSleep = Runnable { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.art_show)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        show = ArtShow(findViewById(R.id.art_root))
    }

    override fun onResume() {
        super.onResume()
        show.start()
        keepAwake()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        keepAwake()
    }

    private fun keepAwake() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        handler.removeCallbacks(allowSleep)
        handler.postDelayed(allowSleep, MAX_ON_MS)
    }

    override fun onPause() {
        show.stop()
        handler.removeCallbacks(allowSleep)
        super.onPause()
    }

    override fun onDestroy() {
        show.release()
        super.onDestroy()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_NEXT -> { show.next(); true }
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { show.previous(); true }
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { show.toggleCaption(); true }
        // Let the TV handle volume and mute itself.
        KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE -> super.onKeyDown(keyCode, event)
        else -> { finish(); true }
    }

    companion object {
        const val MAX_ON_MS = 4L * 60 * 60 * 1000
    }
}
