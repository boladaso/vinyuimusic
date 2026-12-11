package com.azeitao.vinyuimusic

import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.azeitao.vinyuimusic.di.SongPlayer
import com.azeitao.vinyuimusic.di.PreloadDiag
import com.azeitao.vinyuimusic.data.preferences.isDiagEnabled
import com.azeitao.vinyuimusic.ui.components.setupEdgeToEdge
import com.azeitao.vinyuimusic.ui.notification.PlaybackService
import com.azeitao.vinyuimusic.ui.theme.VinyuTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    /**
     * Aplica o idioma escolhido nas configurações antes de a tela existir —
     * "auto" segue o aparelho. Assim o Compose já nasce com os resources do
     * idioma certo (values-en, values-es …).
     */
    override fun attachBaseContext(newBase: android.content.Context) {
        val lang = com.azeitao.vinyuimusic.data.preferences.getAppLanguage(newBase)
        val ctx =
            if (lang.isBlank() || lang == "auto") newBase
            else applyLocale(newBase, lang)
        super.attachBaseContext(ctx)
    }

    private fun applyLocale(base: android.content.Context, lang: String): android.content.Context {
        val locale = java.util.Locale.forLanguageTag(lang)
        java.util.Locale.setDefault(locale)
        val config = android.content.res.Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }

    private var controllerFuture: ListenableFuture<MediaController>? = null

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* no-op */ }

    @OptIn(UnstableApi::class)
    @RequiresApi(Build.VERSION_CODES.S)
    override fun onCreate(savedInstanceState: Bundle?){

        super.onCreate(savedInstanceState)
        this.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)

        // Ask for notification permission (Android 13+) so the media notification shows.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }

        // Connect a controller to bootstrap the MediaSessionService: this brings up
        // the system media notification and keeps playback alive in the background.
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync()


        setupEdgeToEdge()
        // Diagnóstico do pré-carregamento: liga/desliga conforme a preferência.
        PreloadDiag.enabled = isDiagEnabled(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        // Predictive Back (Android 15): o dispatcher consome o gesto de volta quando
        // há estado interno para limpar (ex.: sheet de letras aberto no PlayerScreen)
        // e deixa o NavHost popar a back stack quando não há estado. Isso evita que o
        // gesto feche o app inesperadamente no tablet.
        onBackPressedDispatcher.addCallback(object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Deixa o NavHost e os BackHandlers das telas tratarem o evento.
                // Se não houver mais nada na back stack, o sistema fecha a Activity normalmente.
            }
        })

        setContent {

            VinyuTheme {
                // A surface container using the 'background' color from the theme
                    App()

            }
        }

        // Spotify web-player engine: attach its hidden WebView AFTER setContent so the
        // Compose content view doesn't replace/orphan it (an orphaned WebView gets
        // a 0×0 viewport and Spotify won't render/navigate). Attaching UNCONDITIONALLY
        // is what makes the player usable at all: the Widevine probe (which sets
        // canPlay — the gate that lets podcast episodes start) only runs after a
        // page loads, and the page only loads when attach() ran. Gating attach on a
        // non-blank sp_dc left the player uninitialized after reinstalls, so
        // episodes — which have no YouTube/Soulseek alternative — never started.
        com.azeitao.vinyuimusic.di.SpotifyWebPlayer.attach(this)

        // Capas locais: reextrai as que o Android apagou do cache antigo
        // (roda em background; não bloqueia a abertura do app).
        kotlin.concurrent.thread(name = "local-art-repair") {
            runCatching {
                com.azeitao.vinyuimusic.data.local.LocalArt.repairMissing(applicationContext)
            }
        }

        showCrashReportsIfAny()
    }

    /**
     * Shows the newest unhandled-crash report captured by [com.azeitao.vinyuimusic.crash.CrashCapture]
     * (logcat is unavailable on this device, so the report is the evidence). The file
     * also stays on disk under files/crash-reports/ for later collection.
     */
    private fun showCrashReportsIfAny() {
        val reports = com.azeitao.vinyuimusic.crash.CrashCapture.pendingReports(this)
        if (reports.isEmpty()) return
        val newest = reports.first()
        val text = runCatching { newest.readText() }.getOrNull() ?: return
        val scroll = android.widget.ScrollView(this)
        val tv = android.widget.TextView(this).apply {
            this.text = text
            setTextColor(android.graphics.Color.WHITE)
            textSize = 11f
            typeface = android.graphics.Typeface.MONOSPACE
            setPadding(24, 24, 24, 24)
        }
        scroll.addView(tv)
        android.app.AlertDialog.Builder(this)
            .setTitle("O app caiu na última vez (${reports.size} relatório(s))")
            .setView(scroll)
            .setPositiveButton("Copiar") { _, _ ->
                val clip = getSystemService(android.content.ClipboardManager::class.java)
                clip?.setPrimaryClip(android.content.ClipData.newPlainText("crash", text))
                android.widget.Toast.makeText(this, "Relatório copiado", android.widget.Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Fechar") { d, _ -> d.dismiss() }
            .setNeutralButton("Apagar") { _, _ ->
                reports.forEach { com.azeitao.vinyuimusic.crash.CrashCapture.deleteReport(it) }
                android.widget.Toast.makeText(this, "Relatórios apagados", android.widget.Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    override fun onDestroy() {
        super.onDestroy()
        controllerFuture?.let { MediaController.releaseFuture(it) }
        SongPlayer.release()
    }
}


