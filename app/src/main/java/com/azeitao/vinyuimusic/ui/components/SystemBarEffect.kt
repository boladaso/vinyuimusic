package com.azeitao.vinyuimusic.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import com.azeitao.vinyuimusic.ui.theme.AppBackground

/**
 * Paints the system status AND navigation bars with the exact colours of the current
 * screen so there is ZERO visible division between the bars and the app content
 * (no transparent gaps, no ROM scrim band).
 *
 * - [topColor]: the colour of the screen's topmost pixels (status bar area).
 * - [bottomColor]: the colour of the screen's bottommost pixels (navigation bar area).
 *
 * On dispose, both bars return to [AppBackground] — the app's baseline — which is
 * also what every other screen paints (via the default call in App), so navigating
 * between screens never shows a different bar colour.
 *
 * Screens with a cover-derived gradient pass their extracted colours:
 * Player → (dominant, Black); Album/Playlist/Liked → (dominant, AppBackground).
 */
@Composable
fun PaintSystemBars(topColor: Color, bottomColor: Color = AppBackground) {
    val view = LocalView.current
    val window = remember(view) {
        var ctx: Context? = view.context
        var activity: Activity? = null
        while (ctx != null) {
            if (ctx is Activity) { activity = ctx; break }
            ctx = (ctx as? ContextWrapper)?.baseContext
        }
        activity?.window
    }
    DisposableEffect(window, topColor, bottomColor) {
        @Suppress("DEPRECATION")
        window?.statusBarColor = topColor.toArgb()
        @Suppress("DEPRECATION")
        window?.navigationBarColor = bottomColor.toArgb()
        onDispose {
            @Suppress("DEPRECATION")
            window?.statusBarColor = AppBackground.toArgb()
            @Suppress("DEPRECATION")
            window?.navigationBarColor = AppBackground.toArgb()
        }
    }
}

/** Kept name for the single-colour case (both bars the same colour). */
@Composable
fun PaintStatusBar(color: Color) = PaintSystemBars(color, color)