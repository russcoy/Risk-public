package dev.tvhome.launcher

import android.content.Context

/**
 * The ordered list of apps pinned to the home screen, saved in SharedPreferences.
 * Edit DEFAULT_PINS to change what a fresh install starts with.
 */
class Pins(private val context: Context) {

    private val prefs = context.getSharedPreferences("pins", Context.MODE_PRIVATE)

    fun get(): List<String> {
        val saved = prefs.getString(KEY, null)
        if (saved != null) return saved.split(',').filter { it.isNotBlank() }
        // First run: pin whichever of the usual streaming apps are installed.
        val pm = context.packageManager
        val seeded = DEFAULT_PINS.filter { Apps.isInstalled(pm, it) }
        set(seeded)
        return seeded
    }

    fun set(packages: List<String>) {
        prefs.edit().putString(KEY, packages.joinToString(",")).apply()
    }

    fun contains(pkg: String) = pkg in get()

    fun toggle(pkg: String) {
        val list = get().toMutableList()
        if (!list.remove(pkg)) list.add(pkg)
        set(list)
    }

    fun move(pkg: String, delta: Int) {
        val list = get().toMutableList()
        val from = list.indexOf(pkg)
        if (from < 0) return
        val to = (from + delta).coerceIn(0, list.lastIndex)
        list.removeAt(from)
        list.add(to, pkg)
        set(list)
    }

    companion object {
        private const val KEY = "packages"

        val DEFAULT_PINS = listOf(
            "com.netflix.ninja",            // Netflix (Fire TV build)
            "org.smarttube.stable",         // SmartTube (ad-free YouTube, sideloaded)
            "com.amazon.firetv.youtube.tv", // YouTube (Fire TV build)
            "com.google.android.youtube.tv",// YouTube (Android TV build)
            "com.amazon.firebat",           // Prime Video (built into Fire OS)
            "com.dazn",                     // DAZN
            "com.disney.disneyplus",        // Disney+
            "com.hulu.plus",                // Hulu
            "com.wbd.stream",               // Max
            "com.plexapp.android",          // Plex
            "com.spotify.tv.android",       // Spotify
        )
    }
}
