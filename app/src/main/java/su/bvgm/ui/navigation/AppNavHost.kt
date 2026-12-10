package su.bvgm.ui.navigation

import android.util.Log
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AppNavHost(activity: ComponentActivity, repository: MediaRepository) {
    val navController = rememberNavController()
    // Main thread: this scope also drives navController and the MediaController.
    val scope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }

    val playerVM by activity.viewModels<PlayerViewModel> { PlayerViewModel.Factory(repository) }
    val searchVM by activity.viewModels<SearchViewModel> { SearchViewModel.Factory(repository) }

    val playerState by playerVM.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { playerVM.connectController(activity) }

    // The slider tracks the real player position while playing.
    var posMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(playerState.isPlaying, playerState.currentMediaId) {
        while (playerState.isPlaying) {
            posMs = playerVM.currentPosition()
            delay(500)
        }
        posMs = playerVM.currentPosition()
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
                        onSkipBack = { playerVM.skipBack() },
                        onSkipForward = { playerVM.skipForward() },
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
                                NavRoute.Search -> navController.navigate(NavRoute.Search.route)
                                NavRoute.Favourites -> navController.navigate(NavRoute.Favourites.route)
                                NavRoute.Queue -> navController.navigate(NavRoute.Queue.route)
                                NavRoute.Settings -> navController.navigate(NavRoute.Settings.route)
                                NavRoute.About -> navController.navigate(NavRoute.About.route)
                                NavRoute.TrackNotes -> navController.navigate(NavRoute.TrackNotes.route)
                                NavRoute.Main -> {}
                            }
                        },
                        onSearch = { query ->
                            navController.navigate("search?query=$query")
                        },
                        modifier = Modifier.padding(innerPadding)
                    )
                }
                composable(
                    route = NavRoute.Search.route,
                    arguments = listOf(navArgument("query") {
                        type = androidx.navigation.NavType.StringType
                        nullable = true
                    })
                ) { backStackEntry ->
                    val query = backStackEntry.arguments?.getString("query") ?: ""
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
                        uiState = searchVM.uiState,
                        collections = collections,
                        onStartSearch = { filter -> searchVM.startNewSearch(filter) },
                        onLoadNextPage = { searchVM.loadNextPage() },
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
                        modifier = Modifier.padding(innerPadding)
                    )
                }
                composable(NavRoute.Favourites.route) {
                    var favourites by remember { mutableStateOf(emptyList<FavouriteEntity>()) }
                    LaunchedEffect(Unit) {
                        repository.getFavourites().collect { favourites = it }
                    }
                    FavouritesScreen(
                        favourites = favourites,
                        onPlay = { fav ->
                            scope.launch {
                                val top = repository.playFavouriteNow(fav)
                                playerVM.playFromQueueEntity(top, activity)
                                navController.popBackStack()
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
                        onBackClick = { navController.popBackStack() }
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
                        onBackClick = { navController.popBackStack() }
                    )
                }
            }
        }
    }
}
