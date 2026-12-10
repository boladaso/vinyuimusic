package com.azeitao.vinyuimusic.ui.components

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.ui.Modifier

/**
 * Aplica o padding das barras do sistema (status + navigation) para o conteúdo
 * não ficar atrás dos ícones. O fundo (definido no Box raiz do App) estende por
 * baixo das barras, então não aparece nenhuma faixa cinza — apenas os ícones
 * brancos flutuando sobre o fundo escuro do app.
 */
fun Modifier.systemBarsPaddingSafe(): Modifier =
    this.systemBarsPadding()

fun Modifier.navigationBarsPaddingSafe(): Modifier =
    this.navigationBarsPadding()

fun Modifier.statusBarsPaddingSafe(): Modifier =
    this.statusBarsPadding()

/**
 * Edge-to-edge: o conteúdo (fundo/gradiente/vídeo) se estende por baixo das
 * barras do sistema, que ficam transparentes e mostram o fundo do app.
 * Os ícones são claros (brancos) para ficarem visíveis sobre o fundo escuro.
 */
fun androidx.activity.ComponentActivity.setupEdgeToEdge() {
    androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
    // Força as barras transparentes: sem isso algumas ROMs desenham um scrim
    // (faixa cinza) atrás da status bar por cima do gradiente do Player.
    @Suppress("DEPRECATION")
    window.statusBarColor = android.graphics.Color.TRANSPARENT
    @Suppress("DEPRECATION")
    window.navigationBarColor = android.graphics.Color.TRANSPARENT
    // Ícones BRANCOS nas barras (visíveis sobre fundo escuro).
    androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)?.apply {
        isAppearanceLightStatusBars = false
        isAppearanceLightNavigationBars = false
    }
}