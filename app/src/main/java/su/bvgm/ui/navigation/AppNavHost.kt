package su.bvgm.ui.navigation

import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.media3.common.util.UnstableApi
import su.bvgm.BvgmApplication
import su.bvgm.R
import su.bvgm.data.db.FavouriteEntity
import su.bvgm.data.db.QueueEntity
import su.bvgm.data.db.TrackNoteEntity
import su.bvgm.data.repository.MediaRepository
import su.bvgm.player.PlayerViewModel
import su.bvgm.ui.about.AboutScreen
import su.bvgm.ui.favourites.FavouritesScreen
import su.bvgm.ui.main.MainScreen
import su.bvgm.ui.main.NoteDialogFragment
import su.bvgm.ui.queue.QueueScreen
import su.bvgm.ui.search.SearchScreen
import su.bvgm.ui.search.SearchViewModel
import su.bvgm.ui.settings.SettingsScreen
import su.bvgm.ui.theme.BvgmTheme
import su.bvgm.ui.tracknotes.TrackNotesScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.DisposableEffect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val POSITION_POLL_MS = 500L

// How often to persist playback position while playing; max progress loss on process kill/force-stop.
private const val POSITION_SAVE_PERIOD_MS = 5_000L

@UnstableApi
@Composable
fun AppNavHost(activity: ComponentActivity, repository: MediaRepository) {
    val navController = rememberNavController()
    // Main thread: this scope also drives navController and the MediaController.
    val scope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }

    val playerVM by activity.viewModels<PlayerViewModel> { PlayerViewModel.Factory(repository) }
    val searchVM by activity.viewModels<SearchViewModel> { SearchViewModel.Factory(repository) }

    val playerState by playerVM.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { playerVM.connectController(activity) }

    // Save playback position when the app goes to background / is closed.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                playerVM.saveCurrentTrackPosition()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // The slider tracks the real player position while playing.
    var posMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(playerState.isPlaying, playerState.currentMediaId) {
        // Show restored position when a track is (re)bound but not playing.
        posMs = playerVM.currentPosition().takeIf { it > 0 } ?: playerState.currentPositionMs
        val saveEveryTicks = (POSITION_SAVE_PERIOD_MS / POSITION_POLL_MS).toInt().coerceAtLeast(1)
        var ticks = 0
        while (playerState.isPlaying) {
            posMs = playerVM.currentPosition()
            if (ticks % saveEveryTicks == 0) playerVM.saveCurrentTrackPosition()
            ticks++
            delay(POSITION_POLL_MS)
        }
        val current = playerVM.currentPosition()
        if (current > 0) posMs = current
        // Save only after actual playback; otherwise startup rebind overwrites the restored position with 0.
        if (ticks > 0) playerVM.saveCurrentTrackPosition()
    }

    BvgmTheme {
        Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = NavRoute.Main.route
            ) {
                composable(NavRoute.Main.route) {
                    var notes by remember { mutableStateOf(emptyList<TrackNoteEntity>()) }
                    LaunchedEffect(playerState.currentMediaId) {
                        notes = emptyList()
                        if (playerState.currentMediaId != 0L) {
                            repository.getNotesForMedia(playerState.currentMediaId).collect { notes = it }
                        }
                    }
                    MainScreen(
                        playerState = playerState,
                        currentPosMs = posMs,
                        notes = notes,
                        onSeek = { posMs = it; playerVM.seekTo(it) },
                        onTogglePlayPause = { playerVM.togglePlayPause() },
                        onSkipBack = {
                            playerVM.skipBack()
                            posMs = (posMs - su.bvgm.player.PlayerViewModel.SEEK_STEP_MS).coerceAtLeast(0L)
                        },
                        onSkipForward = {
                            playerVM.skipForward()
                            val target = posMs + su.bvgm.player.PlayerViewModel.SEEK_STEP_MS
                            val dur = playerState.currentDurationMs
                            posMs = if (dur > 0) target.coerceAtMost(dur) else target
                        },
                        onAddNoteClick = {
                            val mediaId = playerState.currentMediaId
                            if (mediaId != 0L) {
                                NoteDialogFragment.newInstance(
                                    mediaId,
                                    playerState.currentTitle,
                                    // Note position = the time currently shown in the player.
                                    posMs
                                ).show(
                                    (activity as FragmentActivity).supportFragmentManager,
                                    "note"
                                )
                            }
                        },
                        onSeekToNote = { p -> playerVM.seekTo(p); playerVM.play() },
                        onUpdateNote = { note -> scope.launch { repository.updateNote(note) } },
                        onDeleteNote = { id -> scope.launch { repository.deleteNote(id) } },
                        onNavigate = { route ->
                            when (route) {
                                NavRoute.Search -> navController.navigate(NavRoute.Search.createRoute())
                                NavRoute.Favourites -> navController.navigate(NavRoute.Favourites.createRoute())
                                NavRoute.Queue -> navController.navigate(NavRoute.Queue.route)
                                NavRoute.Settings -> navController.navigate(NavRoute.Settings.route)
                                NavRoute.About -> navController.navigate(NavRoute.About.route)
                                NavRoute.TrackNotes -> navController.navigate(NavRoute.TrackNotes.route)
                                NavRoute.Main -> {}
                            }
                        },
                        onVoiceSearch = { query ->
                            navController.navigate(NavRoute.Search.createRoute(query, semantic = true))
                        },
                        onOpenQueue = { navController.navigate(NavRoute.Queue.route) },
                        onOpenFavourites = { navController.navigate(NavRoute.Favourites.createRoute()) },
                        onShareClip = { startMs, endMs ->
                            val mediaId = playerState.currentMediaId
                            scope.launch {
                                val item = repository.getQueueOnce().firstOrNull { it.mediaId == mediaId }
                                val sourcePath = item?.localPath.orEmpty()
                                val sourceUrl = repository.resolveStreamUrl(item?.fileUrl.orEmpty(), mediaId)
                                val hasLocal = sourcePath.isNotBlank() && java.io.File(sourcePath).isFile
                                val hasUrl = sourceUrl.startsWith("http://") || sourceUrl.startsWith("https://")
                                if (!hasLocal && !hasUrl) {
                                    Toast.makeText(activity, R.string.clip_no_source, Toast.LENGTH_SHORT).show()
                                    return@launch
                                }
                                val result = su.bvgm.util.ClipShare.exportAndShareMp3Clip(
                                    context = activity,
                                    sourcePath = sourcePath,
                                    sourceUrl = sourceUrl,
                                    startMs = startMs,
                                    endMs = endMs,
                                    mediaId = mediaId
                                )
                                result.onFailure { e ->
                                    Log.e("BvgmTrace", "Clip share failed", e)
                                    Toast.makeText(activity, R.string.clip_failed, Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        modifier = Modifier.padding(innerPadding)
                    )
                }
                composable(
                    route = NavRoute.Search.route,
                    arguments = listOf(
                        navArgument("query") {
                            type = androidx.navigation.NavType.StringType
                            defaultValue = ""
                        },
                        navArgument("semantic") {
                            type = androidx.navigation.NavType.BoolType
                            defaultValue = false
                        }
                    )
                ) { backStackEntry ->
                    val query = backStackEntry.arguments?.getString("query").orEmpty()
                    val semantic = backStackEntry.arguments?.getBoolean("semantic") == true
                    var collections by remember { mutableStateOf(emptyList<Pair<Long, String>>()) }
                    LaunchedEffect(Unit) {
                        val list = mutableListOf<Pair<Long, String>>()
                        list.add(0L to activity.getString(R.string.search_any))
                        try {
                            repository.searchCollections(0L).collect { col ->
                                val name = col.shortName.ifBlank { col.fullName }.ifBlank { col.id.toString() }
                                list.add(col.id to name)
                            }
                        } catch (e: Exception) {
                            // Server unreachable: the dropdown just offers "Any".
                            Log.e("AppNavHost", "searchCollections error: ${e.message}")
                        }
                        collections = list.toList()
                    }
                    SearchScreen(
                        initialQuery = query,
                        initialSemantic = semantic,
                        uiState = searchVM.uiState,
                        tagState = searchVM.tagState,
                        collections = collections,
                        onStartSearch = { filter -> searchVM.startNewSearch(filter) },
                        onLoadNextPage = { searchVM.loadNextPage() },
                        onTagQueryChange = { searchVM.onTagQueryChange(it) },
                        onLoadMoreTags = { searchVM.loadMoreTags() },
                        onAddTag = { searchVM.addTag(it) },
                        onRemoveTag = { searchVM.removeTag(it) },
                        onPlay = { item ->
                            scope.launch {
                                val top = repository.playSearchResultNow(item)
                                playerVM.playFromQueueEntity(top, activity)
                                navController.popBackStack(NavRoute.Main.route, inclusive = false)
                            }
                        },
                        onAddToQueue = { item ->
                            scope.launch {
                                repository.addToQueue(item)
                                playerVM.ensureQueueTopLoaded(activity)
                            }
                        },
                        onAddToFavourites = { item ->
                            scope.launch { repository.addToFavourites(item) }
                        },
                        onBackClick = { navController.popBackStack() }
                    )
                }
                composable(NavRoute.Settings.route) {
                    SettingsScreen(
                        repository = repository,
                        onSave = { settings ->
                            scope.launch { repository.saveSettings(settings) }
                        },
                        onNavigateUp = { navController.popBackStack() },
                        modifier = Modifier.padding(innerPadding),
                        onLibraryRestored = { playerVM.rebindQueueTop(activity) }
                    )
                }
                composable(
                    route = NavRoute.Favourites.route,
                    arguments = listOf(
                        navArgument("playlistId") { type = androidx.navigation.NavType.LongType; defaultValue = -1L },
                        navArgument("name") { type = androidx.navigation.NavType.StringType; defaultValue = "" }
                    )
                ) { backStackEntry ->
                    val playlistIdArg = backStackEntry.arguments?.getLong("playlistId") ?: -1L
                    val playlistId = playlistIdArg.takeIf { it > 0 }
                    val playlistName = backStackEntry.arguments?.getString("name").orEmpty()
                    val isRoot = playlistId == null

                    var playlists by remember { mutableStateOf(emptyList<su.bvgm.data.db.PlaylistWithCount>()) }
                    var favourites by remember { mutableStateOf(emptyList<FavouriteEntity>()) }
                    LaunchedEffect(Unit) {
                        repository.getPlaylists().collect { playlists = it }
                    }
                    LaunchedEffect(playlistId) {
                        val flow = if (playlistId == null) repository.getRootFavourites() else repository.getFavouritesByPlaylist(playlistId)
                        flow.collect { favourites = it }
                    }

                    FavouritesScreen(
                        title = if (isRoot) activity.getString(R.string.favourites) else playlistName,
                        isRoot = isRoot,
                        playlists = if (isRoot) playlists else emptyList(),
                        favourites = favourites,
                        allPlaylists = playlists.map { it.playlist },
                        onPlay = { fav ->
                            scope.launch {
                                val top = repository.playFavouriteNow(fav)
                                playerVM.playFromQueueEntity(top, activity)
                                navController.popBackStack(NavRoute.Main.route, inclusive = false)
                            }
                        },
                        onAddToQueue = { fav ->
                            scope.launch {
                                repository.addFavouriteToQueue(fav)
                                playerVM.ensureQueueTopLoaded(activity)
                            }
                        },
                        onRemove = { fav ->
                            scope.launch { repository.removeFavourite(fav.id) }
                        },
                        onDownload = { fav ->
                            scope.launch {
                                Toast.makeText(activity, R.string.download_started, Toast.LENGTH_SHORT).show()
                                runCatching { repository.downloadTrack(fav.mediaId, fav.fileUrl) }
                                    .onSuccess { Toast.makeText(activity, R.string.download_done, Toast.LENGTH_SHORT).show() }
                                    .onFailure { e ->
                                        android.util.Log.e("BvgmTrace", "Download failed", e)
                                        Toast.makeText(activity, e.message ?: activity.getString(R.string.download_failed), Toast.LENGTH_LONG).show()
                                    }
                            }
                        },
                        onClear = {
                            scope.launch {
                                if (playlistId == null) repository.clearRootFavourites() else repository.clearPlaylistFavourites(playlistId)
                            }
                        },
                        onBackClick = { navController.popBackStack() },
                        onCreatePlaylist = { name -> scope.launch { runCatching { repository.createPlaylist(name) } } },
                        onRenamePlaylist = { pl, name -> scope.launch { runCatching { repository.renamePlaylist(pl.id, name) } } },
                        onDeletePlaylist = { pl ->
                            scope.launch {
                                repository.deletePlaylist(pl.id)
                                if (playlistId == pl.id) navController.popBackStack()
                            }
                        },
                        onOpenPlaylist = { pl -> navController.navigate(NavRoute.Favourites.createRoute(pl.id, pl.name)) },
                        onMoveToPlaylist = { fav, targetPlaylistId -> scope.launch { repository.moveFavouriteToPlaylist(fav.id, targetPlaylistId) } }
                    )
                }
                composable(NavRoute.Queue.route) {
                    var queueItems by remember { mutableStateOf(emptyList<QueueEntity>()) }
                    LaunchedEffect(Unit) {
                        repository.getQueue().collect { queueItems = it }
                    }
                    QueueScreen(
                        queueItems = queueItems,
                        onPlay = { item ->
                            scope.launch {
                                val target = repository.promoteQueueItemToTop(item.id) ?: item
                                playerVM.playFromQueueEntity(target, activity)
                                navController.popBackStack()
                            }
                        },
                        onRemove = { item ->
                            scope.launch {
                                repository.removeQueueItem(item.id)
                                playerVM.onQueueItemRemoved(item, activity)
                            }
                        },
                        onDownload = { item ->
                            scope.launch {
                                Toast.makeText(activity, R.string.download_started, Toast.LENGTH_SHORT).show()
                                runCatching { repository.downloadTrack(item.mediaId, item.fileUrl) }
                                    .onSuccess { Toast.makeText(activity, R.string.download_done, Toast.LENGTH_SHORT).show() }
                                    .onFailure { e ->
                                        android.util.Log.e("BvgmTrace", "Download failed", e)
                                        Toast.makeText(activity, e.message ?: activity.getString(R.string.download_failed), Toast.LENGTH_LONG).show()
                                    }
                            }
                        },
                        onClear = {
                            scope.launch {
                                repository.clearQueue()
                                playerVM.rebindQueueTop(activity)
                            }
                        },
                        onBackClick = { navController.popBackStack() }
                    )
                }
                composable(NavRoute.About.route) {
                    AboutScreen(onBackClick = { navController.popBackStack() })
                }
                composable(NavRoute.TrackNotes.route) {
                    var notes by remember { mutableStateOf(emptyList<TrackNoteEntity>()) }
                    LaunchedEffect(Unit) {
                        repository.getAllNotes().collect { notes = it }
                    }
                    TrackNotesScreen(
                        notes = notes,
                        repository = repository,
                        onBackClick = { navController.popBackStack() },
                        onPlayNote = { note ->
                            playerVM.playNote(note.mediaId, note.audioPosition, activity)
                            navController.popBackStack(NavRoute.Main.route, inclusive = false)
                        }
                    )
                }
            }
        }
    }
}
