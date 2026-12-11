package su.bvgm.data.repository

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import su.bvgm.MediaFilter
import su.bvgm.data.db.*
import su.bvgm.data.model.*
import su.bvgm.grpc.GrpcClient
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URL

class MediaRepository(private val context: Context) {

    private val db = AppDatabase.getInstance(context)
    private val favDao = db.favouritesDao()
    private val queueDao = db.queueDao()
    private val notesDao = db.trackNotesDao()
    private val settingsDao = db.settingsDao()

    private var grpcClient: GrpcClient? = null

    // ── Settings ──────────────────────────────────────────────────────────────

    suspend fun getSettings(): AppSettings = withContext(Dispatchers.IO) {
        val e = settingsDao.get() ?: SettingsEntity().also { settingsDao.save(it) }
        AppSettings(
            id = e.id,
            downloadPath = e.downloadPath.ifEmpty { defaultDownloadDir() },
            serverHost = e.serverHost,
            serverPort = e.serverPort,
            useTls = e.useTls,
            currentQueuePosition = e.currentQueuePosition,
            currentFavPosition = e.currentFavPosition,
            currentPlaybackMs = e.currentPlaybackMs
        )
    }

    suspend fun saveSettings(s: AppSettings) = withContext(Dispatchers.IO) {
        settingsDao.save(SettingsEntity(
            id = 1,
            downloadPath = s.downloadPath,
            serverHost = s.serverHost,
            serverPort = s.serverPort,
            useTls = s.useTls,
            currentQueuePosition = s.currentQueuePosition,
            currentFavPosition = s.currentFavPosition,
            currentPlaybackMs = s.currentPlaybackMs
        ))
        resetGrpcClient()
    }

    suspend fun changeDownloadPath(newPath: String) = withContext(Dispatchers.IO) {
        val settings = getSettings()
        val oldDir = File(settings.downloadPath)
        val newDir = File(newPath).also { it.mkdirs() }
        if (oldDir.exists()) {
            oldDir.listFiles()?.forEach { file ->
                try { file.copyTo(File(newDir, file.name), overwrite = true); file.delete() }
                catch (e: Exception) { Log.e("Repo", "Move failed: ${e.message}") }
            }
        }
        settingsDao.updateDownloadPath(newPath)
        // Update local paths in favourites and queue
        updateLocalPaths(oldDir.absolutePath, newDir.absolutePath)
    }

    private suspend fun updateLocalPaths(oldBase: String, newBase: String) {
        favDao.getAllOnce().forEach { fav ->
            if (fav.localPath.startsWith(oldBase)) {
                val newPath = fav.localPath.replace(oldBase, newBase)
                favDao.insert(fav.copy(localPath = newPath))
            }
        }
        queueDao.getAllOnce().forEach { item ->
            if (item.localPath.startsWith(oldBase)) {
                val newPath = item.localPath.replace(oldBase, newBase)
                queueDao.insert(item.copy(localPath = newPath))
            }
        }
    }

    fun defaultDownloadDir(): String =
        (context.getExternalFilesDir(null) ?: context.filesDir).absolutePath + "/downloads"

    // ── gRPC ─────────────────────────────────────────────────────────────────

    private suspend fun getGrpc(): GrpcClient {
        if (grpcClient == null) {
            val s = getSettings()
            grpcClient = GrpcClient(s.serverHost, s.serverPort, s.useTls)
        }
        return grpcClient!!
    }

    // Non-suspend version for use inside flow builders
    private fun getGrpcSync(): GrpcClient {
        if (grpcClient == null) {
            val s = runBlocking { getSettings() }
            grpcClient = GrpcClient(s.serverHost, s.serverPort, s.useTls)
        }
        return grpcClient!!
    }

    @Volatile private var audioStreamBaseUrl: String? = null

    private fun resetGrpcClient() {
        grpcClient?.shutdown()
        grpcClient = null
        audioStreamBaseUrl = null
    }

    suspend fun getServerConfig(): ServerConfig = withContext(Dispatchers.IO) {
        Log.d("Repo", "getServerConfig: requesting ConfigService.GetConfig")
        val r = getGrpc().getConfig()
        val config = ServerConfig(
            serverVersion = r.serverVersion,
            audioStreamBaseUrl = r.audioStreamBaseUrl
        )
        Log.i("Repo", "getServerConfig: serverVersion='${config.serverVersion}' audio_stream_base_url='${config.audioStreamBaseUrl}'")
        config
    }

    // Audio base URL comes from server config; no hardcoded fallback.
    private suspend fun audioBaseUrl(): String {
        audioStreamBaseUrl?.let {
            Log.d("Repo", "audioBaseUrl: using cached '$it'")
            return it
        }
        val base = getServerConfig().audioStreamBaseUrl.trimEnd('/')
        require(base.isNotEmpty()) { "Server config returned empty audio_stream_base_url" }
        audioStreamBaseUrl = base
        Log.d("Repo", "audioBaseUrl: cached '$base'")
        return base
    }

    fun searchMedia(filter: MediaFilter): Flow<SearchResultItem.AudioFile> {
        return flow {
            val base = audioBaseUrl()
            getGrpcSync().getMediaListByFilter(filter).collect { unit ->
                emit(SearchResultItem.AudioFile(
                    id = unit.id,
                    title = unit.title,
                    teaser = unit.teaser,
                    fileUrl = audioUrl(base, unit.id, unit.fileUrl),
                    localPath = localPathForUrl(unit.fileUrl),
                    imageBase64 = unit.imageBase64,
                    durationMs = unit.duration?.seconds?.times(1000) ?: 0
                ))
            }
        }.flowOn(Dispatchers.IO)
    }

    fun searchCollections(id: Long): Flow<SearchResultItem.AudioCollection> {
        return flow {
            getGrpcSync().getCollections(id).collect { col ->
                emit(SearchResultItem.AudioCollection(
                    id = col.id,
                    shortName = col.shortName,
                    fullName = col.fullName,
                    annotation = col.annotation,
                    imageBase64 = col.imageBase64
                ))
            }
        }.flowOn(Dispatchers.IO)
    }

    // ── Download ─────────────────────────────────────────────────────────────

    suspend fun downloadFile(url: String, onProgress: (Int) -> Unit = {}): String =
        withContext(Dispatchers.IO) {
            val settings = getSettings()
            val dir = File(settings.downloadPath).also { it.mkdirs() }
            val fileName = url.substringAfterLast("/").substringBefore("?").let {
                if (it.isEmpty()) "audio_${System.currentTimeMillis()}.mp3" else it
            }
            val destFile = File(dir, fileName)
            if (destFile.exists()) return@withContext destFile.absolutePath
            try {
                val connection = URL(url).openConnection().also { it.connect() }
                val total = connection.contentLength
                FileOutputStream(destFile).use { out ->
                    connection.getInputStream().use { input ->
                        val buf = ByteArray(8192)
                        var downloaded = 0L
                        var len: Int
                        while (input.read(buf).also { len = it } != -1) {
                            out.write(buf, 0, len)
                            downloaded += len
                            if (total > 0) onProgress((downloaded * 100 / total).toInt())
                        }
                    }
                }
                onProgress(100)
                destFile.absolutePath
            } catch (e: Exception) {
                Log.e("Repo", "Download failed: ${e.message}")
                destFile.delete()
                ""
            }
        }

    // The server returns a bare file name; stream URL is built from server config.
    private fun audioUrl(base: String, id: Long, raw: String): String =
        if (raw.startsWith("http://") || raw.startsWith("https://")) raw
        else "$base/audio/$id"

    private fun localPathForUrl(url: String): String {        if (url.isEmpty()) return ""
        val settings = runBlocking { getSettings() }
        val fileName = url.substringAfterLast("/").substringBefore("?")
        val file = File(settings.downloadPath, fileName)
        return if (file.exists()) file.absolutePath else ""
    }

    // ── Favourites ────────────────────────────────────────────────────────────

    fun getFavourites(): Flow<List<FavouriteEntity>> = favDao.getAll()

    suspend fun addToFavourites(item: SearchResultItem) = withContext(Dispatchers.IO) {
        when (item) {
            is SearchResultItem.AudioFile -> {
                if (favDao.exists(item.id, false) > 0) return@withContext
                val pos = (favDao.maxPosition() ?: -1) + 1
                favDao.insert(FavouriteEntity(
                    mediaId = item.id, isCollection = false, position = pos,
                    title = item.title, fileUrl = item.fileUrl,
                    localPath = item.localPath, imageBase64 = item.imageBase64,
                    durationMs = item.durationMs
                ))
            }
            is SearchResultItem.AudioCollection -> {
                if (favDao.exists(item.id, true) > 0) return@withContext
                val pos = (favDao.maxPosition() ?: -1) + 1
                favDao.insert(FavouriteEntity(
                    mediaId = item.id, isCollection = true, position = pos,
                    title = item.fullName, fileUrl = "", localPath = "",
                    imageBase64 = item.imageBase64, durationMs = 0
                ))
            }
        }
    }

    suspend fun removeFavourite(id: Long) = withContext(Dispatchers.IO) {
        favDao.deleteById(id)
    }

    suspend fun saveCurrentFavPosition(pos: Int, ms: Long) = withContext(Dispatchers.IO) {
        settingsDao.updateFavPlayback(pos, ms)
    }

    // ── Queue (FIFO) ──────────────────────────────────────────────────────────

    fun getQueue(): Flow<List<QueueEntity>> = queueDao.getAll()

    suspend fun getQueueOnce(): List<QueueEntity> = withContext(Dispatchers.IO) { queueDao.getAllOnce() }

    // Upsert (REPLACE keeps ids) so observers of the Flow see the new order.
    private suspend fun reassignQueuePositions(target: QueueEntity, all: List<QueueEntity>) {
        val reordered = listOf(target.copy(position = 0)) +
            all.filter { it.id != target.id }.mapIndexed { i, it -> it.copy(position = i + 1) }
        reordered.forEach { queueDao.insert(it) }
    }

    suspend fun promoteQueueItemToTop(id: Long): QueueEntity? = withContext(Dispatchers.IO) {
        val all = queueDao.getAllOnce()
        val target = all.find { it.id == id } ?: return@withContext null
        if (all.firstOrNull()?.id == id) return@withContext target
        reassignQueuePositions(target, all)
        target.copy(position = 0)
    }

    suspend fun playFavouriteNow(fav: FavouriteEntity): QueueEntity = withContext(Dispatchers.IO) {
        val all = queueDao.getAllOnce()
        val existing = all.find { it.mediaId == fav.mediaId && it.isCollection == fav.isCollection }
        val target = existing?.copy(
            position = 0,
            lastPositionMs = if (existing.lastPositionMs > 0) existing.lastPositionMs else fav.lastPositionMs
        ) ?: QueueEntity(
            mediaId = fav.mediaId, isCollection = fav.isCollection, position = 0,
            title = fav.title, fileUrl = fav.fileUrl, localPath = fav.localPath,
            imageBase64 = fav.imageBase64, durationMs = fav.durationMs,
            lastPositionMs = fav.lastPositionMs
        )
        reassignQueuePositions(target, all)
        target
    }

    suspend fun addToQueue(item: SearchResultItem) = withContext(Dispatchers.IO) {
        val pos = (queueDao.maxPosition() ?: -1) + 1
        when (item) {
            is SearchResultItem.AudioFile ->
                queueDao.insert(QueueEntity(
                    mediaId = item.id, isCollection = false, position = pos,
                    title = item.title, fileUrl = item.fileUrl,
                    localPath = item.localPath, imageBase64 = item.imageBase64,
                    durationMs = item.durationMs
                ))
            is SearchResultItem.AudioCollection ->
                queueDao.insert(QueueEntity(
                    mediaId = item.id, isCollection = true, position = pos,
                    title = item.fullName, fileUrl = "", localPath = "",
                    imageBase64 = item.imageBase64, durationMs = 0
                ))
        }
    }

    suspend fun addFavouriteToQueue(fav: FavouriteEntity) = withContext(Dispatchers.IO) {
        val pos = (queueDao.maxPosition() ?: -1) + 1
        queueDao.insert(QueueEntity(
            mediaId = fav.mediaId, isCollection = fav.isCollection, position = pos,
            title = fav.title, fileUrl = fav.fileUrl, localPath = fav.localPath,
            imageBase64 = fav.imageBase64, durationMs = fav.durationMs
        ))
    }

    suspend fun peekQueue(): QueueEntity? = withContext(Dispatchers.IO) { queueDao.peekFirst() }

    suspend fun popQueue() = withContext(Dispatchers.IO) { queueDao.removeFirst() }

    suspend fun removeQueueItem(id: Long) = withContext(Dispatchers.IO) { queueDao.deleteById(id) }

    suspend fun updateQueueLastPosition(mediaId: Long, posMs: Long) = withContext(Dispatchers.IO) {
        queueDao.updateLastPosition(mediaId, posMs)
    }

    suspend fun updateFavLastPosition(mediaId: Long, posMs: Long) = withContext(Dispatchers.IO) {
        favDao.updateLastPosition(mediaId, posMs)
    }

    suspend fun queueCount(): Int = withContext(Dispatchers.IO) { queueDao.count() }

    suspend fun saveCurrentQueuePosition(pos: Int, ms: Long) = withContext(Dispatchers.IO) {
        settingsDao.updateQueuePlayback(pos, ms)
    }

    // ── Track Notes ───────────────────────────────────────────────────────────

    fun getAllNotes(): Flow<List<TrackNoteEntity>> = notesDao.getAll()

    fun getNotesForMedia(mediaId: Long): Flow<List<TrackNoteEntity>> = notesDao.getForMedia(mediaId)

    suspend fun addNote(note: TrackNoteEntity): Long = withContext(Dispatchers.IO) {
        notesDao.insert(note)
    }

    suspend fun addNoteAutoNumbered(
        mediaId: Long,
        mediaTitle: String,
        audioPosition: Long,
        text: String
    ): Long = withContext(Dispatchers.IO) {
        val n = notesDao.nextNumber(mediaId)
        notesDao.insert(
            TrackNoteEntity(
                mediaId = mediaId,
                mediaTitle = mediaTitle,
                number = n,
                color = NOTE_COLORS[(n - 1).mod(NOTE_COLORS.size)],
                audioPosition = audioPosition,
                text = text
            )
        )
    }

    suspend fun deleteNote(id: Long) = withContext(Dispatchers.IO) { notesDao.deleteById(id) }

    suspend fun updateNote(note: TrackNoteEntity) = withContext(Dispatchers.IO) { notesDao.update(note) }

    suspend fun exportNotes(): List<TrackNoteEntity> = withContext(Dispatchers.IO) { notesDao.getAllOnce() }

    suspend fun importNotes(notes: List<TrackNoteEntity>) = withContext(Dispatchers.IO) {
        notes.forEach { notesDao.insert(it.copy(id = 0)) }
    }

    // ── Backup / Restore ──────────────────────────────────────────────────────

    suspend fun exportBackup(includeSettings: Boolean, includeLibrary: Boolean): String =
        withContext(Dispatchers.IO) {
            val root = JSONObject()
            root.put("format", "bvgm-backup")
            root.put("version", 1)
            root.put("exportedAt", System.currentTimeMillis())

            if (includeSettings) {
                val s = getSettings()
                val js = JSONObject()
                js.put("downloadPath", s.downloadPath)
                js.put("serverHost", s.serverHost)
                js.put("serverPort", s.serverPort)
                js.put("useTls", s.useTls)
                js.put("currentQueuePosition", s.currentQueuePosition)
                js.put("currentFavPosition", s.currentFavPosition)
                js.put("currentPlaybackMs", s.currentPlaybackMs)
                root.put("settings", js)
            }

            if (includeLibrary) {
                val qArr = JSONArray()
                queueDao.getAllOnce().forEach { q ->
                    val o = JSONObject()
                    o.put("mediaId", q.mediaId)
                    o.put("isCollection", q.isCollection)
                    o.put("position", q.position)
                    o.put("title", q.title)
                    o.put("fileUrl", q.fileUrl)
                    o.put("localPath", q.localPath)
                    o.put("imageBase64", q.imageBase64)
                    o.put("durationMs", q.durationMs)
                    o.put("lastPositionMs", q.lastPositionMs)
                    qArr.put(o)
                }
                root.put("queue", qArr)

                val fArr = JSONArray()
                favDao.getAllOnce().forEach { f ->
                    val o = JSONObject()
                    o.put("mediaId", f.mediaId)
                    o.put("isCollection", f.isCollection)
                    o.put("position", f.position)
                    o.put("title", f.title)
                    o.put("fileUrl", f.fileUrl)
                    o.put("localPath", f.localPath)
                    o.put("imageBase64", f.imageBase64)
                    o.put("durationMs", f.durationMs)
                    o.put("lastPositionMs", f.lastPositionMs)
                    fArr.put(o)
                }
                root.put("favourites", fArr)

                val nArr = JSONArray()
                notesDao.getAllOnce().forEach { n ->
                    val o = JSONObject()
                    o.put("mediaId", n.mediaId)
                    o.put("mediaTitle", n.mediaTitle)
                    o.put("number", n.number)
                    o.put("color", n.color)
                    o.put("audioPosition", n.audioPosition)
                    o.put("text", n.text)
                    o.put("createdAt", n.createdAt)
                    nArr.put(o)
                }
                root.put("trackNotes", nArr)
            }

            root.toString()
        }

    suspend fun importBackup(json: String, restoreSettings: Boolean, restoreLibrary: Boolean) =
        withContext(Dispatchers.IO) {
            val root = JSONObject(json)
            require(root.optString("format") == "bvgm-backup") { "Unsupported backup format" }

            if (restoreSettings && root.has("settings")) {
                val js = root.getJSONObject("settings")
                val current = getSettings()
                saveSettings(
                    current.copy(
                        downloadPath = js.optString("downloadPath", current.downloadPath),
                        serverHost = js.optString("serverHost", current.serverHost),
                        serverPort = js.optInt("serverPort", current.serverPort),
                        useTls = js.optBoolean("useTls", current.useTls),
                        currentQueuePosition = js.optInt("currentQueuePosition", current.currentQueuePosition),
                        currentFavPosition = js.optInt("currentFavPosition", current.currentFavPosition),
                        currentPlaybackMs = js.optLong("currentPlaybackMs", current.currentPlaybackMs)
                    )
                )
            }

            if (restoreLibrary) {
                if (root.has("queue")) {
                    val arr = root.getJSONArray("queue")
                    val items = ArrayList<QueueEntity>(arr.length())
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        items.add(
                            QueueEntity(
                                mediaId = o.optLong("mediaId"),
                                isCollection = o.optBoolean("isCollection"),
                                position = o.optInt("position", i),
                                title = o.optString("title"),
                                fileUrl = o.optString("fileUrl"),
                                localPath = o.optString("localPath"),
                                imageBase64 = o.optString("imageBase64"),
                                durationMs = o.optLong("durationMs"),
                                lastPositionMs = o.optLong("lastPositionMs")
                            )
                        )
                    }
                    queueDao.deleteAll()
                    if (items.isNotEmpty()) queueDao.insertAll(items)
                }

                if (root.has("favourites")) {
                    val arr = root.getJSONArray("favourites")
                    val items = ArrayList<FavouriteEntity>(arr.length())
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        items.add(
                            FavouriteEntity(
                                mediaId = o.optLong("mediaId"),
                                isCollection = o.optBoolean("isCollection"),
                                position = o.optInt("position", i),
                                title = o.optString("title"),
                                fileUrl = o.optString("fileUrl"),
                                localPath = o.optString("localPath"),
                                imageBase64 = o.optString("imageBase64"),
                                durationMs = o.optLong("durationMs"),
                                lastPositionMs = o.optLong("lastPositionMs")
                            )
                        )
                    }
                    favDao.deleteAll()
                    if (items.isNotEmpty()) favDao.insertAll(items)
                }

                if (root.has("trackNotes")) {
                    val arr = root.getJSONArray("trackNotes")
                    val items = ArrayList<TrackNoteEntity>(arr.length())
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        items.add(
                            TrackNoteEntity(
                                mediaId = o.optLong("mediaId"),
                                mediaTitle = o.optString("mediaTitle"),
                                number = o.optInt("number"),
                                color = o.optLong("color", DEFAULT_NOTE_COLOR),
                                audioPosition = o.optLong("audioPosition"),
                                text = o.optString("text"),
                                createdAt = o.optLong("createdAt", System.currentTimeMillis())
                            )
                        )
                    }
                    notesDao.deleteAll()
                    if (items.isNotEmpty()) notesDao.insertAll(items)
                }
            }
        }

    // ── File utils ────────────────────────────────────────────────────────────

    fun moveFile(src: File, destDir: File): File {
        destDir.mkdirs()
        val dest = File(destDir, src.name)
        FileInputStream(src).use { input ->
            FileOutputStream(dest).use { output -> input.copyTo(output) }
        }
        src.delete()
        return dest
    }
}
