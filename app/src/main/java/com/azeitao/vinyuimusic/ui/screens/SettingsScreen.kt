package com.azeitao.vinyuimusic.ui.screens

import android.annotation.SuppressLint
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavController
import com.azeitao.vinyuimusic.data.preferences.CROSSFADE_MAX_MS
import com.azeitao.vinyuimusic.data.preferences.StreamQuality
import com.azeitao.vinyuimusic.data.preferences.getCellularQuality
import com.azeitao.vinyuimusic.data.preferences.getCrossfadeMs
import com.azeitao.vinyuimusic.data.preferences.setCrossfadeMs
import com.azeitao.vinyuimusic.data.preferences.getDownloadQuality
import com.azeitao.vinyuimusic.data.preferences.isWebPlaybackEnabled
import com.azeitao.vinyuimusic.data.preferences.setWebPlaybackEnabled
import com.azeitao.vinyuimusic.data.preferences.getLyricTranslateLang
import com.azeitao.vinyuimusic.data.preferences.getPreloadAheadCount
import com.azeitao.vinyuimusic.data.preferences.getPreloadKb
import com.azeitao.vinyuimusic.data.preferences.isPreloadEnabled
import com.azeitao.vinyuimusic.data.preferences.getLosslessPrefetchAhead
import com.azeitao.vinyuimusic.data.preferences.isLosslessPrefetchEnabled
import com.azeitao.vinyuimusic.data.preferences.isPreloadFullCurrent
import com.azeitao.vinyuimusic.data.preferences.setLosslessPrefetchAhead
import com.azeitao.vinyuimusic.data.preferences.setLosslessPrefetchEnabled
import com.azeitao.vinyuimusic.data.preferences.setPreloadAheadCount
import com.azeitao.vinyuimusic.data.preferences.setPreloadEnabled
import com.azeitao.vinyuimusic.data.preferences.setPreloadFullCurrent
import com.azeitao.vinyuimusic.data.preferences.setPreloadKb
import com.azeitao.vinyuimusic.data.preferences.isVideoFallbackEnabled
import com.azeitao.vinyuimusic.data.preferences.getWifiQuality
import com.azeitao.vinyuimusic.data.preferences.setCellularQuality
import com.azeitao.vinyuimusic.data.preferences.setDownloadQuality
import com.azeitao.vinyuimusic.data.preferences.setLyricTranslateLang
import com.azeitao.vinyuimusic.data.preferences.setVideoFallbackEnabled
import com.azeitao.vinyuimusic.data.preferences.setWifiQuality
import com.azeitao.vinyuimusic.data.preferences.MusicSource
import com.azeitao.vinyuimusic.data.preferences.getPrimaryMusicSource
import com.azeitao.vinyuimusic.data.preferences.isYoutubeLoggedIn
import com.azeitao.vinyuimusic.data.preferences.setPrimaryMusicSource
import com.azeitao.vinyuimusic.ui.theme.AppBackground
import com.azeitao.vinyuimusic.data.preferences.getAppLanguage
import com.azeitao.vinyuimusic.data.preferences.setAppLanguage
import com.azeitao.vinyuimusic.ui.theme.AppPalette
import com.azeitao.vinyuimusic.R
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Locale

private val translateLanguages by lazy {
    Locale.getISOLanguages()
        .map { it to Locale.forLanguageTag(it).getDisplayLanguage(Locale.getDefault()) }
        .filter { it.second.isNotBlank() }
        .sortedBy { it.second }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(navController: NavController) {
    val context = LocalContext.current

    var wifiQ by remember { mutableStateOf(getWifiQuality(context)) }
    var cellQ by remember { mutableStateOf(getCellularQuality(context)) }
    var dlQ by remember { mutableStateOf(getDownloadQuality(context)) }
    var crossfadeMs by remember { mutableStateOf(getCrossfadeMs(context).toFloat()) }
    var videoFallback by remember { mutableStateOf(isVideoFallbackEnabled(context)) }
    var selectedLanguage by remember { mutableStateOf(getLyricTranslateLang(context)) }
    var languageQuery by remember { mutableStateOf("") }
    // Prefs are blocking SharedPreferences reads: load them ONCE into state
    // instead of reading them on every recomposition, and re-read when the
    // screen resumes so a login made in the Deezer/YouTube screens is
    // reflected instead of leaving a stale selection.
    var deezerArl by remember { mutableStateOf<String?>(null) }
    var deezerTier by remember { mutableStateOf("") }
    var youtubeConnected by remember { mutableStateOf(false) }
    var primarySource by remember { mutableStateOf(MusicSource.YOUTUBE_MUSIC) }
    var webPlayback by remember { mutableStateOf(false) }
    val reloadPrefs: () -> Unit = {
        deezerArl = com.azeitao.vinyuimusic.data.preferences.getDeezerArl(context)
        deezerTier = com.azeitao.vinyuimusic.data.preferences.getDeezerTier(context)
        youtubeConnected = isYoutubeLoggedIn(context)
        primarySource = getPrimaryMusicSource(context) ?: MusicSource.YOUTUBE_MUSIC
        webPlayback = isWebPlaybackEnabled(context)
    }
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_START) reloadPrefs()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // One synchronous read on first composition keeps the very first frame
    // correct; later updates come from the ON_START observer above.
    LaunchedEffect(Unit) { reloadPrefs() }
    val deezerConnected = deezerArl != null

    Scaffold(
        containerColor = AppBackground,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.settings_title), color = Color.White, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .size(26.dp)
                            .clickable { navController.popBackStack() }
                    )
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = AppBackground)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                        
                .padding(padding)
                .consumeWindowInsets(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            SettingsCard(stringResource(R.string.settings_card_sources), Icons.Default.PlayArrow, stringResource(R.string.settings_card_sources_sub)) {
                SettingsSwitchRow(
                    title = "Spotify web playback",
                    subtitle = "Stream tracks and podcast episodes through Spotify's own web player (needed for podcasts)",
                    checked = webPlayback,
                ) {
                    webPlayback = it
                    setWebPlaybackEnabled(context, it)
                    com.azeitao.vinyuimusic.di.SongPlayer.webPlayerEnabled = it
                }

                Spacer(Modifier.height(12.dp))
                SourceSettingRow(
                    title = "YouTube Music",
                    subtitle = if (youtubeConnected) "Connected — explicit and age-restricted playback enabled" else "Login required for explicit and age-restricted songs",
                    selected = primarySource == MusicSource.YOUTUBE_MUSIC,
                ) {
                    if (youtubeConnected) {
                        primarySource = MusicSource.YOUTUBE_MUSIC
                        setPrimaryMusicSource(context, primarySource)
                    } else {
                        navController.navigate(com.azeitao.vinyuimusic.ui.navigation.Routes.YouTubeLogin.route)
                    }
                }
                SourceSettingRow(
                    title = "Deezer",
                    subtitle = if (deezerConnected) "Connected${if (deezerTier.isNotBlank()) " — $deezerTier" else ""}" else "Not connected",
                    selected = primarySource == MusicSource.DEEZER,
                ) {
                    if (deezerConnected) {
                        primarySource = MusicSource.DEEZER
                        setPrimaryMusicSource(context, primarySource)
                        com.azeitao.vinyuimusic.data.preferences.setDeezerEnabled(context, true)
                    } else {
                        navController.navigate(com.azeitao.vinyuimusic.ui.navigation.Routes.DeezerLogin.route)
                    }
                }
                Text(
                    text = if (youtubeConnected) "Reconnect YouTube Music" else "Log in to YouTube Music",
                    color = AppPalette,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { navController.navigate(com.azeitao.vinyuimusic.ui.navigation.Routes.YouTubeLogin.route) }
                        .padding(vertical = 12.dp),
                )
                Text(
                    text = if (deezerConnected) "Reconnect / switch account" else "Log in to Deezer",
                    color = AppPalette,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            navController.navigate(com.azeitao.vinyuimusic.ui.navigation.Routes.DeezerLogin.route)
                        }
                        .padding(vertical = 14.dp),
                )
                if (deezerConnected) {
                    Text(
                        text = "Disconnect Deezer",
                        color = Color(0xFFE57373),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                com.azeitao.vinyuimusic.data.preferences.clearDeezer(context)
                                navController.navigate(com.azeitao.vinyuimusic.ui.navigation.Routes.Settings.route) {
                                    popUpTo(com.azeitao.vinyuimusic.ui.navigation.Routes.Settings.route) { inclusive = true }
                                }
                            }
                            .padding(vertical = 12.dp),
                    )
                }

            }
            Spacer(Modifier.height(12.dp))
            SettingsCard(stringResource(R.string.settings_card_quality), Icons.Default.Star, stringResource(R.string.settings_card_quality_sub)) {
                QualityPicker(
                    title = "Streaming over Wi-Fi",
                    selected = wifiQ,
                ) { wifiQ = it; setWifiQuality(context, it) }

                QualityPicker(
                    title = "Streaming over cellular",
                    selected = cellQ,
                ) { cellQ = it; setCellularQuality(context, it) }

                QualityPicker(
                    title = "Download quality",
                    selected = dlQ,
                ) { dlQ = it; setDownloadQuality(context, it) }

                // Lossless FLAC comes from the Tidal community backend (no login) and, if
                // connected, Deezer HiFi. Falls back to best-quality YouTube on a miss.
                val losslessNote = if (deezerConnected) {
                    "Lossless: Tidal (free) + Deezer${if (deezerTier.isNotBlank()) " $deezerTier" else ""} — real FLAC"
                } else {
                    "Lossless: Tidal community FLAC (no login needed) — or add Deezer HiFi below"
                }
                Text(
                    losslessNote,
                    color = Color(0xFFB3B3B3),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(start = 4.dp, top = 6.dp),
                )

                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Crossfade", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(
                        if (crossfadeMs <= 0f) "Off" else "${(crossfadeMs / 1000f).let { String.format(Locale.US, "%.0f", it) }}s",
                        color = if (crossfadeMs <= 0f) Color(0xFFB3B3B3) else AppPalette,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    "Blend the end of a song into the start of the next",
                    color = Color(0xFFB3B3B3),
                    fontSize = 13.sp,
                )
                Slider(
                    value = crossfadeMs,
                    onValueChange = { crossfadeMs = it },
                    onValueChangeFinished = { setCrossfadeMs(context, crossfadeMs.toInt()) },
                    valueRange = 0f..CROSSFADE_MAX_MS.toFloat(),
                    steps = (CROSSFADE_MAX_MS / 1000) - 1, // 1-second stops
                    colors = SliderDefaults.colors(
                        thumbColor = AppPalette,
                        activeTrackColor = AppPalette,
                        inactiveTrackColor = Color(0xFF333333),
                    ),
                )
            }
            Spacer(Modifier.height(12.dp))
            SettingsCard(stringResource(R.string.settings_card_preload), ImageVector.vectorResource(R.drawable.ic_download), stringResource(R.string.settings_card_preload_sub)) {

                var preloadOn by remember { mutableStateOf(isPreloadEnabled(context)) }
                SettingsSwitchRow(
                    title = "Preload upcoming tracks",
                    subtitle = "Cache a slice of the next tracks so switching is instant (uses data)",
                    checked = preloadOn,
                ) {
                    preloadOn = it
                    setPreloadEnabled(context, it)
                }

                var aheadCount by remember { mutableStateOf(getPreloadAheadCount(context).toFloat()) }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Tracks ahead",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = aheadCount.toInt().toString(),
                        color = if (preloadOn) AppPalette else Color(0xFFB3B3B3),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Slider(
                    value = aheadCount,
                    onValueChange = { aheadCount = it },
                    onValueChangeFinished = { setPreloadAheadCount(context, aheadCount.toInt()) },
                    valueRange = 1f..10f,
                    steps = 8, // 1-step stops
                    enabled = preloadOn,
                    colors = SliderDefaults.colors(
                        thumbColor = AppPalette,
                        activeTrackColor = AppPalette,
                        inactiveTrackColor = Color(0xFF333333),
                    ),
                )

                var preloadKb by remember { mutableStateOf(getPreloadKb(context).toFloat()) }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Slice size",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "%.1f MB".format(preloadKb / 1024f),
                        color = if (preloadOn) AppPalette else Color(0xFFB3B3B3),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Slider(
                    value = preloadKb,
                    onValueChange = { preloadKb = it },
                    onValueChangeFinished = { setPreloadKb(context, preloadKb.toInt()) },
                    valueRange = 256f..8192f,
                    steps = 30,
                    enabled = preloadOn,
                    colors = SliderDefaults.colors(
                        thumbColor = AppPalette,
                        activeTrackColor = AppPalette,
                        inactiveTrackColor = Color(0xFF333333),
                    ),
                )

                var fullCurrent by remember { mutableStateOf(isPreloadFullCurrent(context)) }
                SettingsSwitchRow(
                    title = "Cache the playing track in full",
                    subtitle = "Buffer 100% of the current song instead of just a slice",
                    checked = fullCurrent,
                ) {
                    fullCurrent = it
                    setPreloadFullCurrent(context, it)
                }

                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Em qualidade LOSSLESS o trecho não funciona (a URL do FLAC expira). " +
                        "Nesse modo o app baixa a faixa inteira das próximas músicas e toca do arquivo local.",
                    color = Color(0xFF8A8A8A),
                    fontSize = 11.sp,
                    modifier = Modifier.padding(start = 4.dp, top = 2.dp, bottom = 8.dp),
                )

                // ── lossless: arquivo inteiro das próximas ──
                var losslessPreloadOn by remember { mutableStateOf(isLosslessPrefetchEnabled(context)) }
                SettingsSwitchRow(
                    title = "Baixar a faixa inteira (lossless)",
                    subtitle = "Pré-carrega as próximas músicas como arquivo — troca instantânea. Ocupa espaço (limpe em Downloads).",
                    checked = losslessPreloadOn,
                ) {
                    losslessPreloadOn = it
                    setLosslessPrefetchEnabled(context, it)
                }

                var losslessAhead by remember { mutableStateOf(getLosslessPrefetchAhead(context).toFloat()) }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Faixas à frente (lossless)",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = losslessAhead.toInt().toString(),
                        color = if (losslessPreloadOn) AppPalette else Color(0xFFB3B3B3),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Slider(
                    value = losslessAhead,
                    onValueChange = { losslessAhead = it },
                    onValueChangeFinished = { setLosslessPrefetchAhead(context, losslessAhead.toInt()) },
                    valueRange = 1f..5f,
                    steps = 3,
                    enabled = losslessPreloadOn,
                    colors = SliderDefaults.colors(
                        thumbColor = AppPalette,
                        activeTrackColor = AppPalette,
                        inactiveTrackColor = Color(0xFF333333),
                    ),
                )

            }
            Spacer(Modifier.height(12.dp))
            SettingsCard(stringResource(R.string.settings_card_content), Icons.Default.List, stringResource(R.string.settings_card_content_sub)) {
                SettingsSwitchRow(
                    title = "Allow video fallback",
                    subtitle = "Use regular YouTube videos only after Music song results fail",
                    checked = videoFallback,
                ) {
                    videoFallback = it
                    setVideoFallbackEnabled(context, it)
                }

                Spacer(Modifier.height(8.dp))
                val languageMatches = remember(languageQuery) {
                    val query = languageQuery.trim()
                    if (query.isBlank()) {
                        emptyList()
                    } else {
                        translateLanguages.filter { (code, name) ->
                            code.contains(query, true) || name.contains(query, true)
                        }.sortedWith(
                            compareByDescending<Pair<String, String>> {
                                it.first.equals(query, true) || it.second.equals(query, true)
                            }.thenBy { it.second }
                        ).take(8)
                    }
                }
                OutlinedTextField(
                    value = languageQuery,
                    onValueChange = {
                        languageQuery = it
                        if (it.isBlank()) {
                            selectedLanguage = ""
                            setLyricTranslateLang(context, "")
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    singleLine = true,
                    label = { Text("Translate lyrics to", color = Color(0xFFB3B3B3)) },
                    placeholder = { Text("Search languages", color = Color(0xFF72728A)) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        cursorColor = AppPalette,
                        focusedBorderColor = AppPalette,
                        unfocusedBorderColor = Color(0xFF3A3A46),
                        focusedLabelColor = AppPalette,
                        unfocusedLabelColor = Color(0xFFB3B3B3),
                        focusedContainerColor = AppBackground,
                        unfocusedContainerColor = AppBackground,
                    ),
                )
                languageMatches.forEach { (code, name) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF1A1A20))
                            .clickable {
                                selectedLanguage = code
                                setLyricTranslateLang(context, code)
                                languageQuery = ""
                            }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(name, color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
                        Text(code, color = AppPalette, fontSize = 13.sp)
                    }
                }
                Text(
                    text = if (selectedLanguage.isBlank()) {
                        "Using phone language"
                    } else {
                        "Selected: ${translateLanguages.firstOrNull { it.first == selectedLanguage }?.second ?: selectedLanguage} ($selectedLanguage)"
                    },
                    color = Color(0xFFB3B3B3),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                )

            }
            Spacer(Modifier.height(12.dp))
            SettingsCard(stringResource(R.string.settings_card_advanced), Icons.Default.Settings, stringResource(R.string.settings_card_advanced_sub)) {
                val soulseekScope = rememberCoroutineScope()
                var soulseekOn by remember { mutableStateOf(com.azeitao.vinyuimusic.data.preferences.isSoulseekEnabled(context)) }
                SettingsSwitchRow(
                    title = "Soulseek lossless fallback",
                    subtitle = "With Lossless selected, fetch FLACs from Soulseek (peer-to-peer) for playback and downloads. Uses data and shows your IP to peers.",
                    checked = soulseekOn,
                ) {
                    soulseekOn = it
                    com.azeitao.vinyuimusic.data.preferences.setSoulseekEnabled(context, it)
                    // Off: leave the network now and close the listening port.
                    // disconnect() is blocking network I/O, so run it off the main
                    // thread on a managed scope instead of a raw throwaway Thread.
                    if (!it) soulseekScope.launch(Dispatchers.IO) {
                        com.azeitao.vinyuimusic.soulseek.SoulseekClient.disconnect()
                    }
                }
                if (soulseekOn) {
                    // Live status, so a failing login or search is visible instead of silent.
                    var slskStatus by remember { mutableStateOf("") }
                    LaunchedEffect(Unit) {
                        while (true) {
                            val account = com.azeitao.vinyuimusic.soulseek.SoulseekClient.loggedInAs
                            val drops = com.azeitao.vinyuimusic.soulseek.SoulseekClient.drops
                            slskStatus = (if (account != null) "Connected as $account" else "Not connected") +
                                (if (drops > 0) " · connection dropped $drops×" else "") +
                                "\nLast: " + com.azeitao.vinyuimusic.soulseek.SoulseekSource.lastStatus
                            kotlinx.coroutines.delay(2_000)
                        }
                    }
                    Text(
                        text = slskStatus,
                        color = Color(0xFFB3B3B3),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(start = 4.dp, top = 2.dp, bottom = 6.dp),
                    )
                }

                Spacer(Modifier.height(8.dp))
                    var diagOn by remember { mutableStateOf(com.azeitao.vinyuimusic.data.preferences.isDiagEnabled(context)) }
                    com.azeitao.vinyuimusic.ui.screens.SettingsSwitchRow(
                        title = stringResource(R.string.settings_diag_on),
                        subtitle = stringResource(R.string.settings_diag_on_sub),
                        checked = diagOn,
                    ) {
                        diagOn = it
                        com.azeitao.vinyuimusic.data.preferences.setDiagEnabled(context, it)
                        com.azeitao.vinyuimusic.di.PreloadDiag.enabled = it
                    }
                    Text(
                        text = stringResource(R.string.settings_diag_hint),
                        color = Color(0xFF8A8A94),
                        fontSize = 11.sp,
                        modifier = Modifier.padding(start = 4.dp, top = 2.dp, bottom = 8.dp),
                    )
                    Text(
                        text = stringResource(R.string.settings_diag_copy),
                        color = AppPalette,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                                cm?.setPrimaryClip(
                                    android.content.ClipData.newPlainText(
                                        "vinyui-diag",
                                        com.azeitao.vinyuimusic.di.PreloadDiag.dump(),
                                    ),
                                )
                                android.widget.Toast.makeText(context, "Registro copiado", android.widget.Toast.LENGTH_SHORT).show()
                            }
                            .padding(vertical = 10.dp),
                    )
                    Text(
                        text = stringResource(R.string.settings_diag_clear),
                        color = Color(0xFFE57373),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { com.azeitao.vinyuimusic.di.PreloadDiag.clear() }
                            .padding(vertical = 8.dp),
                    )
            }
            Spacer(Modifier.height(12.dp))
            SettingsCard(stringResource(R.string.settings_card_account), Icons.Default.Person, stringResource(R.string.settings_card_account_sub)) {
                // ── idioma (auto segue o aparelho) ──
                var appLang by remember { mutableStateOf(getAppLanguage(context)) }
                Text(stringResource(R.string.settings_language), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                val act = context as? android.app.Activity
                listOf(
                    "auto" to stringResource(R.string.settings_language_auto,
                        java.util.Locale.getDefault().getDisplayLanguage(java.util.Locale.getDefault())),
                    "pt-BR" to stringResource(R.string.settings_language_pt),
                    "en" to stringResource(R.string.settings_language_en),
                    "es" to stringResource(R.string.settings_language_es),
                ).forEach { (tag, label) ->
                    SourceSettingRow(
                        title = label,
                        subtitle = "",
                        selected = appLang == tag,
                    ) {
                        appLang = tag
                        setAppLanguage(context, tag)
                        act?.recreate()
                    }
                }
                Spacer(Modifier.height(8.dp))
                var christmas by remember { mutableStateOf(com.azeitao.vinyuimusic.data.preferences.isChristmasThemeEnabled(context)) }
                SettingsSwitchRow(
                    title = "Christmas theme",
                    subtitle = "Snowflakes and frost on Home in winter (December to February).",
                    checked = christmas,
                ) {
                    christmas = it
                    com.azeitao.vinyuimusic.data.preferences.setChristmasThemeEnabled(context, it)
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Log out",
                    color = Color(0xFFE57373),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            com.azeitao.vinyuimusic.data.api.SpotifySession.setSpDc(context, "")
                            com.azeitao.vinyuimusic.data.api.Api.HomeCache.clear()
                            navController.navigate(com.azeitao.vinyuimusic.ui.navigation.Routes.Login.route) {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                        .padding(vertical = 14.dp)
                )
                Spacer(Modifier.height(40.dp))
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    icon: ImageVector,
    subtitle: String,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF16161C))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(AppPalette.copy(alpha = 0.16f)),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = AppPalette,
                    modifier = Modifier.size(17.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, color = Color(0xFF8A8A94), fontSize = 11.sp)
            }
        }
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun SourceSettingRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .background(if (selected) Color(0xFF1A1A20) else Color.Transparent)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = Color(0xFFB3B3B3), fontSize = 12.sp)
        }
        if (selected) {
            Icon(Icons.Filled.Check, contentDescription = "Selected", tint = AppPalette, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = Color(0xFFB3B3B3), fontSize = 12.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = AppPalette,
                uncheckedThumbColor = Color(0xFFB3B3B3),
                uncheckedTrackColor = Color(0xFF333333),
            ),
        )
    }
}

@Composable
private fun QualityPicker(
    title: String,
    selected: StreamQuality,
    onSelect: (StreamQuality) -> Unit
) {
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
        Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        StreamQuality.entries.forEach { q ->
            val isSel = q == selected
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelect(q) }
                    .background(if (isSel) Color(0xFF1A1A20) else Color.Transparent)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(q.label, color = Color.White, fontSize = 15.sp)
                    Text(q.detail, color = Color(0xFFB3B3B3), fontSize = 12.sp)
                }
                if (isSel) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = "Selected",
                        tint = AppPalette,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
        }
    }
}
