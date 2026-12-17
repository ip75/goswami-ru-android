package su.bvgm.data.model

// ── Local DB entities ──────────────────────────────────────────────────────────

data class MediaItemLocal(
    val id: Long = 0,
    val remoteId: Long,
    val title: String,
    val teaser: String = "",
    val fileUrl: String = "",
    val localPath: String = "",       // path on device after download
    val imageBase64: String = "",
    val durationMs: Long = 0,
    val sizeBytes: Long = 0,
    val isCollection: Boolean = false,
    val collectionId: Long = 0
)

data class FavouriteItem(
    val id: Long = 0,
    val mediaId: Long,
    val isCollection: Boolean,
    val position: Int,              // order in favourites list
    val title: String,
    val fileUrl: String = "",
    val localPath: String = "",
    val imageBase64: String = "",
    val durationMs: Long = 0
)

data class QueueItem(
    val id: Long = 0,
    val mediaId: Long,
    val isCollection: Boolean,
    val position: Int,
    val title: String,
    val fileUrl: String = "",
    val localPath: String = "",
    val imageBase64: String = "",
    val durationMs: Long = 0
)

data class TrackNote(
    val id: Long = 0,
    val mediaId: Long,
    val mediaTitle: String,
    val positionMs: Long,
    val text: String,
    val createdAt: Long = System.currentTimeMillis()
)

data class AppSettings(
    val id: Int = 1,
    val downloadPath: String = "",
    val serverHost: String = "audio.bvgm.su",
    val serverPort: Int = 443,
    val useTls: Boolean = true,
    val currentQueuePosition: Int = 0,
    val currentFavPosition: Int = 0,
    val currentPlaybackMs: Long = 0
)

data class ServerConfig(
    val serverVersion: String,
    val audioStreamBaseUrl: String
)

data class TagItem(
    val id: Long,
    val name: String
)

// ── Search / UI models ─────────────────────────────────────────────────────────

sealed class SearchResultItem {
    data class AudioFile(
        val id: Long,
        val title: String,
        val teaser: String,
        val fileUrl: String,
        val localPath: String,
        val imageBase64: String,
        val durationMs: Long,
        val description: String = "",
        val occurrenceDateMs: Long = 0,
        val locationName: String = "",
        val tags: List<TagItem> = emptyList()
    ) : SearchResultItem()

    data class AudioCollection(
        val id: Long,
        val shortName: String,
        val fullName: String,
        val annotation: String,
        val imageBase64: String
    ) : SearchResultItem()
}
