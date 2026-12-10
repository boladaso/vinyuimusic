package com.azeitao.vinyuimusic.ui.components

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.bumptech.glide.integration.compose.placeholder
import com.azeitao.vinyuimusic.R
import com.azeitao.vinyuimusic.data.entity.AlbumsModel
import com.azeitao.vinyuimusic.data.entity.SongsModel
import com.azeitao.vinyuimusic.data.preferences.addLikedSongId
import com.azeitao.vinyuimusic.data.preferences.getLikedSongIds
import com.azeitao.vinyuimusic.data.preferences.getSongsByIds
import com.azeitao.vinyuimusic.data.preferences.isSongLiked
import com.azeitao.vinyuimusic.data.preferences.removeLikedSongId
import com.azeitao.vinyuimusic.di.Palette
import com.azeitao.vinyuimusic.di.SongPlayer
import com.azeitao.vinyuimusic.ui.theme.AppBackground
import com.azeitao.vinyuimusic.ui.theme.AppPalette
import com.azeitao.vinyuimusic.ui.viewmodel.AlbumViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalGlideComposeApi::class)
@Composable
fun LikedSongsScreen(
    albums: List<AlbumsModel>,
    songs: List<SongsModel>,
    navController: NavController,
    context: Context
) {
    val albumViewModel : AlbumViewModel =  hiltViewModel()


    val album = albums.filter { it.name == "Liked Songs" }
    var likedSongs  by remember { mutableStateOf(emptyList<SongsModel>()) }

    var dominentColor by remember {
        mutableStateOf(Color(AppBackground.toArgb()))
    }
    Palette().extractSecondColorFromCoverUrl(context = context, album.firstOrNull()?.coverUri.orEmpty()){ color ->
        dominentColor = color
    }
    com.azeitao.vinyuimusic.ui.components.PaintSystemBars(dominentColor, com.azeitao.vinyuimusic.ui.theme.AppBackground)
    val likeState = albumViewModel.likeState.value
    LaunchedEffect(likeState) {
        // Read the liked ids here, not in the composable body: this effect is
        // what rebuilds the list when a track is unliked, so an outer snapshot
        // would keep restoring the just-removed track.
        val likesSongIds = getLikedSongIds(context)
        likedSongs = getSongsByIds(likesSongIds, songs).sortedBy { it.title }
    }


    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            CenterAlignedTopAppBar(
                modifier = Modifier.padding(16.dp, 0.dp),
                navigationIcon = {
                    Icon(
                        modifier = Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            navController.navigateUp()
                        },
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "",
                        tint = Color.White)
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = Color.White,
                ),
                title = {
                    Text(text = "")
                }
            )
        }
    ) { innerPadding ->


        Column(modifier = Modifier
            .fillMaxSize()
            .background(Color(AppBackground.toArgb()))
            .consumeWindowInsets(innerPadding)
            .padding(bottom = innerPadding.calculateBottomPadding())
            .verticalScroll(rememberScrollState())
        ) {

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(380.dp)
                    .background(
                        brush = Brush.verticalGradient(
                            colors = listOf(dominentColor, Color(AppBackground.toArgb())),
                            startY = -100f,

                            ),

                        )
                ,
                verticalArrangement = Arrangement.Center,
                // horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.padding(25.dp))

                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    GlideImage(
                        modifier = Modifier.size(180.dp),
                        model = album.firstOrNull()?.coverUri.orEmpty(),
                        failure = placeholder(R.drawable.placeholder),
                        //loading = placeholder(R.drawable.album),
                        //contentScale = ContentScale.Crop,
                        contentDescription = "",
                    )
                }
                Spacer(modifier = Modifier.padding(20.dp))



                Row(horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(25.dp, 0.dp)
                ){

                    Column(
                        modifier = Modifier
                            .width(200.dp)
                    ) {
                        Text(modifier = Modifier,
                            text = "Liked Songs",
                            color = Color.White,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold)
                        Text(modifier = Modifier,
                            text = " ${likedSongs.size} songs",
                            color = Color.Gray,
                            letterSpacing = 0.sp,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium)
                    }


                    if(!albumViewModel.currentSongPlayingState.value && likedSongs.isNotEmpty()){
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(100.dp))
                                .background(Color.White)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    albumViewModel.updateQueue(likedSongs)
                                    SongPlayer.playSong(likedSongs[0].url, context)
                                    albumViewModel.updateSongState(
                                        likedSongs[0].coverUri,
                                        likedSongs[0].title,
                                        likedSongs[0].singer,
                                        true,
                                        likedSongs[0].id,
                                        0,
                                        "Liked Songs"
                                    )
                                }
                        ) {
                            Icon(
                                modifier = Modifier
                                    .size(25.dp),
                                tint = Color.Black,
                                painter = painterResource(id = R.drawable.play_svgrepo_com),
                                contentDescription = "")
                        }
                    }


                }

            }

//            Spacer(modifier = Modifier.padding(25.dp))

            if(likedSongs.isNotEmpty()){
                repeat(likedSongs.size) {song ->

                    val songId = likedSongs[song].id
                    // Keyed by song id: the list shrinks on every unlike, and a
                    // positional remember would leak the state onto another row.
                    var isLiked by remember(songId) {
                        mutableStateOf(isSongLiked(context, songId.toString()))
                    }
                    val currentPlayingIndicatorColor = if(songId == albumViewModel.currentSongId.value) Color(
                        AppPalette.toArgb()) else Color.White

                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp, 8.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                albumViewModel.updateQueue(likedSongs)
                                SongPlayer.playSong(likedSongs[song].url, context)
                                albumViewModel.updateSongState(
                                    likedSongs[song].coverUri,
                                    likedSongs[song].title,
                                    likedSongs[song].singer,
                                    true,
                                    likedSongs[song].id,
                                    song,
                                    "Liked Songs"
                                )
                            }
                    ) {

                        Row(
                            horizontalArrangement = Arrangement.Start,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.width(280.dp)
                        ) {
                            GlideImage(
                                modifier = Modifier
                                    .padding(0.dp, 0.dp, 10.dp, 0.dp)
                                    .size(50.dp),
                                model = likedSongs[song].coverUri,
                                contentScale = ContentScale.Crop,
                                failure = placeholder(R.drawable.placeholder),
                                loading = placeholder(R.drawable.placeholder),
                                contentDescription = ""
                            )
                            Column {
                                Text(
                                    text = likedSongs[song].title,
                                    color = currentPlayingIndicatorColor,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = likedSongs[song].singer,
                                    color = Color.Gray,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        Icon(
                            modifier = Modifier
                                .size(20.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    if (isLiked) {
                                        removeLikedSongId(context, songId.toString())
                                    } else {
                                        addLikedSongId(context, songId.toString())
                                    }
                                    // Refresh the icon: the like-state effect may
                                    // not rebuild this row if the track stays in
                                    // the list, leaving the stale icon visible.
                                    isLiked = isSongLiked(context, songId.toString())
                                    albumViewModel.updateLikeState(!albumViewModel.likeState.value)

                                },
                            painter = if (isLiked){
                                painterResource(id = R.drawable.added)
                            }
                            else{
                                painterResource(id = R.drawable.ic_add)
                            }
                            ,
                            tint = Color.LightGray,
                            contentDescription = ""
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.padding(80.dp))
        }

    }

}