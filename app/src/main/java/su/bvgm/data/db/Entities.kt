package su.bvgm.data.db

import androidx.room.*
import kotlinx.coroutines.flow.Flow

// ARGB color for a new sticker note (Material amber 500)
const val DEFAULT_NOTE_COLOR: Long = 0xFFFFC107

val NOTE_COLORS: List<Long> = listOf(
    0xFFFFC107, // amber
    0xFFFF7043, // deep orange
    0xFFAB47BC, // purple
    0xFF26A69A, // teal
    0xFF42A5F5, // blue
    0xFF8D6E63, // brown
    0xFFEC407A, // pink
    0xFF9CCC65  // light green
)

// ── Entities ───────────────────────────────────────────────────────────────────

@Entity(tableName = "favourites")
data class FavouriteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaId: Long,
    val isCollection: Boolean,
    val position: Int,
    val title: String,
    val fileUrl: String = "",
    val localPath: String = "",
    val imageBase64: String = "",
    val durationMs: Long = 0,
    val lastPositionMs: Long = 0,
    val description: String = "",
    val occurrenceDateMs: Long = 0,
    val locationName: String = "",
    val tagsJson: String = "[]",
    val playlistId: Long? = null
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val position: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

data class PlaylistWithCount(
    @Embedded val playlist: PlaylistEntity,
    val audioCount: Int
)

@Entity(tableName = "queue")
data class QueueEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaId: Long,
    val isCollection: Boolean,
    val position: Int,
    val title: String,
    val fileUrl: String = "",
    val localPath: String = "",
    val imageBase64: String = "",
    val durationMs: Long = 0,
    val lastPositionMs: Long = 0,
    val description: String = "",
    val occurrenceDateMs: Long = 0,
    val locationName: String = "",
    val tagsJson: String = "[]"
)

@Entity(tableName = "track_notes")
data class TrackNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaId: Long,
    val mediaTitle: String,
    val number: Int = 0,
    val color: Long = DEFAULT_NOTE_COLOR,
    val audioPosition: Long,
    val text: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "settings")
data class SettingsEntity(
    @PrimaryKey val id: Int = 1,
    val downloadPath: String = "",
    val serverHost: String = "audio.bvgm.su",
    val serverPort: Int = 443,
    val useTls: Boolean = true,
    val currentQueuePosition: Int = 0,
    val currentFavPosition: Int = 0,
    val currentPlaybackMs: Long = 0
)

// ── DAOs ───────────────────────────────────────────────────────────────────────

@Dao
interface FavouritesDao {
    @Query("SELECT * FROM favourites ORDER BY position ASC")
    fun getAll(): Flow<List<FavouriteEntity>>

    @Query("SELECT * FROM favourites WHERE playlistId IS NULL ORDER BY position ASC")
    fun getRoot(): Flow<List<FavouriteEntity>>

    @Query("SELECT * FROM favourites WHERE playlistId = :playlistId ORDER BY position ASC")
    fun getByPlaylist(playlistId: Long): Flow<List<FavouriteEntity>>

    @Query("SELECT * FROM favourites ORDER BY position ASC")
    suspend fun getAllOnce(): List<FavouriteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: FavouriteEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<FavouriteEntity>)

    @Delete
    suspend fun delete(item: FavouriteEntity)

    @Query("DELETE FROM favourites WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM favourites WHERE playlistId = :playlistId")
    suspend fun deleteByPlaylist(playlistId: Long)

    @Query("DELETE FROM favourites WHERE playlistId IS NULL")
    suspend fun deleteAllRoot()

    @Query("DELETE FROM favourites")
    suspend fun deleteAll()

    @Query("UPDATE favourites SET position = :pos WHERE id = :id")
    suspend fun updatePosition(id: Long, pos: Int)

    @Query("UPDATE favourites SET playlistId = :playlistId WHERE id = :id")
    suspend fun moveToPlaylist(id: Long, playlistId: Long?)

    @Query("UPDATE favourites SET lastPositionMs = :posMs WHERE mediaId = :mediaId")
    suspend fun updateLastPosition(mediaId: Long, posMs: Long)

    @Query("UPDATE favourites SET lastPositionMs = :posMs WHERE id = :id")
    suspend fun updateLastPositionById(id: Long, posMs: Long)

    @Query("UPDATE favourites SET localPath = :localPath WHERE mediaId = :mediaId AND isCollection = 0")
    suspend fun updateLocalPath(mediaId: Long, localPath: String)

    @Query("SELECT MAX(position) FROM favourites")
    suspend fun maxPosition(): Int?

    @Query("SELECT COUNT(*) FROM favourites WHERE mediaId = :mediaId AND isCollection = :isCollection")
    suspend fun exists(mediaId: Long, isCollection: Boolean): Int
}

@Dao
interface PlaylistsDao {
    @Query("SELECT * FROM playlists ORDER BY position ASC, createdAt ASC")
    fun getAll(): Flow<List<PlaylistEntity>>

    @Query(
        "SELECT p.*, COUNT(f.id) AS audioCount FROM playlists p " +
            "LEFT JOIN favourites f ON f.playlistId = p.id " +
            "GROUP BY p.id ORDER BY p.position ASC, p.createdAt ASC"
    )
    fun getAllWithCount(): Flow<List<PlaylistWithCount>>

    @Query("SELECT * FROM playlists ORDER BY position ASC, createdAt ASC")
    suspend fun getAllOnce(): List<PlaylistEntity>

    @Query("SELECT * FROM playlists WHERE id = :id")
    suspend fun getById(id: Long): PlaylistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: PlaylistEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<PlaylistEntity>)

    @Query("UPDATE playlists SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM playlists")
    suspend fun deleteAll()

    @Query("SELECT MAX(position) FROM playlists")
    suspend fun maxPosition(): Int?
}

@Dao
interface QueueDao {
    @Query("SELECT * FROM queue ORDER BY position ASC")
    fun getAll(): Flow<List<QueueEntity>>

    @Query("SELECT * FROM queue ORDER BY position ASC")
    suspend fun getAllOnce(): List<QueueEntity>

    @Query("SELECT * FROM queue WHERE id = :id")
    suspend fun getById(id: Long): QueueEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: QueueEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<QueueEntity>)

    @Delete
    suspend fun delete(item: QueueEntity)

    @Query("DELETE FROM queue")
    suspend fun deleteAll()

    @Query("DELETE FROM queue WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE queue SET position = :pos WHERE id = :id")
    suspend fun updatePosition(id: Long, pos: Int)

    @Query("UPDATE queue SET lastPositionMs = :posMs WHERE mediaId = :mediaId")
    suspend fun updateLastPosition(mediaId: Long, posMs: Long)

    @Query("UPDATE queue SET lastPositionMs = :posMs WHERE id = :id")
    suspend fun updateLastPositionById(id: Long, posMs: Long)

    @Query("UPDATE queue SET localPath = :localPath WHERE mediaId = :mediaId AND isCollection = 0")
    suspend fun updateLocalPath(mediaId: Long, localPath: String)

    // Moves positions >= pos one slot down, freeing pos for an insert-at-top
    @Query("UPDATE queue SET position = position + 1 WHERE position >= :pos")
    suspend fun shiftPositionsFrom(pos: Int)

    @Query("SELECT MIN(position) FROM queue")
    suspend fun minPosition(): Int?

    @Query("SELECT * FROM queue WHERE position = (SELECT MIN(position) FROM queue) LIMIT 1")
    suspend fun peekFirst(): QueueEntity?

    @Query("DELETE FROM queue WHERE position = (SELECT MIN(position) FROM queue)")
    suspend fun removeFirst()

    @Query("SELECT MAX(position) FROM queue")
    suspend fun maxPosition(): Int?

    @Query("SELECT COUNT(*) FROM queue")
    suspend fun count(): Int
}

@Dao
interface TrackNotesDao {
    @Query("SELECT * FROM track_notes ORDER BY createdAt DESC")
    fun getAll(): Flow<List<TrackNoteEntity>>

    @Query("SELECT * FROM track_notes WHERE mediaId = :mediaId ORDER BY audioPosition ASC")
    fun getForMedia(mediaId: Long): Flow<List<TrackNoteEntity>>

    @Query("SELECT * FROM track_notes ORDER BY createdAt DESC")
    suspend fun getAllOnce(): List<TrackNoteEntity>

    @Query("SELECT COALESCE(MAX(number), 0) + 1 FROM track_notes WHERE mediaId = :mediaId")
    suspend fun nextNumber(mediaId: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(note: TrackNoteEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<TrackNoteEntity>)

    @Delete
    suspend fun delete(note: TrackNoteEntity)

    @Query("DELETE FROM track_notes WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM track_notes")
    suspend fun deleteAll()

    @Update
    suspend fun update(note: TrackNoteEntity)
}

@Dao
interface SettingsDao {
    @Query("SELECT * FROM settings WHERE id = 1")
    suspend fun get(): SettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(settings: SettingsEntity)

    @Query("UPDATE settings SET downloadPath = :path WHERE id = 1")
    suspend fun updateDownloadPath(path: String)

    @Query("UPDATE settings SET currentQueuePosition = :pos, currentPlaybackMs = :ms WHERE id = 1")
    suspend fun updateQueuePlayback(pos: Int, ms: Long)

    @Query("UPDATE settings SET currentFavPosition = :pos, currentPlaybackMs = :ms WHERE id = 1")
    suspend fun updateFavPlayback(pos: Int, ms: Long)
}
