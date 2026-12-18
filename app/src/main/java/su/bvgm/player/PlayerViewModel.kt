package su.bvgm.player

import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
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
    val currentImageBase64: String = "",
    val currentDescription: String = "",
    val currentOccurrenceDateMs: Long = 0,
    val currentLocationName: String = "",
    val currentTags: List<su.bvgm.data.model.TagItem> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null
)

class PlayerViewModel(private val repo: MediaRepository) : ViewModel() {

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private var controller: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null

    // 短命引用只用于在 track 结束后拉起下一条；不参与业务状态。
    private var appContext: Context? = null

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.value = _state.value.copy(isPlaying = isPlaying)
            if (!isPlaying) saveCurrentTrackPosition()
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
                Player.STATE_READY -> {
                    val duration = controller?.duration ?: 0
                    _state.value = _state.value.copy(
                        isLoading = false,
                        currentDurationMs =
                            if (_state.value.currentDurationMs > 0) _state.value.currentDurationMs
                            else if (duration > 0) duration
                            else 0
                    )
                }
                else -> {}
            }
        }
        override fun onPlayerError(error: PlaybackException) {
            val uri = controller?.currentMediaItem?.localConfiguration?.uri
            Log.e(TAG, "Player error: mediaId=${_state.value.currentMediaId} uri=$uri " +
                "code=${error.errorCode} name=${error.errorCodeName}", error)
            _state.value = _state.value.copy(error = error.errorCodeName)
        }
    }

    @UnstableApi
    fun connectController(context: Context) {
        val app = context.applicationContext
        appContext = app
        // ViewModel survives rotation; reuse the existing connection.
        if (controllerFuture != null) return
        val token = SessionToken(app, ComponentName(app, PlayerService::class.java))
        controllerFuture = MediaController.Builder(app, token).buildAsync()
        controllerFuture!!.addListener({
            controller = controllerFuture!!.get()
            controller?.addListener(playerListener)
            restorePlayback(app)
        }, MoreExecutors.directExecutor())
    }

    fun disconnectController() {
        saveCurrentTrackPosition()
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
    }

    // The queue top is the active track; restore it (paused) on launch.
    private fun restorePlayback(context: Context, force: Boolean = false) = viewModelScope.launch {
        val c = controller
        if (!force && (c?.mediaItemCount ?: 0) > 0) {
            // Session already active (e.g. activity recreated): sync UI state, don't rebind playback.
            val top = repo.getQueueOnce().firstOrNull()
            _state.value = _state.value.copy(
                isPlaying = c?.isPlaying == true,
                currentTitle = c?.currentMediaItem?.mediaMetadata?.title?.toString()?.takeIf { it.isNotBlank() }
                    ?: top?.title ?: _state.value.currentTitle,
                currentMediaId = top?.mediaId ?: _state.value.currentMediaId,
                currentImageBase64 = top?.imageBase64 ?: _state.value.currentImageBase64,
                currentDescription = top?.description ?: _state.value.currentDescription,
                currentOccurrenceDateMs = top?.occurrenceDateMs ?: _state.value.currentOccurrenceDateMs,
                currentLocationName = top?.locationName ?: _state.value.currentLocationName,
                currentTags = top?.let { parseTagsJson(it.tagsJson) } ?: _state.value.currentTags,
                currentDurationMs = top?.durationMs ?: _state.value.currentDurationMs,
                currentPositionMs = c?.currentPosition?.takeIf { it > 0 } ?: _state.value.currentPositionMs
            )
            return@launch
        }
        val top = skipToPlayableTop()
        if (top != null) {
            playQueueEntity(top, context, resume = true, autoplay = false)
        } else {
            controller?.stop()
            controller?.clearMediaItems()
            _state.value = _state.value.copy(
                isPlaying = false, currentTitle = "", currentMediaId = 0,
                currentImageBase64 = "", currentDescription = "", currentOccurrenceDateMs = 0,
                currentLocationName = "", currentTags = emptyList(), currentDurationMs = 0, currentPositionMs = 0
            )
        }
    }

    private fun QueueEntity.isPlayable(): Boolean =
        !isCollection && (fileUrl.isNotEmpty() || localPath.isNotEmpty())

    // Drop non-playable heads (e.g. collections) so the queue top is always a playable track.
    private suspend fun skipToPlayableTop(): QueueEntity? {
        while (true) {
            val top = repo.getQueueOnce().firstOrNull() ?: return null
            if (top.isPlayable()) return top
            repo.popQueue()
        }
    }

    // Queue became non-empty while the player is idle: bind the top item to the player.
    fun ensureQueueTopLoaded(context: Context) = restorePlayback(context, force = false)

    // After restore/import the queue may have been replaced; rebind player to the new top.
    fun rebindQueueTop(context: Context) = restorePlayback(context, force = true)

    fun playUrl(
        url: String,
        localPath: String,
        title: String,
        mediaId: Long,
        context: Context,
        startMs: Long = 0,
        autoplay: Boolean = true,
        durationMs: Long = 0,
        imageBase64: String = "",
        description: String = "",
        occurrenceDateMs: Long = 0,
        locationName: String = "",
        tags: List<su.bvgm.data.model.TagItem> = emptyList()
    ) {
        val playUri = if (localPath.isNotEmpty()) "file://$localPath" else url
        Log.d(TAG, "playUrl: mediaId=$mediaId url='$url' localPath='$localPath' -> playUri=$playUri startMs=$startMs autoplay=$autoplay")
        val item = MediaItem.Builder()
            .setUri(playUri)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
            .build()
        // Set start position with the media item; a separate seekTo before prepare is unreliable for streams.
        if (startMs > 0) controller?.setMediaItem(item, startMs) else controller?.setMediaItem(item)
        controller?.prepare()
        if (autoplay) controller?.play()
        _state.value = _state.value.copy(
            currentTitle = title,
            currentMediaId = mediaId,
            currentImageBase64 = imageBase64,
            currentDescription = description,
            currentOccurrenceDateMs = occurrenceDateMs,
            currentLocationName = locationName,
            currentTags = tags,
            // Server duration is authoritative: VBR MP3 durations from the decoder are unreliable.
            currentDurationMs = durationMs,
            currentPositionMs = startMs
        )
    }

    suspend fun playQueueEntity(item: QueueEntity, context: Context, resume: Boolean = true, autoplay: Boolean = true): Boolean {
        if (!item.isPlayable()) return false
        val url = if (item.localPath.isNotEmpty()) item.fileUrl else repo.resolveStreamUrl(item.fileUrl, item.mediaId)
        playUrl(
            url = url,
            localPath = item.localPath,
            title = item.title,
            mediaId = item.mediaId,
            context = context,
            startMs = if (resume) item.lastPositionMs else 0,
            autoplay = autoplay,
            durationMs = item.durationMs,
            imageBase64 = item.imageBase64,
            description = item.description,
            occurrenceDateMs = item.occurrenceDateMs,
            locationName = item.locationName,
            tags = parseTagsJson(item.tagsJson)
        )
        return true
    }

    fun playQueueItem(queueItem: QueueEntity, context: Context) = viewModelScope.launch {
        playQueueEntity(queueItem, context, resume = true)
    }

    // Save the current track's position, then switch. Public entry point for UI.
    // Hopped to the main thread: MediaController rejects calls from other threads.
    fun playFromQueueEntity(item: QueueEntity, context: Context) = viewModelScope.launch {
        saveCurrentTrackPosition()
        playQueueEntity(item, context, resume = true)
    }

    fun playNote(mediaId: Long, audioPositionMs: Long, context: Context) = viewModelScope.launch {
        saveCurrentTrackPosition()
        controller?.pause()
        val target = repo.promoteMediaToQueueTop(mediaId) ?: return@launch
        if (target.fileUrl.isEmpty() && target.localPath.isEmpty()) return@launch
        val url = if (target.localPath.isNotEmpty()) target.fileUrl else repo.resolveStreamUrl(target.fileUrl, target.mediaId)
        playUrl(
            url = url,
            localPath = target.localPath,
            title = target.title,
            mediaId = target.mediaId,
            context = context,
            startMs = audioPositionMs,
            autoplay = true,
            durationMs = target.durationMs,
            imageBase64 = target.imageBase64,
            description = target.description,
            occurrenceDateMs = target.occurrenceDateMs,
            locationName = target.locationName,
            tags = parseTagsJson(target.tagsJson)
        )
    }

    private suspend fun onTrackEnded() {
        // Finished track restarts from the beginning next time.
        _state.value.currentMediaId.takeIf { it != 0L }?.let { repo.updateQueueLastPosition(it, 0) }
        repo.popQueue()
        val next = skipToPlayableTop()
        val ctx = appContext
        when {
            next != null && ctx != null -> playQueueEntity(next, ctx, resume = true)
            next != null -> _state.value = _state.value.copy(isPlaying = false)
            else -> _state.value = _state.value.copy(
                isPlaying = false,
                currentTitle = "",
                currentMediaId = 0,
                currentImageBase64 = "",
                currentDescription = "",
                currentOccurrenceDateMs = 0,
                currentLocationName = "",
                currentTags = emptyList(),
                currentDurationMs = 0,
                currentPositionMs = 0
            )
        }
    }

    // The queue top is always the active track: after a delete the player must follow it.
    fun onQueueItemRemoved(removed: QueueEntity, context: Context) = viewModelScope.launch {
        if (removed.mediaId != _state.value.currentMediaId) return@launch
        val wasPlaying = _state.value.isPlaying
        val top = skipToPlayableTop()
        if (top != null) {
            playQueueEntity(top, context, resume = true, autoplay = wasPlaying)
        } else {
            controller?.stop()
            controller?.clearMediaItems()
            _state.value = _state.value.copy(
                isPlaying = false,
                currentTitle = "",
                currentMediaId = 0,
                currentImageBase64 = "",
                currentDurationMs = 0,
                currentPositionMs = 0
            )
        }
    }

    fun saveCurrentTrackPosition() {
        val mediaId = _state.value.currentMediaId
        if (mediaId == 0L) return
        // A finished track starts over next time.
        val pos = if (controller?.playbackState == Player.STATE_ENDED) 0
        else controller?.currentPosition ?: 0
        if (pos == 0L && controller?.playbackState != Player.STATE_ENDED) {
            // Player may not be ready yet (startup seek pending); don't clobber saved position.
            Log.d(TAG, "savePosition: skip mediaId=$mediaId pos=0 (not ended)")
            return
        }
        Log.d(TAG, "savePosition: mediaId=$mediaId pos=$pos ended=${controller?.playbackState == Player.STATE_ENDED}")
        viewModelScope.launch {
            repo.updateQueueLastPosition(mediaId, pos)
            // Favourites store the same per-track position, so switching back resumes too.
            repo.updateFavLastPosition(mediaId, pos)
        }
    }

    fun togglePlayPause() {
        controller?.let {
            if (it.isPlaying) {
                saveCurrentTrackPosition()
                it.pause()
            } else {
                it.play()
            }
        }
    }

    fun seekTo(posMs: Long) { controller?.seekTo(posMs) }

    fun play() { controller?.play() }

    fun skipForward(ms: Long = SEEK_STEP_MS) {
        controller?.let { c ->
            val target = c.currentPosition + ms
            val dur = c.duration
            c.seekTo(if (dur > 0) target.coerceAtMost(dur) else target)
        }
    }

    fun skipBack(ms: Long = SEEK_STEP_MS) {
        controller?.let { c -> c.seekTo((c.currentPosition - ms).coerceAtLeast(0)) }
    }

    fun currentPosition(): Long = controller?.currentPosition ?: 0

    fun savePlaybackPosition(isQueue: Boolean) {
        viewModelScope.launch {
            val pos = controller?.currentPosition ?: 0
            if (isQueue) repo.saveCurrentQueuePosition(0, pos)
            else repo.saveCurrentFavPosition(0, pos)
        }
    }

    override fun onCleared() {
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        controllerFuture = null
        super.onCleared()
    }

    class Factory(private val repo: MediaRepository) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            @Suppress("UNCHECKED_CAST")
            return PlayerViewModel(repo) as T
        }
    }

    private fun parseTagsJson(json: String): List<su.bvgm.data.model.TagItem> =
        runCatching {
            val arr = org.json.JSONArray(json)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                su.bvgm.data.model.TagItem(o.optLong("id"), o.optString("name"))
            }
        }.getOrDefault(emptyList())

    companion object {
        private const val TAG = "BvgmTrace"
        const val SEEK_STEP_MS = 5_000L
    }
}
