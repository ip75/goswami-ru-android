package su.bvgm.service

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.wav.WavExtractor
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import su.bvgm.player.AudioCache
import su.bvgm.ui.main.MainActivity

@UnstableApi
class PlayerService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer

    override fun onCreate() {
        super.onCreate()
        val audioAttr = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()

        // Try WavExtractor last: RIFF-wrapped MP3 (WAV type 85) is not supported by WavExtractor.
        val defaultExtractors = DefaultExtractorsFactory()
        val extractorsFactory = ExtractorsFactory {
            val all = defaultExtractors.createExtractors()
            val (wav, rest) = all.partition { it is WavExtractor }
            (rest + wav).toTypedArray()
        }
        val mediaSourceFactory = DefaultMediaSourceFactory(this, extractorsFactory)
            .setDataSourceFactory(AudioCache.dataSourceFactory(this))

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttr, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        val sessionIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionIntent)
            .setCallback(object : MediaSession.Callback {
                override fun onPlaybackResumption(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo
                ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
                    Futures.immediateFuture(playbackResumptionResult(mediaSession.player))
            })
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player ?: return
        if (!player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }
}

@UnstableApi
internal fun playbackResumptionResult(player: Player): MediaSession.MediaItemsWithStartPosition =
    playbackResumptionResult(
        itemCount = player.mediaItemCount,
        items = { (0 until player.mediaItemCount).map { player.getMediaItemAt(it) } },
        currentIndex = player.currentMediaItemIndex,
        currentPosition = player.currentPosition,
    )

@UnstableApi
internal fun playbackResumptionResult(
    itemCount: Int,
    items: () -> List<androidx.media3.common.MediaItem>,
    currentIndex: Int,
    currentPosition: Long,
): MediaSession.MediaItemsWithStartPosition {
    if (itemCount == 0) {
        return MediaSession.MediaItemsWithStartPosition(emptyList(), C.INDEX_UNSET, C.TIME_UNSET)
    }
    return MediaSession.MediaItemsWithStartPosition(items(), currentIndex, currentPosition)
}
