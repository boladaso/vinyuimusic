package com.azeitao.vinyuimusic.ui.notification

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.azeitao.vinyuimusic.R
import com.azeitao.vinyuimusic.di.SongPlayer
import com.azeitao.vinyuimusic.ui.screens.CustomSlider
import kotlinx.coroutines.delay

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
fun MusicPlayerController(
    songName: String,
    artistName: String,
    isPlaying: Boolean,
    onPlayPauseClick: () -> Unit,
    onPreviousClick: () -> Unit,
    onNextClick: () -> Unit
) {
    // Live progress/times from the player while playing (0..1 + ms labels).
    var progress by remember { mutableFloatStateOf(0f) }
    var positionMs by remember { mutableStateOf(0L) }
    var durationMs by remember { mutableStateOf(0L) }
    LaunchedEffect(isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        while (true) {
            val dur = SongPlayer.getDuration()
            val pos = SongPlayer.getCurrentPosition()
            durationMs = dur.toLong()
            positionMs = pos.toLong()
            progress = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
            delay(300)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(10.dp)
            .height(170.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White)
    ){
        Column(
            Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceEvenly
        ) {
            Text(
                text = "spotui",
                fontSize = 10.sp

            )
            Text(
                text = songName,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            Text(
                text = artistName,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )

            NotificationPlayer(
                songPlayingState = isPlaying,
                onPlayPauseClick = onPlayPauseClick,
                onPreviousClick = onPreviousClick,
                onNextClick = onNextClick
            )

            CustomSlider(
                value = progress,
                onValueChange = { newValue ->
                    // newValue is a 0..1 fraction — seek wants milliseconds.
                    val dur = SongPlayer.getDuration()
                    if (dur > 0) {
                        SongPlayer.seekTo((newValue * dur).toLong())
                        positionMs = (newValue * dur).toLong()
                    }
                },
                valueRange = 0f..1f,
                steps = 0,
                modifier = Modifier
                    .fillMaxWidth(),
                   // .padding(16.dp, 20.dp, 16.dp, 0.dp),
                colors = SliderDefaults.colors(
                    thumbColor = Color.Black,
                    activeTrackColor = Color.Black,
                    inactiveTrackColor = Color.LightGray
                )
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(2.dp, 0.dp)
                ,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = formatMinutesSeconds(positionMs),
                    color = Color.Gray,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = formatMinutesSeconds(durationMs),
                    color = Color.Gray,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        Image(
            modifier = Modifier
                .size(170.dp)
                .align(Alignment.BottomEnd)
                .clip(RoundedCornerShape(10.dp))
                .zIndex(-2f),
            painter = painterResource(id = R.drawable.logo), // Replace with a placeholder image
            contentScale = ContentScale.Crop,
            contentDescription = "Background Image"
        )

//        GlideImage(
//            modifier = Modifier
//                .size(170.dp)
//                .align(Alignment.BottomEnd)
//                .border(BorderStroke(1.dp, Color.Black))
//                .background(Color.Green)
//                .zIndex(-2f),
//            model = R.drawable.album,
//            contentDescription = " ",
//
//            )
        Box(
            modifier = Modifier
                .height(170.dp)
                .width(190.dp)
                .align(Alignment.BottomEnd)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color.White,
                            Color.Transparent,
                            Color.Transparent
                        ),
                        startX = 100f
                    )
                )
                .zIndex(-2f)
        )

    }
}

@Composable
fun NotificationPlayer(
    songPlayingState: Boolean,
    onPlayPauseClick: () -> Unit,
    onPreviousClick: () -> Unit,
    onNextClick: () -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .width(180.dp)
    ) {

        Icon(
            modifier = Modifier
                .size(23.dp),
            painter = painterResource(id = R.drawable.ic_add),
            tint = Color.Black,
            contentDescription = "")

        Icon(
            modifier = Modifier
                .size(25.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    onPreviousClick()
                }
            ,
            tint = Color.Black,
            painter = painterResource(id = R.drawable.ic_player_back),
            contentDescription = "Previous")

        Icon(
            modifier = Modifier
                .size(35.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    onPlayPauseClick()
                }
            ,
            tint = Color.Black,
            painter = if (songPlayingState)
                painterResource(id = R.drawable.ic_playing)
            else
                painterResource(id = R.drawable.play_svgrepo_com)
            ,
            contentDescription = if (songPlayingState) "Pause" else "Play")

        Icon(
            modifier = Modifier
                .size(25.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    onNextClick()
                }
            ,
            tint = Color.Black,
            painter = painterResource(id = R.drawable.ic_player_skip),
            contentDescription = "Next")



    }
}

/** mm:ss for the notification player's elapsed/total labels. */
private fun formatMinutesSeconds(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(totalSec / 60, totalSec % 60)
}