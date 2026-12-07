package su.bvgm.ui.search

import android.os.Bundle
import android.view.ContextMenu
import android.view.MenuItem
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.viewModels
import androidx.core.view.WindowCompat
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.protobuf.Timestamp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import su.bvgm.BvgmApplication
import su.bvgm.Direction
import su.bvgm.MediaFilter
import su.bvgm.MediaType
import su.bvgm.OrderBy
import su.bvgm.R
import su.bvgm.data.model.SearchResultItem
import su.bvgm.data.repository.MediaRepository
import su.bvgm.databinding.ActivitySearchResultBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class SearchResultActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_QUERY = "extra_query"
    }

    private lateinit var binding: ActivitySearchResultBinding
    private val repo by lazy { (application as BvgmApplication).repository }
    private val vm by viewModels<SearchViewModel> { SearchViewModel.Factory(repo) }
    private lateinit var adapter: SearchResultAdapter
    private var contextMenuTarget: SearchResultItem? = null

    private val collections = mutableListOf<Pair<Long, String>>()
    private var selectedCollectionId: Long = 0L
    private var dateFromSec: Long? = null
    private var dateToSec: Long? = null
    private val dateFmt = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).apply { timeZone = TimeZone.getTimeZone("UTC") }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySearchResultBinding.inflate(layoutInflater)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        val query = intent.getStringExtra(EXTRA_QUERY)?.trim().orEmpty()
        supportActionBar?.title = if (query.isEmpty()) getString(R.string.search) else getString(R.string.search_results_for, query)
        binding.etTitle.setText(query)

        adapter = SearchResultAdapter { item, view ->
            contextMenuTarget = item
            registerForContextMenu(view)
            openContextMenu(view)
        }
        binding.rvResults.layoutManager = LinearLayoutManager(this)
        binding.rvResults.adapter = adapter

        setupFilters()
        loadCollections()

        lifecycleScope.launch {
            vm.results.collect { items ->
                adapter.submitList(items)
                binding.progressBar.visibility = View.GONE
                binding.tvEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
            }
        }

        binding.btnApply.setOnClickListener { runSearch() }
        binding.etTitle.setOnEditorActionListener { _, _, _ -> runSearch(); true }

        if (query.isNotEmpty()) {
            runSearch()
        } else {
            binding.progressBar.visibility = View.GONE
            binding.tvEmpty.visibility = View.VISIBLE
        }
    }

    private fun setupFilters() {
        val orders = listOf(
            getString(R.string.order_none) to OrderBy.none,
            getString(R.string.order_date) to OrderBy.date,
            getString(R.string.order_verse) to OrderBy.verse,
            getString(R.string.order_canto) to OrderBy.canto,
            getString(R.string.order_chapter) to OrderBy.chapter
        )
        binding.etOrderBy.setAdapter(ArrayAdapter(this, android.R.layout.simple_list_item_1, orders.map { it.first }))
        binding.etOrderBy.setText(orders.first().first, false)
        binding.etOrderBy.tag = orders

        val dirs = listOf(
            getString(R.string.dir_asc) to Direction.ASC,
            getString(R.string.dir_desc) to Direction.DESC
        )
        binding.etDirection.setAdapter(ArrayAdapter(this, android.R.layout.simple_list_item_1, dirs.map { it.first }))
        binding.etDirection.setText(dirs.first().first, false)
        binding.etDirection.tag = dirs

        binding.btnDateFrom.setOnClickListener { pickDate(true) }
        binding.btnDateTo.setOnClickListener { pickDate(false) }
    }

    private fun loadCollections() {
        lifecycleScope.launch {
            val names = mutableListOf(getString(R.string.search_any))
            collections.clear()
            collections.add(0L to getString(R.string.search_any))
            repo.searchCollections(0L).collect { col ->
                val name = col.shortName.ifBlank { col.fullName }.ifBlank { col.id.toString() }
                collections.add(col.id to name)
                names.add(name)
            }
            binding.etCollection.setAdapter(ArrayAdapter(this@SearchResultActivity, android.R.layout.simple_list_item_1, names))
            binding.etCollection.setText(names.first(), false)
            binding.etCollection.setOnItemClickListener { _, _, pos, _ ->
                selectedCollectionId = collections.getOrNull(pos)?.first ?: 0L
            }
        }
    }

    private fun pickDate(isFrom: Boolean) {
        val picker = MaterialDatePicker.Builder.datePicker().build()
        picker.addOnPositiveButtonClickListener { millis ->
            val sec = millis / 1000
            if (isFrom) {
                dateFromSec = sec
                binding.btnDateFrom.text = getString(R.string.search_date_from) + ": " + dateFmt.format(Date(millis))
            } else {
                dateToSec = sec
                binding.btnDateTo.text = getString(R.string.search_date_to) + ": " + dateFmt.format(Date(millis))
            }
        }
        picker.show(supportFragmentManager, if (isFrom) "date_from" else "date_to")
    }

    private fun runSearch() {
        val title = binding.etTitle.text?.toString()?.trim().orEmpty()
        val tags = binding.etTags.text?.toString()
            ?.split(',', ' ', ';')
            ?.mapNotNull { it.trim().toLongOrNull() }
            ?.filter { it > 0 }
            .orEmpty()

        @Suppress("UNCHECKED_CAST")
        val orders = binding.etOrderBy.tag as List<Pair<String, OrderBy>>
        val orderBy = orders.firstOrNull { it.first == binding.etOrderBy.text.toString() }?.second ?: OrderBy.none
        @Suppress("UNCHECKED_CAST")
        val dirs = binding.etDirection.tag as List<Pair<String, Direction>>
        val direction = dirs.firstOrNull { it.first == binding.etDirection.text.toString() }?.second ?: Direction.ASC

        val b = MediaFilter.newBuilder()
            .setTitle(title)
            .setType(MediaType.audio)
            .setPageSize(50)
            .setPageNumber(1)
            .setOrderBy(orderBy)
            .setDirection(direction)
            .setWithVideo(binding.cbWithVideo.isChecked)

        if (selectedCollectionId > 0L) b.collectionId = selectedCollectionId
        if (tags.isNotEmpty()) b.addAllTags(tags)
        dateFromSec?.let { b.dateFrom = Timestamp.newBuilder().setSeconds(it).build() }
        dateToSec?.let { b.dateTo = Timestamp.newBuilder().setSeconds(it).build() }

        supportActionBar?.title = if (title.isEmpty()) getString(R.string.search) else getString(R.string.search_results_for, title)
        binding.progressBar.visibility = View.VISIBLE
        binding.tvEmpty.visibility = View.GONE
        vm.search(b.build())
    }

    override fun onCreateContextMenu(menu: ContextMenu, v: View, menuInfo: ContextMenu.ContextMenuInfo?) {
        super.onCreateContextMenu(menu, v, menuInfo)
        menuInflater.inflate(R.menu.context_search_item, menu)
    }

    override fun onContextItemSelected(item: MenuItem): Boolean {
        val target = contextMenuTarget ?: return false
        return when (item.itemId) {
            R.id.ctx_add_to_favourites -> {
                lifecycleScope.launch {
                    repo.addToFavourites(target)
                    Toast.makeText(this@SearchResultActivity, R.string.added_to_favourites, Toast.LENGTH_SHORT).show()
                }
                true
            }
            R.id.ctx_add_to_queue -> {
                lifecycleScope.launch {
                    repo.addToQueue(target)
                    Toast.makeText(this@SearchResultActivity, R.string.added_to_queue, Toast.LENGTH_SHORT).show()
                }
                true
            }
            else -> super.onContextItemSelected(item)
        }
    }

    override fun onSupportNavigateUp(): Boolean { onBackPressedDispatcher.onBackPressed(); return true }
}

// ── ViewModel ─────────────────────────────────────────────────────────────────

class SearchViewModel(private val repo: MediaRepository) : ViewModel() {

    private val _results = MutableStateFlow<List<SearchResultItem>>(emptyList())
    val results: StateFlow<List<SearchResultItem>> = _results.asStateFlow()

    fun search(filter: MediaFilter) {
        viewModelScope.launch {
            val items = mutableListOf<SearchResultItem>()
            repo.searchMedia(filter).collect { items.add(it) }
            _results.value = items
        }
    }

    class Factory(private val repo: MediaRepository) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            @Suppress("UNCHECKED_CAST") return SearchViewModel(repo) as T
        }
    }
}

// ── Adapter ───────────────────────────────────────────────────────────────────

class SearchResultAdapter(
    private val onLongClick: (SearchResultItem, View) -> Unit
) : androidx.recyclerview.widget.ListAdapter<SearchResultItem,
        androidx.recyclerview.widget.RecyclerView.ViewHolder>(
    object : androidx.recyclerview.widget.DiffUtil.ItemCallback<SearchResultItem>() {
        override fun areItemsTheSame(a: SearchResultItem, b: SearchResultItem): Boolean {
            return when {
                a is SearchResultItem.AudioFile && b is SearchResultItem.AudioFile -> a.id == b.id
                a is SearchResultItem.AudioCollection && b is SearchResultItem.AudioCollection -> a.id == b.id
                else -> false
            }
        }
        override fun areContentsTheSame(a: SearchResultItem, b: SearchResultItem) = a == b
    }
) {
    companion object {
        const val TYPE_FILE = 0
        const val TYPE_COLLECTION = 1
    }

    override fun getItemViewType(position: Int) = when (getItem(position)) {
        is SearchResultItem.AudioFile -> TYPE_FILE
        is SearchResultItem.AudioCollection -> TYPE_COLLECTION
    }

    override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): androidx.recyclerview.widget.RecyclerView.ViewHolder {
        val inflater = android.view.LayoutInflater.from(parent.context)
        return if (viewType == TYPE_FILE) {
            FileViewHolder(inflater.inflate(R.layout.item_media_file, parent, false))
        } else {
            CollectionViewHolder(inflater.inflate(R.layout.item_collection, parent, false))
        }
    }

    override fun onBindViewHolder(holder: androidx.recyclerview.widget.RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is SearchResultItem.AudioFile -> (holder as FileViewHolder).bind(item, onLongClick)
            is SearchResultItem.AudioCollection -> (holder as CollectionViewHolder).bind(item, onLongClick)
        }
    }

    class FileViewHolder(v: View) : androidx.recyclerview.widget.RecyclerView.ViewHolder(v) {
        fun bind(item: SearchResultItem.AudioFile, onLongClick: (SearchResultItem, View) -> Unit) {
            itemView.findViewById<android.widget.TextView>(R.id.tvTitle).text = item.title
            itemView.findViewById<android.widget.TextView>(R.id.tvTeaser).text = item.teaser
            itemView.setOnLongClickListener { onLongClick(item, itemView); true }
        }
    }

    class CollectionViewHolder(v: View) : androidx.recyclerview.widget.RecyclerView.ViewHolder(v) {
        fun bind(item: SearchResultItem.AudioCollection, onLongClick: (SearchResultItem, View) -> Unit) {
            itemView.findViewById<android.widget.TextView>(R.id.tvTitle).text = item.shortName
            itemView.findViewById<android.widget.TextView>(R.id.tvTeaser).text = item.annotation
            itemView.setOnLongClickListener { onLongClick(item, itemView); true }
        }
    }
}
