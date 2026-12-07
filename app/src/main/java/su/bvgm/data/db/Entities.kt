package su.bvgm.data.db

import androidx.room.*
import kotlinx.coroutines.flow.Flow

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
    val durationMs: Long = 0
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
    val durationMs: Long = 0
)

@Entity(tableName = "track_notes")
data class TrackNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaId: Long,
    val mediaTitle: String,
    val positionMs: Long,
    val text: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "settings")
data class SettingsEntity(
    @PrimaryKey val id: Int = 1,
    val downloadPath: String = "",
    val serverHost: String = "bvgm.su",
    val serverPort: Int = 40000,
    val useTls: Boolean = false,
    val currentQueuePosition: Int = 0,
    val currentFavPosition: Int = 0,
    val currentPlaybackMs: Long = 0
)

// ── DAOs ───────────────────────────────────────────────────────────────────────

@Dao
interface FavouritesDao {
    @Query("SELECT * FROM favourites ORDER BY position ASC")
    fun getAll(): Flow<List<FavouriteEntity>>

    @Query("SELECT * FROM favourites ORDER BY position ASC")
    suspend fun getAllOnce(): List<FavouriteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: FavouriteEntity): Long

    @Delete
    suspend fun delete(item: FavouriteEntity)

    @Query("DELETE FROM favourites WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE favourites SET position = :pos WHERE id = :id")
    suspend fun updatePosition(id: Long, pos: Int)

    @Query("SELECT MAX(position) FROM favourites")
    suspend fun maxPosition(): Int?

    @Query("SELECT COUNT(*) FROM favourites WHERE mediaId = :mediaId AND isCollection = :isCollection")
    suspend fun exists(mediaId: Long, isCollection: Boolean): Int
}

@Dao
interface QueueDao {
    @Query("SELECT * FROM queue ORDER BY position ASC")
    fun getAll(): Flow<List<QueueEntity>>

    @Query("SELECT * FROM queue ORDER BY position ASC")
    suspend fun getAllOnce(): List<QueueEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: QueueEntity): Long

    @Delete
    suspend fun delete(item: QueueEntity)

    @Query("DELETE FROM queue WHERE id = :id")
    suspend fun deleteById(id: Long)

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

    @Query("SELECT * FROM track_notes WHERE mediaId = :mediaId ORDER BY positionMs ASC")
    fun getForMedia(mediaId: Long): Flow<List<TrackNoteEntity>>

    @Query("SELECT * FROM track_notes ORDER BY createdAt DESC")
    suspend fun getAllOnce(): List<TrackNoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(note: TrackNoteEntity): Long

    @Delete
    suspend fun delete(note: TrackNoteEntity)

    @Query("DELETE FROM track_notes WHERE id = :id")
    suspend fun deleteById(id: Long)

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
