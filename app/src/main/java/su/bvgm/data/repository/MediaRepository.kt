package su.bvgm.data.repository

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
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

class MediaRepository(private val context: Context) {

    private val db = AppDatabase.getInstance(context)
    private val favDao = db.favouritesDao()
    private val playlistsDao = db.playlistsDao()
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
        val newDir = File(newPath).also { it.mkdirs() }
        val settings = getSettings()
        val oldDir = File(settings.downloadPath)
        if (oldDir.absolutePath == newDir.absolutePath) {
            settingsDao.updateDownloadPath(newDir.absolutePath)
            return@withContext
        }
        if (oldDir.exists()) {
            oldDir.listFiles()?.forEach { file ->
                if (file.isDirectory) return@forEach
                val dest = File(newDir, file.name)
                if (file.absolutePath == dest.absolutePath) return@forEach
                try {
                    file.copyTo(dest, overwrite = true)
                    file.delete()
                } catch (e: Exception) {
                    Log.e("Repo", "Move failed: ${file.name} -> ${dest.absolutePath}: ${e.message}")
                }
            }
        }
        settingsDao.updateDownloadPath(newDir.absolutePath)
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
            val downloadDir = File(getSettings().downloadPath)
            getGrpcSync().getMediaListByFilter(filter).collect { unit ->
                emit(SearchResultItem.AudioFile(
                    id = unit.id,
                    title = unit.title,
                    teaser = unit.teaser,
                    fileUrl = audioUrl(base, unit.id, unit.fileUrl),
                    localPath = localPathForUrl(downloadDir, unit.id, unit.fileUrl),
                    imageBase64 = unit.imageBase64,
                    durationMs = if (unit.hasDuration()) unit.duration.seconds * 1000 else 0,
                    description = unit.description,
                    occurrenceDateMs = if (unit.hasOccurrenceDate()) unit.occurrenceDate.seconds * 1000 else 0,
                    locationName = if (unit.hasLocation()) unit.location.name else "",
                    tags = unit.tagsList.map { TagItem(it.id, it.name) }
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

    fun searchTags(tokens: List<String>, pageNumber: Int, pageSize: Int = 30): Flow<TagItem> = flow {
        getGrpcSync().getTags(tokens, pageNumber, pageSize).collect { tag ->
            emit(TagItem(id = tag.id, name = tag.name))
        }
    }.flowOn(Dispatchers.IO)

    private fun tagsToJson(tags: List<TagItem>): String {
        val arr = JSONArray()
        tags.forEach { t -> arr.put(JSONObject().put("id", t.id).put("name", t.name)) }
        return arr.toString()
    }

    // ── Download / local files ───────────────────────────────────────────────

    // The server returns a bare file name; stream URL is built from server config.
    // Prefer config-built URL for known media IDs (also upgrades stale http:// URLs after TLS migration).
    private fun audioUrl(base: String, id: Long, raw: String): String =
        when {
            id > 0 && base.isNotEmpty() -> "$base/audio/$id"
            raw.startsWith("http://") || raw.startsWith("https://") -> raw
            else -> "$base/audio/$id"
        }

    private fun localPathForUrl(downloadDir: File, mediaId: Long, rawFileUrl: String): String {
        val candidates = buildList {
            val byName = rawFileUrl.substringAfterLast("/").substringBefore("?")
            if (byName.isNotEmpty()) add(byName)
            if (mediaId > 0) add("$mediaId.mp3")
            if (mediaId > 0) add(mediaId.toString())
        }
        return candidates.asSequence()
            .map { File(downloadDir, it) }
            .firstOrNull { it.exists() && it.length() > 0 }
            ?.absolutePath ?: ""
    }

    suspend fun resolveStreamUrl(fileUrl: String, mediaId: Long): String = withContext(Dispatchers.IO) {
        runCatching { audioUrl(audioBaseUrl(), mediaId, fileUrl) }.getOrElse { fileUrl }
    }

    suspend fun downloadTrack(mediaId: Long, url: String): String = withContext(Dispatchers.IO) {
        require(mediaId > 0) { "Invalid mediaId" }
        val resolvedUrl = resolveStreamUrl(url, mediaId)
        require(resolvedUrl.startsWith("http://") || resolvedUrl.startsWith("https://")) { "No download URL" }
        val downloadPath = getSettings().downloadPath.ifEmpty { defaultDownloadDir() }
        if (downloadPath.startsWith("content://")) {
            downloadTrackToSaf(mediaId, resolvedUrl, downloadPath)
        } else {
            downloadTrackToFile(mediaId, resolvedUrl, File(downloadPath))
        }
    }

    private suspend fun downloadTrackToSaf(mediaId: Long, url: String, treeUriStr: String): String {
        val treeUri = android.net.Uri.parse(treeUriStr)
        val dir = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IllegalStateException("Cannot access download folder")
        val name = "$mediaId.mp3"
        dir.findFile(name)?.let { existing ->
            if (existing.length() > 0) {
                val uri = existing.uri.toString()
                queueDao.updateLocalPath(mediaId, uri)
                favDao.updateLocalPath(mediaId, uri)
                return uri
            }
        }
        val tmpName = "$mediaId.mp3.tmp"
        val tmpDoc = dir.findFile(tmpName) ?: dir.createFile("audio/mpeg", tmpName)
            ?: throw IllegalStateException("Cannot create download file")
        val existingSize = tmpDoc.length().coerceAtLeast(0)
        val conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
            if (existingSize > 0) setRequestProperty("Range", "bytes=$existingSize-")
            connect()
        }
        val code = conn.responseCode
        val append = when (code) {
            java.net.HttpURLConnection.HTTP_PARTIAL -> true
            java.net.HttpURLConnection.HTTP_OK -> false
            416 -> {
                conn.disconnect()
                if (tmpDoc.length() > 0L) {
                    val finalUri = finalizeSafTmp(dir, tmpDoc, name)
                    queueDao.updateLocalPath(mediaId, finalUri)
                    favDao.updateLocalPath(mediaId, finalUri)
                    return finalUri
                }
                throw IllegalStateException("HTTP $code")
            }
            else -> {
                conn.disconnect()
                throw IllegalStateException("HTTP $code")
            }
        }
        try {
            conn.getInputStream().use { input ->
                context.contentResolver.openOutputStream(tmpDoc.uri, if (append) "wa" else "w")?.use { output ->
                    input.copyTo(output)
                } ?: throw IllegalStateException("Cannot open download file")
            }
        } finally {
            conn.disconnect()
        }
        val finalUri = finalizeSafTmp(dir, tmpDoc, name)
        queueDao.updateLocalPath(mediaId, finalUri)
        favDao.updateLocalPath(mediaId, finalUri)
        return finalUri
    }

    private fun finalizeSafTmp(
        dir: androidx.documentfile.provider.DocumentFile,
        tmpDoc: androidx.documentfile.provider.DocumentFile,
        finalName: String
    ): String {
        dir.findFile(finalName)?.delete()
        val renamed = tmpDoc.renameTo(finalName)
        val finalDoc = if (renamed) tmpDoc else {
            // Fallback: copy then delete tmp
            val target = dir.createFile("audio/mpeg", finalName)
                ?: throw IllegalStateException("Cannot create final file")
            context.contentResolver.openInputStream(tmpDoc.uri).use { input ->
                context.contentResolver.openOutputStream(target.uri, "w").use { output ->
                    if (input == null || output == null) throw IllegalStateException("Cannot finalize download")
                    input.copyTo(output)
                }
            }
            tmpDoc.delete()
            target
        }
        return finalDoc.uri.toString()
    }

    private suspend fun downloadTrackToFile(mediaId: Long, url: String, dir: File): String {
        dir.mkdirs()
        val dest = File(dir, "$mediaId.mp3")
        if (dest.exists() && dest.length() > 0) {
            queueDao.updateLocalPath(mediaId, dest.absolutePath)
            favDao.updateLocalPath(mediaId, dest.absolutePath)
            return dest.absolutePath
        }
        val tmp = File(dir, "$mediaId.mp3.tmp")
        var downloaded = if (tmp.exists()) tmp.length() else 0L
        try {
            val conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
                if (downloaded > 0) setRequestProperty("Range", "bytes=$downloaded-")
                connect()
            }
            val code = conn.responseCode
            val append = when (code) {
                java.net.HttpURLConnection.HTTP_PARTIAL -> true
                java.net.HttpURLConnection.HTTP_OK -> {
                    downloaded = 0
                    false
                }
                416 -> {
                    conn.disconnect()
                    if (tmp.length() > 0L) {
                        if (dest.exists()) dest.delete()
                        check(tmp.renameTo(dest)) { "Cannot move downloaded file" }
                        queueDao.updateLocalPath(mediaId, dest.absolutePath)
                        favDao.updateLocalPath(mediaId, dest.absolutePath)
                        return dest.absolutePath
                    }
                    throw IllegalStateException("HTTP $code")
                }
                else -> {
                    conn.disconnect()
                    throw IllegalStateException("HTTP $code")
                }
            }
            conn.getInputStream().use { input ->
                java.io.FileOutputStream(tmp, append).use { output -> input.copyTo(output) }
            }
            conn.disconnect()
            if (dest.exists()) dest.delete()
            check(tmp.renameTo(dest)) { "Cannot move downloaded file" }
            queueDao.updateLocalPath(mediaId, dest.absolutePath)
            favDao.updateLocalPath(mediaId, dest.absolutePath)
            return dest.absolutePath
        } catch (e: Exception) {
            // Keep .tmp for resume on next attempt.
            if (tmp.exists() && tmp.length() == 0L) tmp.delete()
            throw e
        }
    }

    // ── Favourites / Playlists ────────────────────────────────────────────────

    fun getFavourites(): Flow<List<FavouriteEntity>> = favDao.getAll()
    fun getRootFavourites(): Flow<List<FavouriteEntity>> = favDao.getRoot()
    fun getFavouritesByPlaylist(playlistId: Long): Flow<List<FavouriteEntity>> = favDao.getByPlaylist(playlistId)
    fun getPlaylists(): Flow<List<PlaylistWithCount>> = playlistsDao.getAllWithCount()
    suspend fun getPlaylistsOnce(): List<PlaylistEntity> = withContext(Dispatchers.IO) { playlistsDao.getAllOnce() }

    suspend fun addToFavourites(item: SearchResultItem) = withContext(Dispatchers.IO) {
        when (item) {
            is SearchResultItem.AudioFile -> {
                if (favDao.exists(item.id, false) > 0) return@withContext
                val pos = (favDao.maxPosition() ?: -1) + 1
                favDao.insert(FavouriteEntity(
                    mediaId = item.id, isCollection = false, position = pos,
                    title = item.title, fileUrl = item.fileUrl,
                    localPath = item.localPath, imageBase64 = item.imageBase64,
                    durationMs = item.durationMs,
                    description = item.description,
                    occurrenceDateMs = item.occurrenceDateMs,
                    locationName = item.locationName,
                    tagsJson = tagsToJson(item.tags),
                    playlistId = null
                ))
            }
            is SearchResultItem.AudioCollection -> {
                if (favDao.exists(item.id, true) > 0) return@withContext
                val pos = (favDao.maxPosition() ?: -1) + 1
                favDao.insert(FavouriteEntity(
                    mediaId = item.id, isCollection = true, position = pos,
                    title = item.fullName, fileUrl = "", localPath = "",
                    imageBase64 = item.imageBase64, durationMs = 0,
                    playlistId = null
                ))
            }
        }
    }

    suspend fun createPlaylist(name: String): Long = withContext(Dispatchers.IO) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Playlist name is empty" }
        val pos = (playlistsDao.maxPosition() ?: -1) + 1
        playlistsDao.insert(PlaylistEntity(name = trimmed, position = pos))
    }

    suspend fun renamePlaylist(id: Long, name: String) = withContext(Dispatchers.IO) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Playlist name is empty" }
        playlistsDao.rename(id, trimmed)
    }

    suspend fun deletePlaylist(id: Long) = withContext(Dispatchers.IO) {
        db.withTransaction {
            favDao.deleteByPlaylist(id)
            playlistsDao.deleteById(id)
        }
    }

    suspend fun moveFavouriteToPlaylist(favId: Long, playlistId: Long?) = withContext(Dispatchers.IO) {
        favDao.moveToPlaylist(favId, playlistId)
    }

    suspend fun removeFavourite(id: Long) = withContext(Dispatchers.IO) {
        favDao.deleteById(id)
    }

    suspend fun clearFavourites() = withContext(Dispatchers.IO) { favDao.deleteAll() }
    suspend fun clearRootFavourites() = withContext(Dispatchers.IO) { favDao.deleteAllRoot() }

    suspend fun clearPlaylistFavourites(playlistId: Long) = withContext(Dispatchers.IO) {
        favDao.deleteByPlaylist(playlistId)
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

    suspend fun promoteMediaToQueueTop(mediaId: Long): QueueEntity? = withContext(Dispatchers.IO) {
        val all = queueDao.getAllOnce()
        val existing = all.find { it.mediaId == mediaId && !it.isCollection }
        val source = existing ?: favDao.getAllOnce().find { it.mediaId == mediaId && !it.isCollection }?.let { fav ->
            QueueEntity(
                mediaId = fav.mediaId, isCollection = false, position = 0,
                title = fav.title, fileUrl = fav.fileUrl, localPath = fav.localPath,
                imageBase64 = fav.imageBase64, durationMs = fav.durationMs,
                lastPositionMs = fav.lastPositionMs,
                description = fav.description,
                occurrenceDateMs = fav.occurrenceDateMs,
                locationName = fav.locationName,
                tagsJson = fav.tagsJson
            )
        } ?: return@withContext null
        val target = source.copy(position = 0)
        reassignQueuePositions(target, all)
        target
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
            lastPositionMs = fav.lastPositionMs,
            description = fav.description,
            occurrenceDateMs = fav.occurrenceDateMs,
            locationName = fav.locationName,
            tagsJson = fav.tagsJson
        )
        reassignQueuePositions(target, all)
        target
    }

    suspend fun playSearchResultNow(item: SearchResultItem): QueueEntity = withContext(Dispatchers.IO) {
        val all = queueDao.getAllOnce()
        val (mediaId, isCollection) = when (item) {
            is SearchResultItem.AudioFile -> item.id to false
            is SearchResultItem.AudioCollection -> item.id to true
        }
        val existing = all.find { it.mediaId == mediaId && it.isCollection == isCollection }
        val target = when (item) {
            is SearchResultItem.AudioFile -> (existing ?: QueueEntity(
                mediaId = item.id, isCollection = false, position = 0,
                title = item.title, fileUrl = item.fileUrl, localPath = item.localPath,
                imageBase64 = item.imageBase64, durationMs = item.durationMs,
                description = item.description, occurrenceDateMs = item.occurrenceDateMs,
                locationName = item.locationName, tagsJson = tagsToJson(item.tags)
            )).copy(position = 0)
            is SearchResultItem.AudioCollection -> (existing ?: QueueEntity(
                mediaId = item.id, isCollection = true, position = 0,
                title = item.fullName, fileUrl = "", localPath = "",
                imageBase64 = item.imageBase64, durationMs = 0
            )).copy(position = 0)
        }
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
                    durationMs = item.durationMs,
                    description = item.description,
                    occurrenceDateMs = item.occurrenceDateMs,
                    locationName = item.locationName,
                    tagsJson = tagsToJson(item.tags)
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
            imageBase64 = fav.imageBase64, durationMs = fav.durationMs,
            description = fav.description,
            occurrenceDateMs = fav.occurrenceDateMs,
            locationName = fav.locationName,
            tagsJson = fav.tagsJson
        ))
    }

    suspend fun peekQueue(): QueueEntity? = withContext(Dispatchers.IO) { queueDao.peekFirst() }

    suspend fun popQueue() = withContext(Dispatchers.IO) { queueDao.removeFirst() }

    suspend fun removeQueueItem(id: Long) = withContext(Dispatchers.IO) { queueDao.deleteById(id) }

    suspend fun clearQueue() = withContext(Dispatchers.IO) { queueDao.deleteAll() }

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

    suspend fun fileForMedia(mediaId: Long): String = withContext(Dispatchers.IO) {
        queueDao.getAllOnce().firstOrNull { it.mediaId == mediaId && !it.isCollection }
            ?.let { it.localPath.ifEmpty { it.fileUrl } }
            ?: favDao.getAllOnce().firstOrNull { it.mediaId == mediaId && !it.isCollection }
                ?.let { it.localPath.ifEmpty { it.fileUrl } }
            ?: ""
    }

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
                    o.put("description", q.description)
                    o.put("occurrenceDateMs", q.occurrenceDateMs)
                    o.put("locationName", q.locationName)
                    o.put("tagsJson", q.tagsJson)
                    qArr.put(o)
                }
                root.put("queue", qArr)

                val pArr = JSONArray()
                playlistsDao.getAllOnce().forEach { p ->
                    val o = JSONObject()
                    o.put("id", p.id)
                    o.put("name", p.name)
                    o.put("position", p.position)
                    o.put("createdAt", p.createdAt)
                    pArr.put(o)
                }
                root.put("playlists", pArr)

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
                    o.put("description", f.description)
                    o.put("occurrenceDateMs", f.occurrenceDateMs)
                    o.put("locationName", f.locationName)
                    o.put("tagsJson", f.tagsJson)
                    if (f.playlistId != null) o.put("playlistId", f.playlistId) else o.put("playlistId", JSONObject.NULL)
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

            // Parse/validate first so a bad backup does not wipe existing data.
            val parsedQueue = if (restoreLibrary && root.has("queue")) {
                val arr = root.getJSONArray("queue")
                List(arr.length()) { i ->
                    val o = arr.getJSONObject(i)
                    QueueEntity(
                        mediaId = o.optLong("mediaId"),
                        isCollection = o.optBoolean("isCollection"),
                        position = o.optInt("position", i),
                        title = o.optString("title"),
                        fileUrl = o.optString("fileUrl"),
                        localPath = o.optString("localPath"),
                        imageBase64 = o.optString("imageBase64"),
                        durationMs = o.optLong("durationMs"),
                        lastPositionMs = o.optLong("lastPositionMs"),
                        description = o.optString("description"),
                        occurrenceDateMs = o.optLong("occurrenceDateMs"),
                        locationName = o.optString("locationName"),
                        tagsJson = o.optString("tagsJson", "[]")
                    )
                }
            } else null

            val parsedPlaylists = if (restoreLibrary && root.has("playlists")) {
                val arr = root.getJSONArray("playlists")
                List(arr.length()) { i ->
                    val o = arr.getJSONObject(i)
                    PlaylistEntity(
                        id = o.optLong("id", 0),
                        name = o.optString("name"),
                        position = o.optInt("position", i),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis())
                    )
                }
            } else null

            val parsedFavs = if (restoreLibrary && root.has("favourites")) {
                val arr = root.getJSONArray("favourites")
                List(arr.length()) { i ->
                    val o = arr.getJSONObject(i)
                    FavouriteEntity(
                        mediaId = o.optLong("mediaId"),
                        isCollection = o.optBoolean("isCollection"),
                        position = o.optInt("position", i),
                        title = o.optString("title"),
                        fileUrl = o.optString("fileUrl"),
                        localPath = o.optString("localPath"),
                        imageBase64 = o.optString("imageBase64"),
                        durationMs = o.optLong("durationMs"),
                        lastPositionMs = o.optLong("lastPositionMs"),
                        description = o.optString("description"),
                        occurrenceDateMs = o.optLong("occurrenceDateMs"),
                        locationName = o.optString("locationName"),
                        tagsJson = o.optString("tagsJson", "[]"),
                        playlistId = if (o.has("playlistId") && !o.isNull("playlistId")) o.optLong("playlistId") else null
                    )
                }
            } else null

            val parsedNotes = if (restoreLibrary && root.has("trackNotes")) {
                val arr = root.getJSONArray("trackNotes")
                List(arr.length()) { i ->
                    val o = arr.getJSONObject(i)
                    TrackNoteEntity(
                        mediaId = o.optLong("mediaId"),
                        mediaTitle = o.optString("mediaTitle"),
                        number = o.optInt("number"),
                        color = o.optLong("color", DEFAULT_NOTE_COLOR),
                        audioPosition = o.optLong("audioPosition"),
                        text = o.optString("text"),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis())
                    )
                }
            } else null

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
                db.withTransaction {
                    parsedQueue?.let {
                        queueDao.deleteAll()
                        if (it.isNotEmpty()) queueDao.insertAll(it)
                    }
                    parsedPlaylists?.let {
                        favDao.deleteAll()
                        playlistsDao.deleteAll()
                        if (it.isNotEmpty()) playlistsDao.insertAll(it)
                    }
                    parsedFavs?.let {
                        if (parsedPlaylists == null) {
                            favDao.deleteAll()
                            playlistsDao.deleteAll()
                        }
                        if (it.isNotEmpty()) favDao.insertAll(it)
                    }
                    parsedNotes?.let {
                        notesDao.deleteAll()
                        if (it.isNotEmpty()) notesDao.insertAll(it)
                    }
                }
            }
        }

}

