package su.bvgm.ui.favourites

import android.os.Bundle
import android.view.ContextMenu
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.core.view.WindowCompat
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import kotlinx.coroutines.launch
import su.bvgm.BvgmApplication
import su.bvgm.R
import su.bvgm.data.db.FavouriteEntity
import su.bvgm.databinding.ActivityFavouritesBinding

class FavouritesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityFavouritesBinding
    private val repo by lazy { (application as BvgmApplication).repository }
    private lateinit var adapter: FavouritesAdapter
    private var contextTarget: FavouriteEntity? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityFavouritesBinding.inflate(layoutInflater)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.favourites)

        adapter = FavouritesAdapter(
            onPlay = { fav -> playFavourite(fav) },
            onLongPress = { fav, view ->
                contextTarget = fav
                registerForContextMenu(view)
                openContextMenu(view)
            }
        )
        binding.rvFavourites.layoutManager = LinearLayoutManager(this)
        binding.rvFavourites.adapter = adapter

        lifecycleScope.launch {
            repo.getFavourites().collect { list ->
                adapter.submitList(list)
                binding.tvEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
            }
        }
    }

    override fun onCreateContextMenu(menu: ContextMenu, v: View, menuInfo: ContextMenu.ContextMenuInfo?) {
        super.onCreateContextMenu(menu, v, menuInfo)
        menuInflater.inflate(R.menu.context_favourites_item, menu)
    }

    override fun onContextItemSelected(item: MenuItem): Boolean {
        val target = contextTarget ?: return false
        return when (item.itemId) {
            R.id.ctx_add_to_queue -> {
                lifecycleScope.launch {
                    repo.addFavouriteToQueue(target)
                    Toast.makeText(this@FavouritesActivity, R.string.added_to_queue, Toast.LENGTH_SHORT).show()
                }
                true
            }
            R.id.ctx_remove_from_favourites -> {
                lifecycleScope.launch { repo.removeFavourite(target.id) }
                true
            }
            else -> super.onContextItemSelected(item)
        }
    }

    private fun playFavourite(fav: FavouriteEntity) {
        Toast.makeText(this, getString(R.string.playing, fav.title), Toast.LENGTH_SHORT).show()
        // Delegate to PlayerViewModel via shared state or broadcast
    }

    override fun onSupportNavigateUp(): Boolean { onBackPressedDispatcher.onBackPressed(); return true }
}

// ── Adapter ───────────────────────────────────────────────────────────────────

class FavouritesAdapter(
    private val onPlay: (FavouriteEntity) -> Unit,
    private val onLongPress: (FavouriteEntity, View) -> Unit
) : androidx.recyclerview.widget.ListAdapter<FavouriteEntity,
        FavouritesAdapter.VH>(object : androidx.recyclerview.widget.DiffUtil.ItemCallback<FavouriteEntity>() {
    override fun areItemsTheSame(a: FavouriteEntity, b: FavouriteEntity) = a.id == b.id
    override fun areContentsTheSame(a: FavouriteEntity, b: FavouriteEntity) = a == b
}) {
    inner class VH(v: View) : androidx.recyclerview.widget.RecyclerView.ViewHolder(v) {
        val title: android.widget.TextView = v.findViewById(R.id.tvTitle)
        val sub: android.widget.TextView = v.findViewById(R.id.tvTeaser)
        val badge: android.widget.TextView = v.findViewById(R.id.tvBadge)
    }

    override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int) =
        VH(android.view.LayoutInflater.from(parent.context).inflate(R.layout.item_media_file, parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val fav = getItem(position)
        holder.title.text = fav.title
        holder.sub.text = if (fav.isCollection) holder.itemView.context.getString(R.string.collection)
        else formatMs(fav.durationMs)
        holder.badge.text = if (fav.isCollection) "COL" else "MP3"
        holder.itemView.setOnClickListener { onPlay(fav) }
        holder.itemView.setOnLongClickListener { onLongPress(fav, holder.itemView); true }
    }

    private fun formatMs(ms: Long): String {
        val s = ms / 1000
        return "%d:%02d".format(s / 60, s % 60)
    }
}
