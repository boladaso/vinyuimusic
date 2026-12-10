package com.azeitao.vinyuimusic.data.api

import android.content.Context
import android.util.Log
import com.metrolist.spotify.Spotify
import com.metrolist.spotify.SpotifyAuth
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Ensures the [Spotify] singleton holds a valid web access token before any
 * metadata call. Mirrors how Meld authenticates: a logged-in `sp_dc` cookie is
 * exchanged for a short-lived bearer token via [SpotifyAuth.fetchAccessToken].
 *
 * The `sp_dc` cookie is read from [SpotifySession]; paste yours there (or via
 * the in-app settings hook) to enable real Spotify data. Tokens are cached
 * until ~1 minute before expiry and refreshed on demand.
 */
object SpotifyTokenProvider {
    private const val TAG = "SpotifyTokenProvider"
    private val mutex = Mutex()
    private var expiresAtMs: Long = 0L
    // Each attempt costs 3 requests (one to the rate-limited GitHub API), so a failure
    // is remembered briefly instead of being retried by every call on every screen.
    private const val FAILURE_BACKOFF_MS = 30_000L
    private var lastFailureAtMs: Long = 0L

    /** Human-readable reason of the last [ensureToken] failure, for UI diagnostics. */
    @Volatile
    var lastFailureMessage: String? = null
        private set

    /** [force] skips the cached token and the failure backoff (fresh login). */
    suspend fun ensureToken(context: Context, force: Boolean = false): Boolean = mutex.withLock {
        val now = System.currentTimeMillis()
        if (!force && Spotify.accessToken != null && now < expiresAtMs - 60_000L) {
            return@withLock true
        }
        if (!force && now - lastFailureAtMs < FAILURE_BACKOFF_MS) return@withLock false
        val spDc = SpotifySession.spDc(context)
        if (spDc.isBlank()) {
            Log.w(TAG, "No sp_dc cookie set — Spotify data unavailable")
            return@withLock false
        }
        SpotifyAuth.fetchAccessToken(spDc).fold(
            onSuccess = { token ->
                Spotify.accessToken = token.accessToken
                expiresAtMs = token.accessTokenExpirationTimestampMs
                lastFailureAtMs = 0L
                lastFailureMessage = null
                Log.d(TAG, "Spotify token refreshed")
                true
            },
            onFailure = {
                Log.e(TAG, "Failed to fetch Spotify token", it)
                lastFailureAtMs = now
                lastFailureMessage = it.message?.takeIf { m -> m.isNotBlank() }
                    ?: it.javaClass.simpleName
                false
            },
        )
    }

    /**
     * Drops the cached token so the next [ensureToken] mints a fresh one.
     * Called when the sp_dc cookie is replaced or cleared (account switch /
     * logout), and when a request comes back unauthorized. Without this, a
     * revoked token keeps failing every call until it naturally expires
     * (up to an hour), and a NEW cookie keeps serving the OLD account.
     */
    fun invalidate() {
        expiresAtMs = 0L
        Spotify.accessToken = null
        lastFailureAtMs = 0L
    }

    /**
     * True when a failed Spotify call means "the token is dead", not "Spotify
     * said no". The client attaches the HTTP status to
     * [Spotify.SpotifyException.statusCode] and throws on 401 instead of
     * refreshing (see Spotify.kt executeGqlWithRetries).
     */
    fun isUnauthorized(error: Throwable?): Boolean {
        val status = (error as? Spotify.SpotifyException)?.statusCode ?: return false
        return status == 401 || status == 403
    }

    /**
     * Runs a Spotify metadata call, re-minting the token and retrying it ONCE
     * when the first attempt fails with 401/403. Returns the (possibly
     * retried) result, or the original failure when the retry can't run.
     */
    suspend fun <T> withAuthRetry(context: Context, block: suspend () -> kotlin.Result<T>): kotlin.Result<T> {
        val first = block()
        if (first.isSuccess || !isUnauthorized(first.exceptionOrNull())) return first
        Log.d(TAG, "call unauthorized — re-minting token and retrying once")
        invalidate()
        if (!ensureToken(context)) return first
        return block()
    }
}
