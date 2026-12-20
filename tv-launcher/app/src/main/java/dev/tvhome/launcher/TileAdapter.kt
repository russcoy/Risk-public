package dev.tvhome.launcher

import android.graphics.drawable.Drawable
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

/** Something that can sit in the grid: an app, or one of our built-in shortcuts. */
data class Tile(
    val id: String,
    val label: String,
    val image: Drawable?,
    val isBanner: Boolean = false,
    val starred: Boolean = false,
)

/**
 * Grid adapter shared by the home screen and the app picker.
 * Select = [onClick]. Holding Select, or the ☰ Menu button, = [onMenu].
 */
class TileAdapter(
    private val onClick: (Tile) -> Unit,
    private val onMenu: (Tile) -> Unit,
) : RecyclerView.Adapter<TileAdapter.Holder>() {

    var tiles: List<Tile> = emptyList()
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val image: ImageView = view.findViewById(R.id.image)
        val label: TextView = view.findViewById(R.id.label)
        val star: TextView = view.findViewById(R.id.star)
    }

    override fun getItemCount() = tiles.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_tile, parent, false)
        view.setOnFocusChangeListener { v, hasFocus ->
            val scale = if (hasFocus) 1.08f else 1f
            v.animate().scaleX(scale).scaleY(scale).setDuration(120).start()
            v.elevation = if (hasFocus) 8f else 0f
        }
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val tile = tiles[position]
        holder.label.text = tile.label
        holder.image.setImageDrawable(tile.image)
        // Banners fill the tile; square icons get some breathing room.
        val pad = if (tile.isBanner) 0 else (holder.itemView.resources.displayMetrics.density * 14).toInt()
        holder.image.setPadding(pad, pad, pad, pad)
        holder.star.visibility = if (tile.starred) View.VISIBLE else View.GONE
        holder.itemView.contentDescription = tile.label
        holder.itemView.setOnClickListener { onClick(tile) }
        holder.itemView.setOnLongClickListener { onMenu(tile); true }
        holder.itemView.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_MENU && event.action == KeyEvent.ACTION_UP) {
                onMenu(tile); true
            } else {
                false
            }
        }
    }
}
