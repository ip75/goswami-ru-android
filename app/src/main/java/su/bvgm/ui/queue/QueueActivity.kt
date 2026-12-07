package su.bvgm.ui.queue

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
import su.bvgm.data.db.QueueEntity
import su.bvgm.databinding.ActivityQueueBinding

class QueueActivity : AppCompatActivity() {

    private lateinit var binding: ActivityQueueBinding
    private val repo by lazy { (application as BvgmApplication).repository }
    private lateinit var adapter: QueueAdapter
    private var contextTarget: QueueEntity? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityQueueBinding.inflate(layoutInflater)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.queue)

        adapter = QueueAdapter(
            onLongPress = { item, view ->
                contextTarget = item
                registerForContextMenu(view)
                openContextMenu(view)
            }
        )
        binding.rvQueue.layoutManager = LinearLayoutManager(this)
        binding.rvQueue.adapter = adapter

        lifecycleScope.launch {
            repo.getQueue().collect { list ->
                adapter.submitList(list)
                binding.tvEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
            }
        }
    }

    override fun onCreateContextMenu(menu: ContextMenu, v: View, menuInfo: ContextMenu.ContextMenuInfo?) {
        super.onCreateContextMenu(menu, v, menuInfo)
        menuInflater.inflate(R.menu.context_queue_item, menu)
    }

    override fun onContextItemSelected(item: MenuItem): Boolean {
        val target = contextTarget ?: return false
        return when (item.itemId) {
            R.id.ctx_remove_from_queue -> {
                lifecycleScope.launch {
                    repo.removeQueueItem(target.id)
                    Toast.makeText(this@QueueActivity, R.string.removed_from_queue, Toast.LENGTH_SHORT).show()
                }
                true
            }
            else -> super.onContextItemSelected(item)
        }
    }

    override fun onSupportNavigateUp(): Boolean { onBackPressedDispatcher.onBackPressed(); return true }
}

// ── Adapter ───────────────────────────────────────────────────────────────────

class QueueAdapter(
    private val onLongPress: (QueueEntity, View) -> Unit
) : androidx.recyclerview.widget.ListAdapter<QueueEntity,
        QueueAdapter.VH>(object : androidx.recyclerview.widget.DiffUtil.ItemCallback<QueueEntity>() {
    override fun areItemsTheSame(a: QueueEntity, b: QueueEntity) = a.id == b.id
    override fun areContentsTheSame(a: QueueEntity, b: QueueEntity) = a == b
}) {
    inner class VH(v: View) : androidx.recyclerview.widget.RecyclerView.ViewHolder(v) {
        val title: android.widget.TextView = v.findViewById(R.id.tvTitle)
        val sub: android.widget.TextView = v.findViewById(R.id.tvTeaser)
        val badge: android.widget.TextView = v.findViewById(R.id.tvBadge)
    }

    override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int) =
        VH(android.view.LayoutInflater.from(parent.context).inflate(R.layout.item_media_file, parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = getItem(position)
        holder.title.text = item.title
        holder.badge.text = if (position == 0) "▶" else "${position + 1}"
        holder.sub.text = if (item.isCollection) holder.itemView.context.getString(R.string.collection)
        else formatMs(item.durationMs)
        holder.itemView.setOnLongClickListener { onLongPress(item, holder.itemView); true }
    }

    private fun formatMs(ms: Long): String {
        val s = ms / 1000
        return "%d:%02d".format(s / 60, s % 60)
    }
}
