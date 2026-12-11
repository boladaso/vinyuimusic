package com.azeitao.vinyuimusic.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.azeitao.vinyuimusic.data.entity.Lyrics
import com.azeitao.vinyuimusic.R
import com.azeitao.vinyuimusic.data.preferences.getLyricTranslateLang
import com.azeitao.vinyuimusic.di.SongPlayer
import com.azeitao.vinyuimusic.ui.viewmodel.LyricsViewModel
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos

private const val TRANSLATION_ANIMATION_MS = 260
private val SpotifyTranslationEasing = Easing { fraction ->
    ((cos((fraction + 1f) * Math.PI) / 2.0) + 0.5).toFloat()
}

private const val LYRIC_PROGRESS_BAR_HEIGHT = 2f
private const val PREVIEW_LINE_COUNT = 5

/** Polls ExoPlayer's position every 250ms so the active lyric line tracks the music. */
@Composable
private fun rememberLyricsPlayback(): androidx.compose.runtime.State<LyricsPlayback> {
    val playback = remember { mutableStateOf(LyricsPlayback(0L, false)) }
    LaunchedEffect(Unit) {
        while (true) {
            playback.value = LyricsPlayback(
                positionMs = SongPlayer.getCurrentPosition().coerceAtLeast(0L),
                isPlaying = SongPlayer.isPlaying(),
            )
            delay(250L)
        }
    }
    return playback
}

private data class LyricsPlayback(val positionMs: Long, val isPlaying: Boolean)

/** Computes the active line index and the progress within that line (0.0–1.0). */
private fun activeIndexAndProgress(lyrics: Lyrics, positionMs: Long): Pair<Int, Float> {
    if (!lyrics.synced || lyrics.lines.isEmpty()) return -1 to 0f
    val idx = lyrics.lines.indexOfLast { it.timeMs <= positionMs + 250 }
    if (idx < 0) return -1 to 0f
    val current = lyrics.lines[idx]
    val nextTimeMs = lyrics.lines.getOrNull(idx + 1)?.timeMs ?: (current.timeMs + 5000L)
    val lineDuration = (nextTimeMs - current.timeMs).coerceAtLeast(1L)
    val progress = ((positionMs - current.timeMs).coerceAtLeast(0L).toFloat() / lineDuration).coerceIn(0f, 1f)
    return idx to progress
}

/** Single lyrics line with progress bar on the active line and optional translation icon. */
@Composable
private fun LyricLineText(
    text: String,
    translation: String?,
    showTranslation: Boolean?,
    isActive: Boolean,
    synced: Boolean,
    progress: Float = 0f,
    fontSize: androidx.compose.ui.unit.TextUnit,
    onTap: (() -> Unit)?,
    activeColor: Color = Color.White,
) {
    if (text.isBlank() && translation.isNullOrBlank()) {
        Box(modifier = Modifier.size(1.dp))
        return
    }
    val targetColor = when {
        !synced -> Color.White.copy(alpha = 0.9f)
        isActive -> Color.White
        else -> Color.White.copy(alpha = 0.45f)
    }
    val color by animateColorAsState(targetValue = targetColor, label = "lyricColor")
    val translationColor = when {
        !synced -> Color.White.copy(alpha = 0.55f)
        isActive -> Color.White.copy(alpha = 0.7f)
        else -> Color.White.copy(alpha = 0.35f)
    }
    val showTranslateIcon = false
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = if (onTap != null) Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
        ) { onTap() } else Modifier,
    ) {
        Column(
            modifier = Modifier,
        ) {
            if (text.isNotBlank()) {
                Text(
                    text = text,
                    color = color,
                    fontSize = fontSize,
                    letterSpacing = 0.1.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (isActive && synced) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(LYRIC_PROGRESS_BAR_HEIGHT.dp)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    activeColor.copy(alpha = 0f),
                                    activeColor,
                                    activeColor.copy(alpha = 0f),
                                ),
                                start = Offset(0f, 0f),
                                end = Offset(progress.coerceIn(0f, 1f), 0f),
                            ),
                        )
                )
            }
        }
    }
    AnimatedVisibility(
        visible = showTranslation == true && translation != null && translation.isNotBlank(),
        enter = expandVertically(
            animationSpec = tween(
                durationMillis = TRANSLATION_ANIMATION_MS,
                easing = SpotifyTranslationEasing,
            ),
            expandFrom = Alignment.Top,
        ) + slideInVertically(
            animationSpec = tween(
                durationMillis = TRANSLATION_ANIMATION_MS,
                easing = SpotifyTranslationEasing,
            ),
            initialOffsetY = { -it },
        ) + fadeIn(
            tween(
                durationMillis = TRANSLATION_ANIMATION_MS,
                easing = SpotifyTranslationEasing,
            ),
        ),
        exit = shrinkVertically(
            animationSpec = tween(
                durationMillis = TRANSLATION_ANIMATION_MS,
                easing = SpotifyTranslationEasing,
            ),
            shrinkTowards = Alignment.Top,
        ) + slideOutVertically(
            animationSpec = tween(
                durationMillis = TRANSLATION_ANIMATION_MS,
                easing = SpotifyTranslationEasing,
            ),
            targetOffsetY = { -it },
        ) + fadeOut(
            tween(
                durationMillis = TRANSLATION_ANIMATION_MS,
                easing = SpotifyTranslationEasing,
            ),
        ),
    ) {
        Text(
            text = translation.orEmpty(),
            color = translationColor,
            fontSize = 15.sp,
            fontWeight = FontWeight.Normal,
            modifier = Modifier.offset(y = (-4).dp),
        )
    }
}

/** Full-screen now-playing screen with synced lyrics. */
@Composable
fun LyricsScreen(
    title: String,
    artist: String,
    album: String,
    accentColor: Color,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val vm: LyricsViewModel = hiltViewModel()
    LaunchedEffect(title, artist) {
        val durationSec = (SongPlayer.getDuration() / 1000).toInt()
        vm.load(title, artist, album, durationSec)
    }
    val state by vm.state.collectAsState()
    val playback by rememberLyricsPlayback()
    val positionMs = playback.positionMs
    val targetLanguage = remember {
        getLyricTranslateLang(context).ifBlank {
            Locale.getDefault().language.ifBlank { "en" }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121212))
            .background(
                Brush.verticalGradient(
                    colors = listOf(accentColor, accentColor.copy(alpha = 0.55f), Color.Black),
                )
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            
            
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 4.dp)
                        .size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.lyr_close),
                        tint = Color.White,
                        modifier = Modifier.size(30.dp),
                    )
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 64.dp),
                ) {
                    Text(
                        title,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        artist,
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        when (val s = state) {
            is LyricsViewModel.State.Loading ->
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White)
                }
            is LyricsViewModel.State.NotFound ->
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.lyr_not_found), color = Color.White.copy(alpha = 0.7f), fontSize = 15.sp)
                }
            is LyricsViewModel.State.Loaded -> {
                val lyrics = s.lyrics
                val (activeIdx, lineProgress) = activeIndexAndProgress(lyrics, positionMs)
                val listState = rememberLazyListState()
                LaunchedEffect(lyrics, targetLanguage) {
                    vm.prepareTranslation(targetLanguage)
                }
                LaunchedEffect(activeIdx) {
                    if (activeIdx >= 0) {
                        listState.animateScrollToItem(activeIdx.coerceAtLeast(0), scrollOffset = -260)
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithCache {
                            val topFade = 24.dp.toPx()
                            val bottomFade = 20.dp.toPx()
                            val mask = Brush.verticalGradient(
                                0f to Color.Transparent,
                                (topFade / size.height) to Color.Black,
                                ((size.height - bottomFade) / size.height) to Color.Black,
                                1f to Color.Transparent,
                            )
                            onDrawWithContent {
                                drawContent()
                                drawRect(mask, blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                            }
                        },
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(vertical = 8.dp),
                        contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        itemsIndexed(lyrics.lines) { idx, line ->
                            val isCurrent = idx == activeIdx
                            val lp = if (isCurrent && lyrics.synced) lineProgress else 0f
                            LyricLineText(
                                text = line.text,
                                translation = s.translations?.getOrNull(idx),
                                showTranslation = s.showTranslation,
                                isActive = isCurrent,
                                synced = lyrics.synced,
                                progress = lp,
                                fontSize = 20.sp,
                                onTap = if (lyrics.synced) ({ SongPlayer.seekTo(line.timeMs) }) else null,
                                activeColor = accentColor,
                            )
                        }
                    }
                }
                val sameLanguage = s.sourceLanguage
                    ?.substringBefore('-')
                    ?.equals(targetLanguage.substringBefore('-'), ignoreCase = true) == true
                LyricsControlPanel(
                    isPlaying = playback.isPlaying,
                    positionMs = positionMs,
                    durationMs = SongPlayer.getDuration().coerceAtLeast(0L),
                    showTranslate = s.translationChecked && !sameLanguage,
                    translationActive = s.showTranslation,
                    translating = s.translating,
                    translationRequested = s.translationRequested,
                    onTranslate = { vm.toggleTranslation(targetLanguage) },
                )
            }
        }
    }
}

/** Inline lyrics card shown in the Now Playing scroll. */
@Composable
fun InlineLyrics(
    title: String,
    artist: String,
    album: String,
    accentColor: Color,
    onExpand: () -> Unit,
) {
    val vm: LyricsViewModel = hiltViewModel()
    LaunchedEffect(title, artist) {
        val durationSec = (SongPlayer.getDuration() / 1000).toInt()
        vm.load(title, artist, album, durationSec)
    }
    val state by vm.state.collectAsState()
    val playback by rememberLyricsPlayback()
    val positionMs = playback.positionMs

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp, 8.dp, 16.dp, 40.dp)
            .background(
                Brush.verticalGradient(listOf(accentColor.copy(alpha = 0.55f), accentColor.copy(alpha = 0.18f))),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onExpand() }
            .padding(20.dp)
        ) {
        when (val s = state) {
            is LyricsViewModel.State.Loading ->
                Text(stringResource(R.string.lyr_loading), color = Color.White.copy(alpha = 0.7f), fontSize = 15.sp)
            is LyricsViewModel.State.NotFound ->
                Text(stringResource(R.string.lyr_none), color = Color.White.copy(alpha = 0.7f), fontSize = 15.sp)
            is LyricsViewModel.State.Loaded -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.lyr_preview), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.weight(1f))
                }
                androidx.compose.foundation.layout.Spacer(modifier = Modifier.size(12.dp))

                val lyrics = s.lyrics
                val (activeIdx, lineProgress) = activeIndexAndProgress(lyrics, positionMs)
                val windowStart =
                    if (lyrics.synced) activeIdx.coerceIn(0, (lyrics.lines.size - PREVIEW_LINE_COUNT).coerceAtLeast(0))
                    else 0
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    lyrics.lines.drop(windowStart).take(PREVIEW_LINE_COUNT).forEachIndexed { i, line ->
                        val isCurrent = windowStart + i == activeIdx
                        val lp = if (isCurrent && lyrics.synced) lineProgress else 0f
                        LyricLineText(
                            text = line.text,
                            translation = s.translations?.getOrNull(windowStart + i),
                            showTranslation = s.showTranslation,
                            isActive = isCurrent,
                            synced = lyrics.synced,
                            progress = lp,
                            fontSize = 22.sp,
                            onTap = if (lyrics.synced) ({ SongPlayer.seekTo(line.timeMs) }) else null,
                            activeColor = accentColor,
                        )
                    }
                }
                androidx.compose.foundation.layout.Spacer(modifier = Modifier.size(18.dp))
                Box(
                    modifier = Modifier
                        .background(accentColor, shape = androidx.compose.foundation.shape.RoundedCornerShape(50))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onExpand() }
                        .padding(16.dp, 8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowRight,
                            tint = Color.Black,
                            modifier = Modifier.size(14.dp),
                            contentDescription = "",
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.lyr_show),
                            color = Color.Black,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

/** Button to show/hide lyrics translation. */
@Composable
private fun TranslateButton(
    active: Boolean,
    loading: Boolean,
    onClick: () -> Unit,
) {
    val text = if (active) stringResource(R.string.lyr_hide_translation) else stringResource(R.string.lyr_translate)
    IconButton(
        onClick = onClick,
        enabled = !loading,
    ) {
        Text(
            text = text,
            color = if (active) Color.White else Color.White.copy(alpha = 0.7f),
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

/** Controls at the bottom of the lyrics screen. */
@Composable
private fun LyricsControlPanel(
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    showTranslate: Boolean,
    translationActive: Boolean,
    translating: Boolean,
    translationRequested: Boolean,
    onTranslate: () -> Unit,
) {
    val progress = if (durationMs > 0L) {
        (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
    } else 0f
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        if (showTranslate) {
            TranslateButton(
                active = translationActive,
                loading = translating && translationRequested,
                onClick = onTranslate,
            )
        }
        LyricsSeekBar(
            progress = progress,
            onProgressFinished = { finalProgress ->
                SongPlayer.seekTo((durationMs * finalProgress).toLong())
            },
        )
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
        ) {
            Text(formatLyricsTime(positionMs), color = Color.White.copy(alpha = 0.72f), fontSize = 12.sp)
            Text(formatLyricsTime(durationMs), color = Color.White.copy(alpha = 0.72f), fontSize = 12.sp)
        }
        IconButton(
            onClick = {
                if (SongPlayer.isPlaying()) SongPlayer.pause() else SongPlayer.play()
            },
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 4.dp, bottom = 4.dp)
                .size(64.dp)
                .background(Color.White, CircleShape),
        ) {
            Icon(
                painter = painterResource(
                    if (isPlaying) R.drawable.ic_playing else R.drawable.play_svgrepo_com
                ),
                contentDescription = if (isPlaying) stringResource(R.string.lyr_pause) else stringResource(R.string.lyr_play),
                tint = Color.Black,
                modifier = Modifier.size(36.dp),
            )
        }
    }
}

/** Seek bar at the bottom of the lyrics screen. */
@Composable
private fun LyricsSeekBar(
    progress: Float,
    onProgressFinished: (Float) -> Unit,
) {
    var widthPx by remember { mutableStateOf(1f) }
    var value by remember { mutableStateOf(progress) }
    var dragging by remember { mutableStateOf(false) }
    var pendingSeek by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(progress, dragging, pendingSeek) {
        if (!dragging && (pendingSeek == null || abs(progress - pendingSeek!!) < 0.01f)) {
            value = progress
            pendingSeek = null
        }
    }
    LaunchedEffect(pendingSeek) {
        if (pendingSeek != null) {
            delay(1_500)
            pendingSeek = null
        }
    }

    fun updateValue(next: Float) {
        value = next.coerceIn(0f, 1f)
    }

    val dragState = rememberDraggableState { delta ->
        updateValue(value + delta / widthPx)
    }
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(widthPx) {
                detectTapGestures { offset ->
                    val finalValue = (offset.x / widthPx).coerceIn(0f, 1f)
                    value = finalValue
                    pendingSeek = finalValue
                    onProgressFinished(finalValue)
                }
            }
            .draggable(
                state = dragState,
                orientation = Orientation.Horizontal,
                onDragStarted = {
                    dragging = true
                    value = progress
                },
                onDragStopped = {
                    dragging = false
                    pendingSeek = value
                    onProgressFinished(value)
                },
            ),
    ) {
        val trackHeight = 3.dp.toPx()
        val centerY = size.height / 2f
        val corner = trackHeight / 2f
        drawRoundRect(
            color = Color.White.copy(alpha = 0.3f),
            topLeft = Offset(0f, centerY - trackHeight / 2f),
            size = Size(size.width, trackHeight),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner),
        )
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(0f, centerY - trackHeight / 2f),
            size = Size(size.width * value, trackHeight),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner),
        )
        drawCircle(Color.White, radius = 4.dp.toPx(), center = Offset(size.width * value, centerY))
    }
}

private fun formatLyricsTime(timeMs: Long): String {
    val totalSeconds = timeMs.coerceAtLeast(0L) / 1000L
    return "%d:%02d".format(totalSeconds / 60L, totalSeconds % 60L)
}
