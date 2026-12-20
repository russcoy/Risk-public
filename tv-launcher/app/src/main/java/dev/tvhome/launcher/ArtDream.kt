package dev.tvhome.launcher

import android.service.dreams.DreamService

/**
 * The same art show as a system screensaver, so it can also appear when the TV
 * idles inside other apps (if Fire OS lets a third-party screensaver run). Turn on with:
 *   adb shell settings put secure screensaver_components dev.tvhome.launcher/.ArtDream
 */
class ArtDream : DreamService() {

    private var show: ArtShow? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false // any button wakes the TV back up
        isFullscreen = true
        setContentView(R.layout.art_show)
        show = ArtShow(findViewById(R.id.art_root))
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        show?.start()
    }

    override fun onDreamingStopped() {
        show?.stop()
        super.onDreamingStopped()
    }

    override fun onDetachedFromWindow() {
        show?.release()
        show = null
        super.onDetachedFromWindow()
    }
}
