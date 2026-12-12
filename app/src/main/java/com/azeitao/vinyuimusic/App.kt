package com.azeitao.vinyuimusic

import android.annotation.SuppressLint
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.azeitao.vinyuimusic.ui.components.WinterOverlay
import com.azeitao.vinyuimusic.ui.components.isWinter
import com.azeitao.vinyuimusic.ui.components.setupEdgeToEdge
import com.azeitao.vinyuimusic.ui.navigation.MainBottomNavigation
import com.azeitao.vinyuimusic.ui.navigation.MyNavHost
import com.azeitao.vinyuimusic.ui.navigation.Routes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext


@RequiresApi(Build.VERSION_CODES.S)
@SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
@Composable
fun App() {
    val bottomBarState = rememberSaveable { (mutableStateOf(true)) }
    val bottomBarPlayerState = rememberSaveable { (mutableStateOf(true)) }
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()

    // Control TopBar and BottomBar — write in an effect, never during composition.
    LaunchedEffect(navBackStackEntry?.destination?.route) {
        when (navBackStackEntry?.destination?.route) {
            Routes.Home.route, Routes.Search.route, Routes.Library.route -> bottomBarState.value = true
            // Album e Player são telas de conteúdo cheio: a bottom bar desaparece
            // para não reservar espaço (Scaffold innerPadding) e cortar o fundo.
            Routes.Album.route, Routes.Player.route -> bottomBarState.value = false
        }
    }

    Box(modifier = Modifier.background(com.azeitao.vinyuimusic.ui.theme.AppBackground)) {
        // Default: system bars match the app baseline so no band shows. Screens with
        // a cover-derived gradient override via PaintSystemBars(dominant, bottom).
        com.azeitao.vinyuimusic.ui.components.PaintSystemBars(com.azeitao.vinyuimusic.ui.theme.AppBackground)
        Scaffold(
            modifier = Modifier,
            bottomBar = {
                MainBottomNavigation(navController = navController, bottomBarState = bottomBarState, bottomBarPlayerState)
            }
        ) { innerPadding ->
            // O Player é imersivo: seu fundo (gradiente/vídeo) precisa cobrir a
            // área das barras do sistema. O Scaffold aplica topo=status bar e
            // base=bottomBar no innerPadding, o que empurraria o gradiente para
            // dentro e apareceria faixa da cor do container. Na rota do Player
            // zeramos topo/base (mantendo laterais); o próprio PlayerScreen
            // inseta só os controles (Column com systemBarsPadding).
            val isPlayerRoute = navBackStackEntry?.destination?.route == Routes.Player.route
            val layoutDirection = LocalLayoutDirection.current
            val contentPadding = if (isPlayerRoute) {
                PaddingValues(
                    start = innerPadding.calculateStartPadding(layoutDirection),
                    end = innerPadding.calculateEndPadding(layoutDirection),
                    top = 0.dp,
                    bottom = 0.dp,
                )
            } else {
                innerPadding
            }
            // NÃO aplicar systemBarsPaddingSafe() aqui: o innerPadding do Scaffold já
            // contém os insets das barras (topo=status bar, base=bottomBar).
            // Somar os dois causava padding duplo e a faixa no topo.
            Box(
                modifier = Modifier
                    .padding(contentPadding)
            ) {
                MyNavHost(
                    navHostController = navController,
                    bottomBarState = bottomBarState,
                    bottomBarPlayerState
                )
            }
        }
        // Winter on Home: snow at the top, frost over the bottom bar.
        // Re-read on every navigation (the effect key is the route), so turning it off
        // in Settings applies on the way back; the prefs read runs off the main thread.
        val localContext = androidx.compose.ui.platform.LocalContext.current
        val winterOverlayEnabled by produceState(
            initialValue = false,
            navBackStackEntry?.destination?.route,
        ) {
            value = withContext(Dispatchers.IO) {
                isWinter() && com.azeitao.vinyuimusic.data.preferences.isChristmasThemeEnabled(localContext)
            }
        }
        if (navBackStackEntry?.destination?.route == Routes.Home.route && winterOverlayEnabled) {
            WinterOverlay()
        }
        // Aviso de nova versão publicada no site (só aparece se houver uma).
        com.azeitao.vinyuimusic.ui.components.UpdateDialog()
    }
}


