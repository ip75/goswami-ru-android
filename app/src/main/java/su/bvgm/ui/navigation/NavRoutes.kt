package su.bvgm.ui.navigation

import android.net.Uri

sealed class NavRoute(val route: String) {
    object Main : NavRoute("main")
    object Search : NavRoute("search?query={query}&semantic={semantic}") {
        fun createRoute(query: String = "", semantic: Boolean = false): String =
            "search?query=${Uri.encode(query)}&semantic=$semantic"
    }
    object Settings : NavRoute("settings")
    object Favourites : NavRoute("favourites?playlistId={playlistId}&name={name}") {
        fun createRoute(playlistId: Long? = null, name: String? = null): String {
            return if (playlistId == null) "favourites?playlistId=-1&name=" else "favourites?playlistId=$playlistId&name=${Uri.encode(name.orEmpty())}"
        }
    }
    object Queue : NavRoute("queue")
    object About : NavRoute("about")
    object TrackNotes : NavRoute("track_notes")
}
