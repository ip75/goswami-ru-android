package su.bvgm.ui.navigation

sealed class NavRoute(val route: String) {
    object Main : NavRoute("main")
    object Search : NavRoute("search")
    object Settings : NavRoute("settings")
    object Favourites : NavRoute("favourites")
    object Queue : NavRoute("queue")
    object About : NavRoute("about")
    object TrackNotes : NavRoute("track_notes")
}
