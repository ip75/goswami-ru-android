package su.bvgm.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        FavouriteEntity::class,
        PlaylistEntity::class,
        QueueEntity::class,
        TrackNoteEntity::class,
        SettingsEntity::class
    ],
    version = 6,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun favouritesDao(): FavouritesDao
    abstract fun playlistsDao(): PlaylistsDao
    abstract fun queueDao(): QueueDao
    abstract fun trackNotesDao(): TrackNotesDao
    abstract fun settingsDao(): SettingsDao

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "bvgm_database"
                )
                    // true = drop all tables on missing migration (Room-recommended);
                    // parameter is dropAllTables since Room 2.7, not fromMigration
                    .fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
    }
}
