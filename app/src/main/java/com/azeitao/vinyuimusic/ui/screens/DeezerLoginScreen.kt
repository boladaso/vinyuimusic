package com.azeitao.vinyuimusic.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.navigation.NavController
import com.azeitao.vinyuimusic.data.preferences.setDeezerArl
import com.azeitao.vinyuimusic.data.preferences.setDeezerTier
import com.azeitao.vinyuimusic.data.preferences.MusicSource
import com.azeitao.vinyuimusic.data.preferences.setPrimaryMusicSource
import com.azeitao.vinyuimusic.deezer.DeezerSession
import com.azeitao.vinyuimusic.ui.navigation.Routes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

private const val DEEZER_LOGIN_URL = "https://www.deezer.com/login"
private const val DEEZER_PURPLE = 0xFFA238FF

/**
 * Deezer login. Shows Deezer's own web login in a full-screen WebView and
 * watches for the `arl` cookie it sets on success. The ARL is the account token
 * the streaming layer ([DeezerSession]) authenticates with; once captured we
 * store it, detect the account tier, and return to Settings.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun DeezerLoginScreen(navController: NavController, next: String = "") {
    val context = LocalContext.current

    var statusMessage by remember { mutableStateOf("Log in to Deezer") }
    var hasError by remember { mutableStateOf(false) }
    val captured = remember { AtomicBoolean(false) }

    // Poll for the arl cookie — it's set on .deezer.com the moment login succeeds.
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            if (captured.get()) continue
            val arl = extractDeezerCookie("arl")
            if (arl.isNullOrBlank() || !captured.compareAndSet(false, true)) continue
            statusMessage = "Connecting…"
            // authorize() performs network + JSON work and the preference writes
            // are disk I/O: run them off the main thread, and never leave the
            // screen stuck on "Connecting…" when one of them throws.
            val tier = withContext(Dispatchers.IO) {
                runCatching {
                    setDeezerArl(context, arl)
                    DeezerSession.setArl(arl)
                    DeezerSession.authorize()
                    val t = when (DeezerSession.entitledQuality) {
                        DeezerSession.QUALITY_FLAC -> "Premium (FLAC)"
                        DeezerSession.QUALITY_MP3_320 -> "Premium (MP3 320)"
                        else -> "Free (MP3 128)"
                    }
                    setDeezerTier(context, t)
                    setPrimaryMusicSource(context, MusicSource.DEEZER)
                    t
                }.getOrNull()
            }
            if (tier == null) {
                statusMessage = "Couldn't connect Deezer. Check your connection and try again."
                hasError = true
                captured.set(false)
                continue
            }
            statusMessage = "Signed in — $tier"
            delay(400)
            when (next) {
                "home" -> {
                    // next="home" comes from MusicSourceScreen or DeezerIntroScreen;
                    // drop whichever launched us (inclusive) plus this screen so
                    // Home becomes the root instead of reopening the intro.
                    val upTo = navController.previousBackStackEntry?.destination?.route
                        ?: Routes.DeezerIntro.route
                    navController.navigate(Routes.Home.route) {
                        popUpTo(upTo) { inclusive = true }
                    }
                }
                else -> navController.popBackStack()
            }
            break
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize().padding(top = 40.dp),
            factory = { ctx ->
                val cookieManager = CookieManager.getInstance()
                cookieManager.setAcceptCookie(true)
                WebView(ctx).apply {
                    cookieManager.setAcceptThirdPartyCookies(this, true)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.databaseEnabled = true
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    // O OAuth (Facebook/Google) abre janelas e usa redirecionamentos;
                    // sem isso a WebView fica em branco no meio do login.
                    settings.setSupportMultipleWindows(false)
                    settings.javaScriptCanOpenWindowsAutomatically = true
                    // O UA de WebView ("; wv"/"Version/4.0") é recusado por vários
                    // fluxos de autenticação: passa a se apresentar como Chrome.
                    settings.userAgentString = settings.userAgentString
                        .replace("; wv", "")
                        .replace("Version/4.0 ", "")
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {}
                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            if (captured.get()) return
                            val host = url?.let { android.net.Uri.parse(it).host }.orEmpty()
                            if (host.isNotBlank()) statusMessage = "Aguardando login… ($host)"
                        }
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: android.webkit.WebResourceRequest?,
                        ): Boolean {
                            val url = request?.url ?: return false
                            // http(s) fica na própria WebView (mesma sessão/cookies);
                            // esquemas externos (intent://, deezer://) não têm app.
                            return url.scheme != "http" && url.scheme != "https"
                        }
                    }
                    loadUrl(DEEZER_LOGIN_URL)
                }
            },
            // AndroidView only detaches the view; a WebView must be destroyed
            // explicitly or it keeps the Activity context and the Chromium
            // renderer alive after the login screen leaves composition.
            onRelease = { view ->
                view.stopLoading()
                view.destroy()
            },
        )

        Box(
            modifier = Modifier.fillMaxWidth().height(40.dp).background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = statusMessage,
                color = if (hasError) Color(0xFFE22134) else Color(DEEZER_PURPLE),
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
            )
        }
    }
}

private fun extractDeezerCookie(name: String): String? {
    val all = CookieManager.getInstance().getCookie("https://www.deezer.com") ?: return null
    return all.split(";")
        .mapNotNull {
            val parts = it.trim().split("=", limit = 2)
            if (parts.size == 2) parts[0].trim() to parts[1].trim() else null
        }
        .firstOrNull { it.first == name && it.second.isNotBlank() }
        ?.second
}
