package com.metrolist.music.utils.sabr

import android.content.Context
import android.net.Uri
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import com.metrolist.music.utils.cipher.CipherDeobfuscator
import com.metrolist.music.utils.cipher.PlayerJsFetcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import timber.log.Timber
import java.io.File
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Standalone EJS-based n-parameter transform solver for SABR URLs.
 *
 * Uses the same AST-based approach as yt-dlp's EJS solver (meriyah + astring +
 * yt.solver.core.js) to reliably extract and execute the n-transform function
 * from the YouTube player JS.
 */
object EjsNTransformSolver {
    private const val TAG = "Metrolist_EjsNSolver"

    private var solverWebView: SolverWebView? = null

    /**
     * Transform the 'n' parameter in a SABR streaming URL.
     * Returns the URL with the transformed 'n' value, or the original URL if transform fails.
     */
    suspend fun transformNParamInUrl(url: String): String {
        val nMatch = Regex("[?&]n=([^&]+)").find(url)
        if (nMatch == null) {
            Timber.tag(TAG).d("No 'n' parameter in SABR URL")
            return url
        }
        val nValue = Uri.decode(nMatch.groupValues[1])
        Timber.tag(TAG).d("SABR n-param: $nValue")

        return withContext(NonCancellable) {
            val solver = getOrCreateSolver()
            if (solver == null) {
                return@withContext url
            }

            if (!solver.nFunctionAvailable) {
                Timber.tag(TAG).e("EJS n-solver not available")
                return@withContext url
            }

            try {
                val transformed = solver.transformN(nValue)
                Timber.tag(TAG).d("SABR n-param transformed: $nValue -> $transformed")
                url.replaceFirst(
                    Regex("([?&])n=[^&]+"),
                    "$1n=${Uri.encode(transformed)}"
                )
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "SABR n-transform failed: ${e.message}")
                url
            }
        }
    }

    private suspend fun getOrCreateSolver(): SolverWebView? {
        solverWebView?.let { return it }

        return withContext(NonCancellable) {
            solverWebView?.let { return@withContext it }

            val result = PlayerJsFetcher.getPlayerJs(forceRefresh = false)
            if (result == null) {
                Timber.tag(TAG).e("Failed to get player JS for EJS solver")
                return@withContext null
            }
            val (playerJs, hash) = result
            Timber.tag(TAG).d("Creating EJS n-solver (player hash=$hash, ${playerJs.length} chars)")

            try {
                val sv = SolverWebView.create(CipherDeobfuscator.appContext, playerJs)
                solverWebView = sv
                sv
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "Failed to create EJS solver: ${e.message}")
                null
            }
        }
    }

    suspend fun close() {
        withContext(Dispatchers.Main) {
            solverWebView?.close()
        }
        solverWebView = null
    }

    class SolverWebView private constructor(
        context: Context,
        private val playerJs: String,
        initContinuation0: Continuation<SolverWebView>,
    ) {
        // Single-shot: onSolverReady/onSolverError both resume this continuation, and a
        // duplicate (or late) bridge callback used to double-resume and crash the process.
        private val initSlot = Slot(initContinuation0)

        private class Slot<T>(private val cont: Continuation<T>) {
            private var used = false
            fun take(): Continuation<T>? = synchronized(this) {
                if (used) null else { used = true; cont }
            }
        }
        private val webView = WebView(context)

        // Slot single-shot with id-checked take: a late/duplicate JS-bridge callback must
        // never double-resume (IllegalStateException out of the crash the process), and a
        // callback arriving after cancellation must find an empty slot. Synchronized
        // because bridge callbacks run on a WebView thread while timeouts run on Main.
        private val nLock = Any()

        @Volatile
        private var nContinuation: Continuation<String>? = null

        private fun takeNContinuation(): Continuation<String>? = synchronized(nLock) {
            nContinuation.also { nContinuation = null }
        }

        @Volatile
        var nFunctionAvailable: Boolean = false
            private set

        init {
            val settings = webView.settings
            @Suppress("SetJavaScriptEnabled")
            settings.javaScriptEnabled = true
            settings.allowFileAccess = true
            @Suppress("DEPRECATION")
            settings.allowFileAccessFromFileURLs = true
            settings.blockNetworkLoads = true

            webView.addJavascriptInterface(this, "EjsBridge")

            webView.webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                    val msg = m.message()
                    if (msg.contains("Uncaught")) {
                        Timber.tag(TAG).e("EJS WebView error: $msg at ${m.sourceId()}:${m.lineNumber()}")
                    }
                    return super.onConsoleMessage(m)
                }
            }
        }

        private fun loadSolverAndPlayer() {
            val cacheDir = File(webView.context.cacheDir, "ejs_solver")
            cacheDir.mkdirs()

            val assetManager = webView.context.assets
            for (file in listOf("meriyah.js", "astring.js", "yt.solver.core.js")) {
                assetManager.open("solver/$file").use { input ->
                    File(cacheDir, file).outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            }

            File(cacheDir, "player.js").writeText(playerJs)
            Timber.tag(TAG).d("EJS solver assets written (${playerJs.length} chars)")

            val html = """<!DOCTYPE html>
<html><head>
<script src="meriyah.js"></script>
<script src="astring.js"></script>
<script src="yt.solver.core.js"></script>
<script>
var _nSolver = null;

function initSolver() {
    try {
        EjsBridge.onLog('Reading player.js via XHR...');
        var xhr = new XMLHttpRequest();
        xhr.open('GET', 'player.js', true);
        xhr.onload = function() {
            try {
                var playerCode = xhr.responseText;
                if (!playerCode || playerCode.length < 1000) {
                    EjsBridge.onSolverError('Player JS too small: ' + (playerCode ? playerCode.length : 0));
                    return;
                }
                EjsBridge.onLog('Preprocessing with EJS solver (' + playerCode.length + ' chars)...');

                var result = jsc({
                    type: 'player',
                    player: playerCode,
                    requests: [],
                    output_preprocessed: true
                });

                if (result.type === 'error') {
                    EjsBridge.onSolverError('EJS preprocess: ' + result.error);
                    return;
                }

                EjsBridge.onLog('Evaluating preprocessed code...');
                var resultObj = {n: null, sig: null};
                (new Function('_result', result.preprocessed_player))(resultObj);

                _nSolver = resultObj.n;
                EjsBridge.onSolverReady((typeof _nSolver === 'function').toString());
            } catch(e) {
                EjsBridge.onSolverError(e.toString() + '\n' + (e.stack || ''));
            }
        };
        xhr.onerror = function() {
            EjsBridge.onSolverError('XHR failed to read player.js');
        };
        xhr.send();
    } catch(e) {
        EjsBridge.onSolverError(e.toString() + '\n' + (e.stack || ''));
    }
}

function transformN(nValue) {
    try {
        if (!_nSolver) {
            EjsBridge.onNError('N solver not available');
            return;
        }
        var result = _nSolver(nValue);
        if (result === undefined || result === null) {
            EjsBridge.onNError('N solver returned null/undefined');
            return;
        }
        EjsBridge.onNResult(String(result));
    } catch(e) {
        EjsBridge.onNError(e.toString() + '\n' + (e.stack || ''));
    }
}
</script>
</head><body onload="initSolver()"></body></html>"""

            webView.loadDataWithBaseURL(
                "file://${cacheDir.absolutePath}/",
                html, "text/html", "utf-8", null
            )
        }

        @JavascriptInterface
        fun onLog(message: String) {
            Timber.tag(TAG).d(message)
        }

        @JavascriptInterface
        fun onSolverReady(nAvailable: String) {
            nFunctionAvailable = nAvailable == "true"
            Timber.tag(TAG).d("EJS solver ready: n=$nFunctionAvailable")
            initSlot.take()?.let { cont -> runCatching { cont.resume(this) } }
        }

        @JavascriptInterface
        fun onSolverError(error: String) {
            Timber.tag(TAG).e("EJS solver error: $error")
            initSlot.take()?.let { cont -> runCatching { cont.resume(this) } }
        }

        suspend fun transformN(nValue: String): String {
            if (!nFunctionAvailable) {
                throw SabrException("EJS n-transform not available")
            }

            return withContext(Dispatchers.Main) {
                // A renderer that never answers used to suspend forever.
                withTimeout(EVAL_TIMEOUT_MS) {
                    suspendCancellableCoroutine { cont ->
                        synchronized(nLock) { nContinuation = cont }
                        // The caller going away (playback skipped) must empty the slot, or a
                        // late JS callback would resume an already-cancelled continuation.
                        cont.invokeOnCancellation { synchronized(nLock) { nContinuation = null } }
                        webView.evaluateJavascript(
                            "transformN('${escapeJsString(nValue)}')",
                            null
                        )
                    }
                }
            }
        }

        @JavascriptInterface
        fun onNResult(result: String) {
            Timber.tag(TAG).d("N-transform result: ${result.take(50)}")
            // The callback can arrive after the caller was cancelled: resuming a
            // cancelled continuation throws, so never let it escape the JS bridge.
            takeNContinuation()?.let { cont -> runCatching { cont.resume(result) } }
        }

        @JavascriptInterface
        fun onNError(error: String) {
            Timber.tag(TAG).e("N-transform error: $error")
            takeNContinuation()?.let { cont ->
                runCatching { cont.resumeWithException(SabrException("EJS n-transform failed: $error")) }
            }
        }

        fun close() {
            webView.clearHistory()
            webView.clearCache(true)
            webView.loadUrl("about:blank")
            webView.onPause()
            webView.removeAllViews()
            webView.destroy()
            Timber.tag(TAG).d("EJS solver WebView closed")
        }

        private fun escapeJsString(s: String): String {
            return s.replace("\\", "\\\\")
                .replace("'", "\\'")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
        }

        companion object {
            // A live solver answers in milliseconds (see CipherWebView.EVAL_TIMEOUT_MS);
            // this only fires when the renderer died or wedged.
            private const val EVAL_TIMEOUT_MS = 15_000L

            suspend fun create(context: Context, playerJs: String): SolverWebView {
                return withContext(Dispatchers.Main) {
                    // A stalled solver (asset unreadable, XHR hung) used to suspend forever.
                    withTimeout(INIT_TIMEOUT_MS) {
                        suspendCancellableCoroutine { cont ->
                            val sv = SolverWebView(context, playerJs, cont)
                            // Half-built WebView must not outlive a timed-out init.
                            cont.invokeOnCancellation { runCatching { sv.close() } }
                            sv.loadSolverAndPlayer()
                        }
                    }
                }
            }

            private const val INIT_TIMEOUT_MS = 30_000L
        }
    }
}
