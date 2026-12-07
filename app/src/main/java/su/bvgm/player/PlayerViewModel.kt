package su.bvgm.player

import android.content.ComponentName
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import su.bvgm.data.db.QueueEntity
import su.bvgm.data.repository.MediaRepository
import su.bvgm.service.PlayerService

data class PlayerState(
    val isPlaying: Boolean = false,
    val currentTitle: String = "",
    val currentDurationMs: Long = 0,
    val currentPositionMs: Long = 0,
    val currentMediaId: Long = 0,
    val isLoading: Boolean = false,
    val error: String? = null
)

class PlayerViewModel(private val repo: MediaRepository) : ViewModel() {

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private var controller: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.value = _state.value.copy(isPlaying = isPlaying)
        }
        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            _state.value = _state.value.copy(
                currentTitle = mediaMetadata.title?.toString() ?: ""
            )
        }
        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_ENDED -> viewModelScope.launch { onTrackEnded() }
                Player.STATE_BUFFERING -> _state.value = _state.value.copy(isLoading = true)
                Player.STATE_READY -> _state.value = _state.value.copy(isLoading = false)
                else -> {}
            }
        }
    }

    fun connectController(context: Context) {
        val token = SessionToken(context, ComponentName(context, PlayerService::class.java))
        controllerFuture = MediaController.Builder(context, token).buildAsync()
        controllerFuture!!.addListener({
            controller = controllerFuture!!.get()
            controller?.addListener(playerListener)
            restorePlayback(context)
        }, MoreExecutors.directExecutor())
    }

    fun disconnectController() {
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
    }

    private fun restorePlayback(context: Context) {
        viewModelScope.launch {
            val settings = repo.getSettings()
            val queue = repo.peekQueue() ?: return@launch
            playQueueItem(queue, context)
            controller?.seekTo(settings.currentPlaybackMs)
        }
    }

    fun playUrl(url: String, localPath: String, title: String, mediaId: Long, context: Context) {
        val playUri = if (localPath.isNotEmpty()) "file://$localPath" else url
        val item = MediaItem.Builder()
            .setUri(playUri)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
            .build()
        controller?.setMediaItem(item)
        controller?.prepare()
        controller?.play()
        _state.value = _state.value.copy(currentTitle = title, currentMediaId = mediaId)
    }

    fun playQueueItem(queueItem: QueueEntity, context: Context) {
        if (queueItem.fileUrl.isNotEmpty() || queueItem.localPath.isNotEmpty()) {
            playUrl(queueItem.fileUrl, queueItem.localPath, queueItem.title, queueItem.mediaId, context)
        }
    }

    private suspend fun onTrackEnded() {
        repo.popQueue()
        val next = repo.peekQueue()
        // notify via state — UI can react
        _state.value = _state.value.copy(isPlaying = false)
    }

    fun togglePlayPause() {
        controller?.let {
            if (it.isPlaying) it.pause() else it.play()
        }
    }

    fun seekTo(posMs: Long) { controller?.seekTo(posMs) }

    fun skipForward(ms: Long = 15_000) {
        controller?.let { it.seekTo((it.currentPosition + ms).coerceAtMost(it.duration.coerceAtLeast(0))) }
    }

    fun skipBack(ms: Long = 15_000) {
        controller?.let { it.seekTo((it.currentPosition - ms).coerceAtLeast(0)) }
    }

    fun currentPosition(): Long = controller?.currentPosition ?: 0

    fun savePlaybackPosition(isQueue: Boolean) {
        viewModelScope.launch {
            val pos = controller?.currentPosition ?: 0
            if (isQueue) repo.saveCurrentQueuePosition(0, pos)
            else repo.saveCurrentFavPosition(0, pos)
        }
    }

    class Factory(private val repo: MediaRepository) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            @Suppress("UNCHECKED_CAST")
            return PlayerViewModel(repo) as T
        }
    }
}
