package dev.tvhome.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

/** The home screen: clock, then a grid of pinned apps, then All apps and Settings. */
class MainActivity : Activity() {

    private lateinit var grid: RecyclerView
    private lateinit var adapter: TileAdapter
    private lateinit var pins: Pins
    private val idle = Handler(Looper.getMainLooper())
    private val startArt = Runnable { startActivity(Intent(this, ArtActivity::class.java)) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        pins = Pins(this)
        adapter = TileAdapter(onClick = ::open, onMenu = ::showMenu)
        grid = findViewById(R.id.grid)
        grid.layoutManager = GridLayoutManager(this, COLUMNS)
        grid.adapter = adapter
        grid.itemAnimator = null
    }

    override fun onResume() {
        super.onResume()
        refresh()
        resetIdleTimer()
        Weather.showIn(findViewById(R.id.weather))
    }

    override fun onPause() {
        idle.removeCallbacks(startArt)
        super.onPause()
    }

    /** Any button press on Home pushes art mode back by [IDLE_MS]. */
    override fun onUserInteraction() {
        super.onUserInteraction()
        resetIdleTimer()
    }

    private fun resetIdleTimer() {
        idle.removeCallbacks(startArt)
        idle.postDelayed(startArt, IDLE_MS)
    }

    private fun refresh(focusId: String? = null) {
        val installed = Apps.all(this).associateBy { it.packageName }
        val pinned = pins.get().mapNotNull { pkg ->
            installed[pkg]?.let { Tile(it.packageName, it.label, it.image, it.isBanner) }
        }
        val shortcuts = mutableListOf<Tile>()
        if (TvInputs.findHdmi(this, TvInputs.cablePort(this)) != null) {
            shortcuts += Tile(CABLE, getString(R.string.tile_cable, TvInputs.cablePort(this)), getDrawable(R.drawable.ic_tv))
        }
        shortcuts += Tile(ART, getString(R.string.tile_art), getDrawable(R.drawable.ic_art))
        // Amazon's Ambient Experience (photos, art, widgets), on Fire TVs that ship it.
        if (ambientIntent() != null || ambientSettingsIntent() != null) {
            shortcuts += Tile(AMBIENT, getString(R.string.tile_ambient), getDrawable(R.drawable.ic_art))
        }
        shortcuts += Tile(ALL_APPS, getString(R.string.tile_all_apps), getDrawable(R.drawable.ic_grid))
        shortcuts += Tile(WIFI, getString(R.string.tile_wifi), getDrawable(R.drawable.ic_wifi))
        shortcuts += Tile(BLUETOOTH, getString(R.string.tile_bluetooth), getDrawable(R.drawable.ic_bluetooth))
        if (launchIntentFor(AIRPLAY) != null) {
            shortcuts += Tile(AIRPLAY_TILE, getString(R.string.tile_airplay), getDrawable(R.drawable.ic_airplay))
        }
        // Amazon's store and home only exist on Fire TV; hide the tiles elsewhere.
        if (appStoreIntent() != null) {
            shortcuts += Tile(APP_STORE, getString(R.string.tile_app_store), getDrawable(R.drawable.ic_store))
        }
        if (amazonHomeIntent() != null) {
            shortcuts += Tile(AMAZON_HOME, getString(R.string.tile_amazon_home), getDrawable(R.drawable.ic_launcher))
        }
        shortcuts += Tile(SETTINGS, getString(R.string.tile_settings), getDrawable(R.drawable.ic_settings))
        adapter.tiles = pinned + shortcuts
        val focusIndex = focusId?.let { id -> adapter.tiles.indexOfFirst { it.id == id } } ?: 0
        grid.post {
            grid.scrollToPosition(focusIndex.coerceAtLeast(0))
            grid.post { grid.findViewHolderForAdapterPosition(focusIndex.coerceAtLeast(0))?.itemView?.requestFocus() }
        }
    }

    private fun open(tile: Tile) {
        when (tile.id) {
            ART -> startActivity(Intent(this, ArtActivity::class.java))
            AMBIENT -> openAmbient(ambientIntent() ?: ambientSettingsIntent())
            ALL_APPS -> startActivity(Intent(this, AppPickerActivity::class.java))
            SETTINGS -> startActivity(Intent(Settings.ACTION_SETTINGS))
            CABLE -> startActivity(Intent(this, CableActivity::class.java))
            AIRPLAY_TILE -> launchIntentFor(AIRPLAY)?.let(::startActivity)
            WIFI -> openSettings(Settings.ACTION_WIFI_SETTINGS)
            // Fire OS has no BLUETOOTH_SETTINGS page; headphones pair under Controllers & Bluetooth.
            BLUETOOTH -> openSettings(Settings.ACTION_BLUETOOTH_SETTINGS, "android.settings.CONTROLLERS_SETTINGS")
            APP_STORE -> appStoreIntent()?.let {
                HomeWatcherService.allowAmazonFor()
                startActivity(it)
            }
            AMAZON_HOME -> amazonHomeIntent()?.let {
                HomeWatcherService.allowAmazonFor()
                startActivity(it)
            }
            else -> if (!Apps.launch(this, tile.id)) {
                Toast.makeText(this, R.string.app_missing, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showMenu(tile: Tile) {
        if (tile.id == CABLE) {
            showCablePortMenu()
            return
        }
        // Hold Select (or ☰) on Ambient opens Amazon's Ambient settings.
        if (tile.id == AMBIENT) return openAmbient(ambientSettingsIntent())
        if (tile.id.startsWith("__")) return
        val actions = arrayOf(
            getString(R.string.menu_move_left),
            getString(R.string.menu_move_right),
            getString(R.string.menu_remove),
        )
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.menu_title, tile.label))
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> pins.move(tile.id, -1)
                    1 -> pins.move(tile.id, +1)
                    2 -> pins.toggle(tile.id)
                }
                refresh(focusId = if (which == 2) null else tile.id)
            }
            .show()
    }

    /** Lets you pick which HDMI port the Cable tile switches to. */
    private fun showCablePortMenu() {
        val ports = TvInputs.hdmiPorts(this)
        if (ports.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle(R.string.cable_port_title)
            .setItems(ports.map { "HDMI $it" }.toTypedArray()) { _, which ->
                TvInputs.setCablePort(this, ports[which])
                refresh(focusId = CABLE)
            }
            .show()
    }

    /** Opens a specific settings page, or the main Settings if this device doesn't have it. */
    private fun openSettings(vararg actions: String) {
        val intent = actions.map { Intent(it) }.firstOrNull { it.resolveActivity(packageManager) != null }
            ?: Intent(Settings.ACTION_SETTINGS)
        try {
            startActivity(intent)
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun appStoreIntent(): Intent? = launchIntentFor(AMAZON_APPSTORE)

    private fun ambientIntent(): Intent? = resolved(Intent(AMBIENT_LAUNCH_ACTION))
    private fun ambientSettingsIntent(): Intent? = resolved(Intent(AMBIENT_SETTINGS_ACTION))

    private fun resolved(intent: Intent): Intent? =
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).takeIf { it.resolveActivity(packageManager) != null }

    private fun openAmbient(intent: Intent?) {
        try {
            startActivity(intent ?: return)
        } catch (e: Exception) {
            Toast.makeText(this, R.string.ambient_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchIntentFor(pkg: String): Intent? =
        packageManager.getLeanbackLaunchIntentForPackage(pkg)
            ?: packageManager.getLaunchIntentForPackage(pkg)

    /** Amazon's own home (search, Live, Find). The watcher leaves it alone when opened from here. */
    private fun amazonHomeIntent(): Intent? {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .setPackage(HomeWatcherService.AMAZON_HOME_PACKAGES.first())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (intent.resolveActivity(packageManager) != null) intent else null
    }

    /** This is the home screen, so Back has nowhere to go. */
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // Intentionally empty.
    }

    companion object {
        const val COLUMNS = 5
        /** How long Home Base sits untouched before switching to art mode. */
        const val IDLE_MS = 3L * 60 * 1000
        private const val ART = "__art__"
        private const val AMBIENT = "__ambient__"
        private const val AMBIENT_LAUNCH_ACTION = "com.amazon.screensaver.LAUNCH_AMBIENT"
        private const val AMBIENT_SETTINGS_ACTION = "com.amazon.tv.ftvambient.action.SETTINGS"
        private const val ALL_APPS = "__all_apps__"
        private const val SETTINGS = "__settings__"
        private const val APP_STORE = "__app_store__"
        private const val WIFI = "__wifi__"
        private const val CABLE = "__cable__"
        private const val BLUETOOTH = "__bluetooth__"
        private const val AMAZON_HOME = "__amazon_home__"
        private const val AMAZON_APPSTORE = "com.amazon.venezia"
        private const val AIRPLAY_TILE = "__airplay__"
        private const val AIRPLAY = "com.apple.airplay.amazon.airplay" // Apple's AirPlay for Fire TV
    }
}
