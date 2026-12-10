package com.azeitao.vinyuimusic.data.api

import android.content.Context

/**
 * Stores the logged-in Spotify `sp_dc` cookie used to mint web access tokens.
 *
 * Set it once (e.g. from a settings screen) with [setSpDc]. To get yours: log in
 * at open.spotify.com, open devtools → Application → Cookies → copy `sp_dc`.
 */
object SpotifySession {
    private const val PREFS = "spotify_session"
    private const val KEY_SP_DC = "sp_dc"

    // Optional compile-time default so the app has data on first launch.
    // Leave blank to require runtime configuration.
    private const val DEFAULT_SP_DC = ""

    fun spDc(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getString(KEY_SP_DC, null)?.takeIf { it.isNotBlank() } ?: DEFAULT_SP_DC
    }

    /**
     * Sets (or clears, with a blank [value]) the logged-in cookie and drops
     * every process cache that belonged to the previous account: the minted
     * token, the Home feeds and the profile header. Without this, a NEW cookie
     * keeps serving the OLD account's data until the cached token naturally
     * expires (~1h). The UI logout flows call this with a blank value — make
     * ANY other cookie write path go through here too.
     */
    fun setSpDc(context: Context, value: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SP_DC, value.trim())
            // Credential: apply() is async and can lose the write if the process
            // dies right after the user pastes the cookie — commit() is durable.
            .commit()
        Api.HomeCache.clear()
        ProfileCache.invalidate()
        SpotifyTokenProvider.invalidate()
    }
}
