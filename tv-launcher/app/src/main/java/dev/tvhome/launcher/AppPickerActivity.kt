package dev.tvhome.launcher

import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * Every installed app. Select opens it; hold Select (or press ☰) to pin or
 * unpin it on the home screen. Pinned apps show a star.
 */
class AppPickerActivity : Activity() {

    private lateinit var pins: Pins
    private lateinit var adapter: TileAdapter
    private lateinit var grid: RecyclerView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_picker)
        pins = Pins(this)
        adapter = TileAdapter(
            onClick = { tile ->
                if (!Apps.launch(this, tile.id)) {
                    Toast.makeText(this, R.string.app_missing, Toast.LENGTH_SHORT).show()
                }
            },
            onMenu = { tile ->
                pins.toggle(tile.id)
                val index = adapter.tiles.indexOf(tile)
                adapter.tiles = adapter.tiles.map {
                    if (it.id == tile.id) it.copy(starred = !it.starred) else it
                }
                grid.post { grid.findViewHolderForAdapterPosition(index)?.itemView?.requestFocus() }
            },
        )
        grid = findViewById(R.id.grid)
        grid.layoutManager = GridLayoutManager(this, MainActivity.COLUMNS)
        grid.adapter = adapter
        grid.itemAnimator = null
    }

    override fun onResume() {
        super.onResume()
        val pinned = pins.get().toSet()
        adapter.tiles = Apps.all(this).map {
            Tile(it.packageName, it.label, it.image, it.isBanner, starred = it.packageName in pinned)
        }
        grid.post { grid.getChildAt(0)?.requestFocus() }
    }
}
