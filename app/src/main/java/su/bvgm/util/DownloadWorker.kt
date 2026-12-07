package su.bvgm.util

import android.content.Context
import androidx.work.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import su.bvgm.BvgmApplication
import java.io.File
import java.io.FileOutputStream
import java.net.URL

class DownloadWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    companion object {
        const val KEY_URL = "url"
        const val KEY_DEST_PATH = "dest_path"
        const val KEY_OUTPUT_PATH = "output_path"

        fun enqueue(context: Context, url: String, destPath: String): OneTimeWorkRequest {
            val data = workDataOf(KEY_URL to url, KEY_DEST_PATH to destPath)
            return OneTimeWorkRequestBuilder<DownloadWorker>()
                .setInputData(data)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()
                .also { WorkManager.getInstance(context).enqueue(it) }
        }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val url = inputData.getString(KEY_URL) ?: return@withContext Result.failure()
        val destPath = inputData.getString(KEY_DEST_PATH) ?: return@withContext Result.failure()

        val destFile = File(destPath)
        if (destFile.exists()) {
            return@withContext Result.success(
                workDataOf(KEY_OUTPUT_PATH to destFile.absolutePath)
            )
        }

        try {
            destFile.parentFile?.mkdirs()
            val connection = URL(url).openConnection().also { it.connect() }
            val total = connection.contentLength
            FileOutputStream(destFile).use { out ->
                connection.getInputStream().use { input ->
                    val buf = ByteArray(8192)
                    var downloaded = 0
                    var len: Int
                    while (input.read(buf).also { len = it } != -1) {
                        out.write(buf, 0, len)
                        downloaded += len
                        if (total > 0) {
                            setProgress(workDataOf("progress" to (downloaded * 100 / total)))
                        }
                    }
                }
            }
            Result.success(workDataOf(KEY_OUTPUT_PATH to destFile.absolutePath))
        } catch (e: Exception) {
            destFile.delete()
            Result.failure(workDataOf("error" to e.message))
        }
    }
}
