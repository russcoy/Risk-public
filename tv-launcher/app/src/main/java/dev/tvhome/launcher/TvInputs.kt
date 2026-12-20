package dev.tvhome.launcher

import android.content.Context
import android.content.Intent
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager

/** Switching the TV to one of its HDMI inputs (e.g. a cable box). */
object TvInputs {

    /** Default HDMI port for the Cable tile. Change it on the TV: hold Select on the tile. */
    const val DEFAULT_CABLE_PORT = 3

    fun cablePort(context: Context): Int =
        context.getSharedPreferences("inputs", Context.MODE_PRIVATE).getInt("cable_port", DEFAULT_CABLE_PORT)

    fun setCablePort(context: Context, port: Int) {
        context.getSharedPreferences("inputs", Context.MODE_PRIVATE).edit().putInt("cable_port", port).apply()
    }

    /** HDMI port numbers this TV has, e.g. [1, 2, 3, 4]. */
    fun hdmiPorts(context: Context): List<Int> = (1..4).filter { findHdmi(context, it) != null }

    /**
     * Finds the input for HDMI [port]: by the MediaTek id pattern, then a
     * label like "HDMI 1", then the Nth HDMI input in the list.
     */
    fun findHdmi(context: Context, port: Int): TvInputInfo? {
        val tim = context.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager ?: return null
        val hdmi = try {
            tim.tvInputList.filter { it.type == TvInputInfo.TYPE_HDMI && it.parentId == null }
        } catch (e: Exception) {
            return null
        }
        if (hdmi.isEmpty()) return null
        // MediaTek-based Fire TVs (Hisense, Toshiba, Insignia): HDMI n is ".../HdmiInputService/HW(n+1)".
        return hdmi.firstOrNull { it.id.contains("HdmiInputService") && it.id.endsWith("/HW${port + 1}") }
            ?: hdmi.firstOrNull { info ->
                val label = info.loadLabel(context).toString()
                Regex("""HDMI\s*$port\b""", RegexOption.IGNORE_CASE).containsMatchIn(label)
            }
            ?: hdmi.sortedBy { it.id }.getOrNull(port - 1)
    }

    fun switchIntent(input: TvInputInfo): Intent =
        Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(input.id))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
