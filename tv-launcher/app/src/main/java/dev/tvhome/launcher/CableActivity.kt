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

/**
 * Full-screen view of an HDMI input (the cable box), shown inside Home Base.
 *
 * Fire OS only lets Amazon's own apps open its HDMI player directly
 * (com.amazon.tv.permission.TUNE_INPUT is signature|privileged), so we tune the
 * input ourselves with the standard TvView API. If the TV refuses or no picture
 * arrives, we fall back to Amazon's Inputs screen so you're one click away.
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
        val inputs = Intent(AMAZON_INPUTS_ACTION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(
                if (inputs.resolveActivity(packageManager) != null) inputs
                else Intent(android.provider.Settings.ACTION_SETTINGS)
            )
        } catch (e: Exception) {
            Log.w(TAG, "Could not open Inputs screen", e)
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
        const val AMAZON_INPUTS_ACTION = "com.amazon.tv.inputpreference.action.LAUNCH_INPUTS"
    }
}
