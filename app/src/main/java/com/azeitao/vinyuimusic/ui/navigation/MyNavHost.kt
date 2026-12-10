package com.azeitao.vinyuimusic.ui.navigation

import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.azeitao.vinyuimusic.data.api.SpotifySession
import com.azeitao.vinyuimusic.ui.screens.SpotifyLoginScreen
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.azeitao.vinyuimusic.ui.screens.AlbumScreen
import com.azeitao.vinyuimusic.ui.screens.ArtistReleasesScreen
import com.azeitao.vinyuimusic.ui.screens.ArtistScreen
import com.azeitao.vinyuimusic.ui.screens.CategoryScreen
import com.azeitao.vinyuimusic.ui.screens.DeezerLoginScreen
import com.azeitao.vinyuimusic.ui.screens.DeezerIntroScreen
import com.azeitao.vinyuimusic.ui.screens.MusicSourceScreen
import com.azeitao.vinyuimusic.ui.screens.YouTubeLoginScreen
import com.azeitao.vinyuimusic.ui.screens.LocalFilesScreen
import com.azeitao.vinyuimusic.ui.screens.DownloadsScreen
import com.azeitao.vinyuimusic.ui.screens.HistoryScreen
import com.azeitao.vinyuimusic.ui.screens.HomeScreen
import com.azeitao.vinyuimusic.ui.screens.LibraryScreen
import com.azeitao.vinyuimusic.ui.screens.LikedSongsScreen
import com.azeitao.vinyuimusic.ui.screens.PlayerScreen
import com.azeitao.vinyuimusic.ui.screens.PlaylistScreen
import com.azeitao.vinyuimusic.ui.screens.ShowScreen
import com.azeitao.vinyuimusic.ui.screens.QueueScreen
import com.azeitao.vinyuimusic.ui.screens.SearchScreen
import com.azeitao.vinyuimusic.ui.screens.SettingsScreen
import com.azeitao.vinyuimusic.ui.viewmodel.PlayerViewModel

@RequiresApi(Build.VERSION_CODES.S)
@Composable
fun MyNavHost(
    navHostController: NavHostController,
    bottomBarState: MutableState<Boolean>,
    bottomBarPlayerState: MutableState<Boolean>
) {

    val playerViewModel : PlayerViewModel = hiltViewModel()
    val playerState by playerViewModel.currentSongTitle

    Log.d("player", playerState.toString())

//    val context = LocalContext.current
//    var player : ExoPlayer? = null
//    player = ExoPlayer.Builder(context).build()

    val context = LocalContext.current
    // First launch (no Spotify session) lands on the login screen.
    // Read the preferences once: recomputing on every recomposition would
    // re-evaluate the NavHost's start destination.
    val startDestination = remember {
        when {
            SpotifySession.spDc(context).isBlank() -> Routes.Login.route
            com.azeitao.vinyuimusic.data.preferences.getPrimaryMusicSource(context) == null -> Routes.MusicSource.route
            com.azeitao.vinyuimusic.data.preferences.getPrimaryMusicSource(context) ==
                com.azeitao.vinyuimusic.data.preferences.MusicSource.YOUTUBE_MUSIC &&
                !com.azeitao.vinyuimusic.data.preferences.isYoutubeLoggedIn(context) -> Routes.MusicSource.route
            else -> Routes.Home.route
        }
    }

    // Restore the last session: put the track back into the mini player (paused)
    // and arm the player to resume from the saved position on the first play tap.
    LaunchedEffect(Unit) {
        if (playerViewModel.currentSongTitle.value.isBlank()) {
            com.azeitao.vinyuimusic.data.preferences.loadLastPlayback(context)?.let { (song, positionMs) ->
                // Restaura a FILA inteira salva, e posiciona na faixa que ficou
                // tocando — senão o player voltava com uma lista de 1 música.
                val saved = com.azeitao.vinyuimusic.data.preferences.loadQueue(context)
                val queue = if (saved.isNotEmpty()) saved else listOf(song)
                val idx = queue.indexOfFirst { it.id == song.id }.let { if (it >= 0) it else 0 }
                playerViewModel.updateQueue(queue)
                playerViewModel.updateSongState(
                    song.coverUri, song.title, song.singer, false, song.id, idx, song.album)
                com.azeitao.vinyuimusic.di.SongPlayer.setRestorePoint(song.url, positionMs)
            }
        }
    }

    NavHost(
        navController = navHostController,
        startDestination = startDestination,
        // Quick fade between screens instead of the default slide/scale animations.
        enterTransition = { fadeIn(animationSpec = tween(150)) },
        exitTransition = { fadeOut(animationSpec = tween(150)) },
        popEnterTransition = { fadeIn(animationSpec = tween(150)) },
        popExitTransition = { fadeOut(animationSpec = tween(150)) },
    ){
        composable(Routes.Login.route){
            LaunchedEffect(Unit) {
                bottomBarState.value = false
                bottomBarPlayerState.value = false
            }
            SpotifyLoginScreen(navHostController)
        }
        composable(Routes.Home.route){
            LaunchedEffect(playerState) {
                bottomBarState.value = true
                bottomBarPlayerState.value = playerState != ""
            }
                HomeScreen(navHostController)
        }
        composable(Routes.Search.route){
            LaunchedEffect(playerState) {
                bottomBarState.value = true
                bottomBarPlayerState.value = playerState != ""
            }
            SearchScreen(navHostController)
        }
        composable(Routes.Library.route) {
            LaunchedEffect(playerState) {
                bottomBarState.value = true
                bottomBarPlayerState.value = playerState != ""
            }
            LibraryScreen(navHostController)
        }
        composable(Routes.Player.route){
            LaunchedEffect(playerState) {
                bottomBarState.value = false
                bottomBarPlayerState.value = playerState != ""
            }
            PlayerScreen(navHostController)
        }

        composable(Routes.Queue.route){
            LaunchedEffect(playerState) {
                bottomBarState.value = false
                bottomBarPlayerState.value = false
            }
            QueueScreen(navHostController)
        }

        composable(Routes.Liked.route){
            LaunchedEffect(playerState) {
                bottomBarState.value = true
                bottomBarPlayerState.value = playerState != ""
            }
            LikedSongsScreen(navHostController)
        }

        composable(Routes.Downloads.route){
            LaunchedEffect(playerState) {
                bottomBarState.value = true
                bottomBarPlayerState.value = playerState != ""
            }
            DownloadsScreen(navHostController)
        }

        composable(Routes.Settings.route){
            LaunchedEffect(playerState) {
                bottomBarState.value = true
                bottomBarPlayerState.value = playerState != ""
            }
            SettingsScreen(navHostController)
        }

        composable(Routes.Wrapped.route) {
            LaunchedEffect(playerState) {
                bottomBarState.value = true
                bottomBarPlayerState.value = playerState != ""
            }
            com.azeitao.vinyuimusic.ui.screens.WrappedHubScreen(navHostController)
        }

        composable(Routes.WrappedStory.route) {
            // Full-screen story: no bottom bar or mini player over it.
            LaunchedEffect(Unit) {
                bottomBarState.value = false
                bottomBarPlayerState.value = false
            }
            com.azeitao.vinyuimusic.ui.screens.WrappedScreen(navHostController)
        }

        composable("${Routes.WrappedList.route}/{kind}") { entry ->
            LaunchedEffect(playerState) {
                bottomBarState.value = true
                bottomBarPlayerState.value = playerState != ""
            }
            com.azeitao.vinyuimusic.ui.screens.WrappedListScreen(navHostController, entry.arguments?.getString("kind").orEmpty())
        }

        composable(Routes.History.route){
            LaunchedEffect(playerState) {
                bottomBarState.value = true
                bottomBarPlayerState.value = playerState != ""
            }
            HistoryScreen(navHostController)
        }

        composable(
            "${Routes.DeezerLogin.route}?next={next}",
            arguments = listOf(navArgument("next") { defaultValue = "" }),
        ) { navBackStackEntry ->
            LaunchedEffect(playerState) {
                bottomBarState.value = false
                bottomBarPlayerState.value = playerState != ""
            }
            DeezerLoginScreen(
                navHostController,
                next = navBackStackEntry.arguments?.getString("next").orEmpty(),
            )
        }

        composable(Routes.DeezerIntro.route){
            LaunchedEffect(playerState) {
                bottomBarState.value = false
                bottomBarPlayerState.value = playerState != ""
            }
            DeezerIntroScreen(navHostController)
        }

        composable(Routes.MusicSource.route) {
            LaunchedEffect(Unit) {
                bottomBarState.value = false
                bottomBarPlayerState.value = false
            }
            MusicSourceScreen(navHostController)
        }

        composable(
            "${Routes.YouTubeLogin.route}?next={next}",
            arguments = listOf(navArgument("next") { defaultValue = "" }),
        ) { entry ->
            LaunchedEffect(Unit) {
                bottomBarState.value = false
                bottomBarPlayerState.value = false
            }
            YouTubeLoginScreen(navHostController, entry.arguments?.getString("next").orEmpty())
        }

        composable(Routes.LocalFiles.route){
            LaunchedEffect(playerState) {
                bottomBarState.value = true
                bottomBarPlayerState.value = playerState != ""
            }
            LocalFilesScreen(navHostController)
        }

        composable(
            "${Routes.Category.route}/{genre}?title={title}",
            arguments = listOf(navArgument("title") { defaultValue = "" }),
        ) { navBackStackEntry ->
            LaunchedEffect(playerState) {
                bottomBarState.value = true
                bottomBarPlayerState.value = playerState != ""
            }
            val genre = navBackStackEntry.arguments?.getString("genre").orEmpty()
            val title = navBackStackEntry.arguments?.getString("title").orEmpty()
            CategoryScreen(navHostController, genre = genre, title = title.ifBlank { genre })
        }

        composable(
            "${Routes.Album.route}/{uString}?artist={artist}",
            arguments = listOf(navArgument("artist") { defaultValue = "" }),
        ) { navBackStackEntry ->
            LaunchedEffect(playerState) {
                bottomBarState.value = true
                bottomBarPlayerState.value = playerState != ""
            }

            /* Extracting the id from the route */
            val uId = navBackStackEntry.arguments?.getString("uString")
            val artist = navBackStackEntry.arguments?.getString("artist").orEmpty()
            /* We check if it's not null */
            uId?.let { id->
                AlbumScreen(navController = navHostController, albumName = id, artist = artist)
            }
        }

        composable(
            "${Routes.Playlist.route}/{pId}?name={name}",
            arguments = listOf(navArgument("name") { defaultValue = "" }),
        ) { navBackStackEntry ->
            LaunchedEffect(playerState) {
                bottomBarState.value = true
                bottomBarPlayerState.value = playerState != ""
            }
            val pId = navBackStackEntry.arguments?.getString("pId")
            val name = navBackStackEntry.arguments?.getString("name").orEmpty()
            pId?.let { PlaylistScreen(navHostController, playlistId = it, playlistName = name) }
        }

        composable(
            "${Routes.Show.route}/{sId}?name={name}",
            arguments = listOf(navArgument("name") { defaultValue = "" }),
        ) { navBackStackEntry ->
            LaunchedEffect(playerState) {
                bottomBarState.value = true
                bottomBarPlayerState.value = playerState != ""
            }
            val sId = navBackStackEntry.arguments?.getString("sId")
            val name = navBackStackEntry.arguments?.getString("name").orEmpty()
            sId?.let { ShowScreen(navHostController, showId = it, showName = name) }
        }

        composable("${Routes.ArtistReleases.route}/{aString}") { navBackStackEntry ->
            LaunchedEffect(playerState) {
                bottomBarState.value = true
                bottomBarPlayerState.value = playerState != ""
            }
            val aId = navBackStackEntry.arguments?.getString("aString")
            aId?.let { ArtistReleasesScreen(navHostController, it) }
        }

        composable(
            "${Routes.Artist.route}/{aString}?id={artistId}",
            arguments = listOf(navArgument("artistId") { defaultValue = "" }),
        ) { navBackStackEntry ->
            LaunchedEffect(playerState) {
                bottomBarState.value = true
                bottomBarPlayerState.value = playerState != ""
            }

            /* Extracting the id from the route */
            val aId = navBackStackEntry.arguments?.getString("aString")
            val artistId = navBackStackEntry.arguments?.getString("artistId").orEmpty()
            /* We check if it's not null */
            aId?.let { aid->
                ArtistScreen(navHostController, aid, artistId)
            }
        }
    }
}
