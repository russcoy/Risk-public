package dev.tvhome.launcher

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import java.util.concurrent.Executors

/**
 * Drives the art_show layout: loads the playlist, cross-fades to a new painting
 * every [INTERVAL_MS], and briefly shows a museum-style caption for each one.
 * Shared by [ArtActivity] (art mode from Home Base) and [ArtDream] (screensaver).
 */
class ArtShow(private val root: View) {

    private val context = root.context
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()

    private var front: ImageView = root.findViewById(R.id.art_a)
    private var back: ImageView = root.findViewById(R.id.art_b)
    private val caption: View = root.findViewById(R.id.art_caption)
    private val title: TextView = root.findViewById(R.id.art_title)
    private val byline: TextView = root.findViewById(R.id.art_byline)
    private val status: TextView = root.findViewById(R.id.art_status)
    private val ambient: View = root.findViewById(R.id.art_ambient)
    private var ambientLeft = true
    private val weather: TextView = root.findViewById<TextView>(R.id.art_weather).apply { visibility = View.VISIBLE }

    private var playlist: List<Artwork> = emptyList()
    private var index = -1
    /** Bumped on every stop/skip so late callbacks from older loads are ignored. */
    private var generation = 0
    private var running = false

    private val advance = Runnable { step(+1) }
    private val hideCaption = Runnable { caption.animate().alpha(0f).setDuration(FADE_MS).start() }

    fun start() {
        if (running) return
        running = true
        val gen = ++generation
        status.setText(R.string.art_loading)
        status.visibility = View.VISIBLE
        worker.execute {
            val list = ArtSource.artworks(context)
            main.post {
                if (gen != generation) return@post
                playlist = list
                if (list.isEmpty()) {
                    status.setText(R.string.art_offline)
                    main.postDelayed({ if (gen == generation) { running = false; start() } }, RETRY_MS)
                } else {
                    step(+1)
                }
            }
        }
    }

    fun stop() {
        running = false
        generation++
        main.removeCallbacksAndMessages(null)
    }

    fun release() {
        stop()
        worker.shutdownNow()
    }

    fun next() = step(+1)
    fun previous() = step(-1)

    /** Select on the remote: show the caption again, or hide it if it is showing. */
    fun toggleCaption() {
        main.removeCallbacks(hideCaption)
        if (caption.alpha > 0.5f) {
            hideCaption.run()
        } else {
            caption.animate().alpha(1f).setDuration(FADE_MS).start()
            main.postDelayed(hideCaption, CAPTION_MS)
        }
    }

    private fun step(delta: Int, attempts: Int = 0) {
        if (playlist.isEmpty() || !running) return
        main.removeCallbacks(advance)
        val gen = ++generation
        index = Math.floorMod(index + delta, playlist.size)
        val art = playlist[index]
        val next = playlist[Math.floorMod(index + 1, playlist.size)]
        val metrics = context.resources.displayMetrics
        worker.execute {
            val bitmap = ArtSource.image(context, art, metrics.widthPixels, metrics.heightPixels)
            main.post {
                if (gen != generation) return@post
                if (bitmap == null) {
                    // Skip paintings that fail to download; give up after a lap.
                    if (attempts < playlist.size.coerceAtMost(10)) {
                        step(if (delta == 0) 1 else delta, attempts + 1)
                    } else {
                        status.setText(R.string.art_offline)
                        status.visibility = View.VISIBLE
                        main.postDelayed(advance, RETRY_MS)
                    }
                    return@post
                }
                show(art, bitmap)
                main.postDelayed(advance, INTERVAL_MS)
            }
            // Warm the cache for the next painting so the change is instant.
            ArtSource.image(context, next, metrics.widthPixels, metrics.heightPixels)
        }
    }

    private fun show(art: Artwork, bitmap: Bitmap) {
        status.visibility = View.GONE
        back.setImageBitmap(bitmap)
        back.alpha = 0f
        back.animate().alpha(1f).setDuration(CROSSFADE_MS).start()
        val old = front
        old.animate().alpha(0f).setDuration(CROSSFADE_MS).withEndAction { old.setImageDrawable(null) }.start()
        front = back
        back = old
        front.bringToFront()
        caption.bringToFront()
        ambient.bringToFront()
        status.bringToFront()
        moveAmbient()
        Weather.showIn(weather) // cached line now, refreshed if older than 30 min

        title.text = art.title
        byline.text = listOf(art.artist, art.date).filter { it.isNotBlank() }.joinToString(", ")
        byline.visibility = if (byline.text.isNullOrBlank()) View.GONE else View.VISIBLE
        main.removeCallbacks(hideCaption)
        caption.animate().alpha(1f).setDuration(FADE_MS).start()
        main.postDelayed(hideCaption, CAPTION_MS)
    }

    /** Fade the clock out, swap it to the other top corner, fade it back in. */
    private fun moveAmbient() {
        ambient.animate().alpha(0f).setDuration(FADE_MS).withEndAction {
            ambientLeft = !ambientLeft
            val lp = ambient.layoutParams as FrameLayout.LayoutParams
            lp.gravity = Gravity.TOP or if (ambientLeft) Gravity.START else Gravity.END
            ambient.layoutParams = lp
            (ambient as android.widget.LinearLayout).gravity = if (ambientLeft) Gravity.START else Gravity.END
            ambient.animate().alpha(1f).setDuration(FADE_MS).start()
        }.start()
    }

    companion object {
        const val INTERVAL_MS = 3L * 60 * 1000
        private const val CAPTION_MS = 12_000L
        private const val CROSSFADE_MS = 2_000L
        private const val FADE_MS = 800L
        private const val RETRY_MS = 60_000L
    }
}
