package su.bvgm.ui.main

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.widget.Toast
import androidx.activity.viewModels
import androidx.core.view.WindowCompat
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.GravityCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import su.bvgm.BvgmApplication
import su.bvgm.R
import su.bvgm.data.db.TrackNoteEntity
import su.bvgm.databinding.ActivityMainBinding
import su.bvgm.player.PlayerViewModel
import su.bvgm.ui.about.AboutActivity
import su.bvgm.ui.favourites.FavouritesActivity
import su.bvgm.ui.queue.QueueActivity
import su.bvgm.ui.search.SearchResultActivity
import su.bvgm.ui.settings.SettingsActivity
import su.bvgm.ui.tracknotes.TrackNotesActivity

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val repo by lazy { (application as BvgmApplication).repository }
    private val playerVM by viewModels<PlayerViewModel> { PlayerViewModel.Factory(repo) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setHomeAsUpIndicator(R.drawable.ic_menu)

        setupDrawer()
        setupPlayer()
        setupControls()
        setupSearch()
    }

    override fun onStart() {
        super.onStart()
        playerVM.connectController(this)
    }

    override fun onStop() {
        playerVM.savePlaybackPosition(true)
        playerVM.disconnectController()
        super.onStop()
    }

    private fun setupDrawer() {
        binding.navView.setNavigationItemSelectedListener { item ->
            binding.drawerLayout.closeDrawers()
            when (item.itemId) {
                R.id.nav_search -> startActivity(Intent(this, SearchResultActivity::class.java))
                R.id.nav_favourites -> startActivity(Intent(this, FavouritesActivity::class.java))
                R.id.nav_queue -> startActivity(Intent(this, QueueActivity::class.java))
                R.id.nav_settings -> startActivity(Intent(this, SettingsActivity::class.java))
                R.id.nav_about -> startActivity(Intent(this, AboutActivity::class.java))
                R.id.nav_track_notes -> startActivity(Intent(this, TrackNotesActivity::class.java))
            }
            true
        }
    }

    private fun setupPlayer() {
        lifecycleScope.launch {
            playerVM.state.collect { state ->
                binding.tvTrackTitle.text = state.currentTitle.ifEmpty {
                    getString(R.string.no_track_selected)
                }
                binding.btnPlayPause.setImageResource(
                    if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play
                )
                if (state.isPlaying) {
                    startPositionUpdater()
                }
            }
        }
    }

    private fun setupControls() {
        binding.btnPlayPause.setOnClickListener { playerVM.togglePlayPause() }
        binding.btnSkipBack.setOnClickListener { playerVM.skipBack() }
        binding.btnSkipForward.setOnClickListener { playerVM.skipForward() }
        binding.btnAddNote.setOnClickListener { addTrackNote() }

        binding.seekBar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) playerVM.seekTo(progress.toLong())
            }
            override fun onStartTrackingTouch(sb: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(sb: android.widget.SeekBar?) {}
        })
    }

    private fun startPositionUpdater() {
        lifecycleScope.launch {
            while (playerVM.state.value.isPlaying) {
                val pos = playerVM.currentPosition()
                binding.seekBar.progress = pos.toInt()
                binding.tvCurrentPos.text = formatMs(pos)
                delay(500)
            }
        }
    }

    private fun setupSearch() {
        binding.etSearch.setOnEditorActionListener { v, _, _ ->
            val query = v.text.toString().trim()
            if (query.isNotEmpty()) {
                val intent = Intent(this, SearchResultActivity::class.java)
                    .putExtra(SearchResultActivity.EXTRA_QUERY, query)
                startActivity(intent)
            }
            true
        }
        binding.btnSearch.setOnClickListener {
            val query = binding.etSearch.text.toString().trim()
            if (query.isNotEmpty()) {
                val intent = Intent(this, SearchResultActivity::class.java)
                    .putExtra(SearchResultActivity.EXTRA_QUERY, query)
                startActivity(intent)
            }
        }
    }

    private fun addTrackNote() {
        val mediaId = playerVM.state.value.currentMediaId
        if (mediaId == 0L) {
            Toast.makeText(this, R.string.no_track_playing, Toast.LENGTH_SHORT).show()
            return
        }
        val posMs = playerVM.currentPosition()
        val dialog = NoteDialogFragment.newInstance(mediaId, playerVM.state.value.currentTitle, posMs)
        dialog.show(supportFragmentManager, "note_dialog")
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            binding.drawerLayout.openDrawer(GravityCompat.START)
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    private fun formatMs(ms: Long): String {
        val totalSec = ms / 1000
        val min = totalSec / 60
        val sec = totalSec % 60
        return "%d:%02d".format(min, sec)
    }
}
