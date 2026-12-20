package su.bvgm.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceInputStream
import androidx.media3.datasource.DataSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import su.bvgm.player.AudioCache
import java.io.File

object ClipShare {

    private const val CLIPS_DIR = "shared_clips"

    /**
     * Cuts [startMs]..[endMs] from a local MP3 file or a remote/cached stream and opens the share sheet.
     * Prefers local [sourcePath]; falls back to [sourceUrl] via Media3 cache-aware DataSource.
     */
    @androidx.annotation.OptIn(UnstableApi::class)
    suspend fun exportAndShareMp3Clip(
        context: Context,
        sourcePath: String,
        sourceUrl: String,
        startMs: Long,
        endMs: Long,
        mediaId: Long,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(endMs > startMs) { "Invalid clip range" }
            val local = sourcePath.takeIf { it.isNotBlank() && !it.startsWith("content://") }?.let(::File)
            val hasLocal = local?.isFile == true
            val hasUrl = sourceUrl.startsWith("http://") || sourceUrl.startsWith("https://")
            require(hasLocal || hasUrl) { "No local file or stream URL" }

            val clipsDir = File(context.cacheDir, CLIPS_DIR).apply { mkdirs() }
            // keep cache small: remove old clips before writing a new one
            clipsDir.listFiles()?.forEach { it.delete() }

            val safeId = if (mediaId > 0) mediaId else System.currentTimeMillis()
            val outFile = File(clipsDir, "clip_${safeId}_${startMs}_${endMs}.mp3")
            if (hasLocal) {
                Mp3ClipCutter.cut(local!!, startMs, endMs, outFile)
            } else {
                cutFromUrl(context, sourceUrl, startMs, endMs, outFile)
            }

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile,
            )
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "audio/mpeg"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(send, context.getString(su.bvgm.R.string.clip_share_title)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
    }

    @UnstableApi
    private fun cutFromUrl(context: Context, url: String, startMs: Long, endMs: Long, outFile: File) {
        val dataSource = AudioCache.dataSourceFactory(context.applicationContext).createDataSource()
        val spec = DataSpec.Builder().setUri(Uri.parse(url)).build()
        // DataSourceInputStream opens and closes the DataSource.
        DataSourceInputStream(dataSource, spec).use { input ->
            Mp3ClipCutter.cut(input, startMs, endMs, outFile)
        }
    }
}
