package su.bvgm.ui.navigation

import android.net.Uri

sealed class NavRoute(val route: String) {
    object Main : NavRoute("main")
    object Search : NavRoute("search?query={query}") {
        fun createRoute(query: String = ""): String = "search?query=${Uri.encode(query)}"
    }
    object Settings : NavRoute("settings")
    object Favourites : NavRoute("favourites")
    object Queue : NavRoute("queue")
    object About : NavRoute("about")
    object TrackNotes : NavRoute("track_notes")
}
