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
        adapter.tiles = pinned + listOf(
            Tile(ART, getString(R.string.tile_art), getDrawable(R.drawable.ic_art)),
            Tile(ALL_APPS, getString(R.string.tile_all_apps), getDrawable(R.drawable.ic_grid)),
            Tile(SETTINGS, getString(R.string.tile_settings), getDrawable(R.drawable.ic_settings)),
        )
        val focusIndex = focusId?.let { id -> adapter.tiles.indexOfFirst { it.id == id } } ?: 0
        grid.post {
            grid.scrollToPosition(focusIndex.coerceAtLeast(0))
            grid.post { grid.findViewHolderForAdapterPosition(focusIndex.coerceAtLeast(0))?.itemView?.requestFocus() }
        }
    }

    private fun open(tile: Tile) {
        when (tile.id) {
            ART -> startActivity(Intent(this, ArtActivity::class.java))
            ALL_APPS -> startActivity(Intent(this, AppPickerActivity::class.java))
            SETTINGS -> startActivity(Intent(Settings.ACTION_SETTINGS))
            else -> if (!Apps.launch(this, tile.id)) {
                Toast.makeText(this, R.string.app_missing, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showMenu(tile: Tile) {
        if (tile.id == ART || tile.id == ALL_APPS || tile.id == SETTINGS) return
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
        private const val ALL_APPS = "__all_apps__"
        private const val SETTINGS = "__settings__"
    }
}
