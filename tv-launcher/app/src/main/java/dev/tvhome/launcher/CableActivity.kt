package dev.tvhome.launcher

import android.app.Activity
import android.content.Intent
import android.media.tv.TvContract
import android.media.tv.TvView
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import android.widget.Toast

/**
 * Full-screen view of an HDMI input (the cable box), shown inside Home Base.
 *
 * Fire OS only lets Amazon's own apps open its HDMI player directly
 * (com.amazon.tv.permission.TUNE_INPUT is signature|privileged), so we tune the
 * input ourselves with the standard TvView API. If the TV refuses or no picture
 * arrives, we fall back to Amazon's home screen (its Inputs row) with a hint.
 * Back or Home leaves.
 */
class CableActivity : Activity() {

    private lateinit var tvView: TvView
    private val handler = Handler(Looper.getMainLooper())
    private var gotPicture = false
    private val fallback = Runnable { if (!gotPicture) openInputsScreen() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tvView = TvView(this)
        setContentView(tvView)

        val input = TvInputs.findHdmi(this, TvInputs.cablePort(this))
        if (input == null) {
            openInputsScreen()
            return
        }
        tvView.setCallback(object : TvView.TvInputCallback() {
            override fun onVideoAvailable(inputId: String) {
                gotPicture = true
            }

            override fun onConnectionFailed(inputId: String) {
                Log.w(TAG, "Connection to $inputId failed")
                openInputsScreen()
            }

            override fun onDisconnected(inputId: String) {
                Log.w(TAG, "Disconnected from $inputId")
                if (!gotPicture) openInputsScreen()
            }
        })
        try {
            tvView.tune(input.id, TvContract.buildChannelUriForPassthroughInput(input.id))
        } catch (e: Exception) {
            Log.w(TAG, "tune failed", e)
            openInputsScreen()
            return
        }
        handler.postDelayed(fallback, PICTURE_TIMEOUT_MS)
    }

    private fun openInputsScreen() {
        handler.removeCallbacks(fallback)
        if (isFinishing) return
        // Amazon's Inputs screen needs a privileged permission, so go to Amazon's
        // home instead, which has an Inputs row. The watcher leaves it alone because
        // we opened it.
        Toast.makeText(this, getString(R.string.cable_fallback, TvInputs.cablePort(this)), Toast.LENGTH_LONG).show()
        val amazonHome = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .setPackage(HomeWatcherService.AMAZON_HOME_PACKAGES.first())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            HomeWatcherService.allowAmazonFor()
            startActivity(amazonHome)
        } catch (e: Exception) {
            Log.w(TAG, "Could not open Amazon home", e)
        }
        finish()
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            finish()
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onStop() {
        super.onStop()
        // Release the input when leaving so the tuner/HDMI isn't held in the background.
        handler.removeCallbacks(fallback)
        tvView.reset()
        finish()
    }

    companion object {
        private const val TAG = "HomeBaseCable"
        private const val PICTURE_TIMEOUT_MS = 6_000L
    }
}
