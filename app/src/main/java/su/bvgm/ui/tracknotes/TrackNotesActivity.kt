package su.bvgm.ui.tracknotes

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.view.WindowCompat
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import su.bvgm.BvgmApplication
import su.bvgm.R
import su.bvgm.data.db.TrackNoteEntity
import su.bvgm.databinding.ActivityTrackNotesBinding
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter

class TrackNotesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTrackNotesBinding
    private val repo by lazy { (application as BvgmApplication).repository }
    private lateinit var adapter: TrackNotesAdapter
    private val gson = Gson()

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let { exportNotes(it) } }

    private val importLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { importNotes(it) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTrackNotesBinding.inflate(layoutInflater)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.track_notes)

        adapter = TrackNotesAdapter(
            onDelete = { note ->
                AlertDialog.Builder(this)
                    .setMessage(R.string.delete_note_confirm)
                    .setPositiveButton(R.string.delete) { _, _ ->
                        lifecycleScope.launch { repo.deleteNote(note.id) }
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            },
            onEdit = { note -> showEditDialog(note) }
        )
        binding.rvNotes.layoutManager = LinearLayoutManager(this)
        binding.rvNotes.adapter = adapter

        lifecycleScope.launch {
            repo.getAllNotes().collect { list ->
                adapter.submitList(list)
                binding.tvEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
            }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_track_notes, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_export -> {
                exportLauncher.launch("bvgm_notes_${System.currentTimeMillis()}.json")
                true
            }
            R.id.action_import -> {
                importLauncher.launch(arrayOf("application/json"))
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun exportNotes(uri: Uri) {
        lifecycleScope.launch {
            try {
                val notes = repo.exportNotes()
                withContext(Dispatchers.IO) {
                    contentResolver.openOutputStream(uri)?.use { stream ->
                        OutputStreamWriter(stream).use { it.write(gson.toJson(notes)) }
                    }
                }
                Toast.makeText(this@TrackNotesActivity,
                    getString(R.string.export_ok, notes.size), Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this@TrackNotesActivity, e.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun importNotes(uri: Uri) {
        lifecycleScope.launch {
            try {
                val json = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use { stream ->
                        BufferedReader(InputStreamReader(stream)).readText()
                    } ?: ""
                }
                val type = object : TypeToken<List<TrackNoteEntity>>() {}.type
                val notes: List<TrackNoteEntity> = gson.fromJson(json, type)
                repo.importNotes(notes)
                Toast.makeText(this@TrackNotesActivity,
                    getString(R.string.import_ok, notes.size), Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this@TrackNotesActivity,
                    getString(R.string.import_error, e.message), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showEditDialog(note: TrackNoteEntity) {
        val input = android.widget.EditText(this).apply {
            setText(note.text)
            setPadding(48, 32, 48, 16)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.edit_note)
            .setView(input)
            .setPositiveButton(R.string.save) { _, _ ->
                val newText = input.text.toString().trim()
                if (newText.isNotEmpty()) {
                    lifecycleScope.launch { repo.updateNote(note.copy(text = newText)) }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    override fun onSupportNavigateUp(): Boolean { onBackPressedDispatcher.onBackPressed(); return true }
}

// ── Adapter ───────────────────────────────────────────────────────────────────

class TrackNotesAdapter(
    private val onDelete: (TrackNoteEntity) -> Unit,
    private val onEdit: (TrackNoteEntity) -> Unit
) : androidx.recyclerview.widget.ListAdapter<TrackNoteEntity,
        TrackNotesAdapter.VH>(object : androidx.recyclerview.widget.DiffUtil.ItemCallback<TrackNoteEntity>() {
    override fun areItemsTheSame(a: TrackNoteEntity, b: TrackNoteEntity) = a.id == b.id
    override fun areContentsTheSame(a: TrackNoteEntity, b: TrackNoteEntity) = a == b
}) {
    inner class VH(v: View) : androidx.recyclerview.widget.RecyclerView.ViewHolder(v) {
        val tvTitle: android.widget.TextView = v.findViewById(R.id.tvTitle)
        val tvNote: android.widget.TextView = v.findViewById(R.id.tvTeaser)
        val tvTime: android.widget.TextView = v.findViewById(R.id.tvBadge)
    }

    override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int) =
        VH(android.view.LayoutInflater.from(parent.context).inflate(R.layout.item_track_note, parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val note = getItem(position)
        holder.tvTitle.text = note.mediaTitle
        holder.tvNote.text = note.text
        holder.tvTime.text = formatMs(note.positionMs)
        holder.itemView.setOnClickListener { onEdit(note) }
        holder.itemView.setOnLongClickListener { onDelete(note); true }
    }

    private fun formatMs(ms: Long): String {
        val s = ms / 1000
        return "%d:%02d".format(s / 60, s % 60)
    }
}
