package com.azeitao.vinyuimusic.data.api

import android.content.Context
import android.util.Log
import com.metrolist.spotify.Spotify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Fire-and-forget mirroring of local library actions to the user's REAL Spotify
 * account (web-player token): liking a song, saving an album or following an
 * artist here shows up in Spotify itself. Failures are logged, never surfaced —
 * the local action already succeeded.
 */
object SpotifySync {

    private const val TAG = "SpotifySync"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Callbacks are usually invoked from UI code; deliver them on the main
    // dispatcher so a direct UI touch can't hit
    // CalledFromWrongThreadException.
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private fun postDone(ok: Boolean, onDone: (Boolean) -> Unit) {
        mainScope.launch { onDone(ok) }
    }

    fun setTrackSaved(context: Context, trackId: String, saved: Boolean) =
        setSaved(context, trackId, "spotify:track:$trackId", saved)

    fun setAlbumSaved(context: Context, albumId: String, saved: Boolean) =
        setSaved(context, albumId, "spotify:album:$albumId", saved)

    fun setArtistFollowed(context: Context, artistId: String, followed: Boolean) =
        setSaved(context, artistId, "spotify:artist:$artistId", followed)

    private fun setSaved(context: Context, id: String, uri: String, saved: Boolean) {
        if (id.isBlank()) return
        val app = context.applicationContext
        scope.launch {
            if (!SpotifyTokenProvider.ensureToken(app)) {
                Log.w(TAG, "no token — skipped syncing $uri saved=$saved")
                return@launch
            }
            val result = SpotifyTokenProvider.withAuthRetry(app) {
                if (saved) Spotify.addToLibrary(listOf(uri))
                else Spotify.removeFromLibrary(listOf(uri))
            }
            result.fold(
                onSuccess = { Log.d(TAG, "synced $uri saved=$saved") },
                onFailure = { Log.w(TAG, "failed syncing $uri saved=$saved", it) },
            )
        }
    }

    /** Adds a track to one of the user's playlists on Spotify itself. */
    fun addTrackToPlaylist(context: Context, playlistId: String, trackId: String, onDone: (Boolean) -> Unit = {}) {
        if (playlistId.isBlank() || trackId.isBlank()) { postDone(false, onDone); return }
        val app = context.applicationContext
        scope.launch {
            val ok = SpotifyTokenProvider.ensureToken(app) &&
                SpotifyTokenProvider.withAuthRetry(app) {
                    Spotify.addTracksToPlaylist(playlistId, listOf("spotify:track:$trackId"))
                }.isSuccess
            if (ok) cachedMembership(playlistId)?.add(trackId)
            if (!ok) Log.w(TAG, "failed adding track $trackId to playlist $playlistId")
            postDone(ok, onDone)
        }
    }

    /** Removes every occurrence of a track from one of the user's playlists on
     *  Spotify itself (resolves the playlist-scoped item uids first). */
    fun removeTrackFromPlaylist(context: Context, playlistId: String, trackId: String, onDone: (Boolean) -> Unit = {}) {
        if (playlistId.isBlank() || trackId.isBlank()) { postDone(false, onDone); return }
        val app = context.applicationContext
        scope.launch {
            if (!SpotifyTokenProvider.ensureToken(app)) { postDone(false, onDone); return@launch }
            val uri = "spotify:track:$trackId"
            val refs = allPlaylistTracks(playlistId)
                .filter { it.track?.id == trackId || it.track?.uri == uri }
                .mapNotNull { pt -> pt.uid?.let { Spotify.PlaylistItemRef(uri = uri, uid = it) } }
            val ok = refs.isNotEmpty() &&
                SpotifyTokenProvider.withAuthRetry(app) {
                    Spotify.removeTracksFromPlaylist(playlistId, refs)
                }.isSuccess
            if (ok) cachedMembership(playlistId)?.remove(trackId)
            if (!ok) Log.w(TAG, "failed removing track $trackId from playlist $playlistId")
            postDone(ok, onDone)
        }
    }

    /** Creates a new playlist on Spotify and adds the track to it. */
    fun createPlaylistWithTrack(context: Context, name: String, trackId: String, onDone: (Boolean) -> Unit = {}) {
        if (name.isBlank()) { postDone(false, onDone); return }
        val app = context.applicationContext
        scope.launch {
            if (!SpotifyTokenProvider.ensureToken(app)) { postDone(false, onDone); return@launch }
            val playlist = SpotifyTokenProvider.withAuthRetry(app) { Spotify.createPlaylist(name) }.getOrNull()
            if (playlist == null || playlist.id.isBlank()) {
                Log.w(TAG, "createPlaylist '$name' failed"); postDone(false, onDone); return@launch
            }
            val ok = trackId.isBlank() ||
                SpotifyTokenProvider.withAuthRetry(app) {
                    Spotify.addTracksToPlaylist(playlist.id, listOf("spotify:track:$trackId"))
                }.isSuccess
            if (ok && trackId.isNotBlank()) {
                cacheMembership(
                    playlist.id,
                    java.util.concurrent.ConcurrentHashMap.newKeySet<String>().apply { add(trackId) },
                )
            }
            postDone(ok, onDone)
        }
    }

    // Every page: a track past the first 100 must still be found and removable.
    private suspend fun allPlaylistTracks(playlistId: String) =
        fetchAllPages { offset -> Spotify.playlistTracks(playlistId, limit = 100, offset = offset) }

    // ── Playlist membership (which playlists contain a track) ──
    // Cached per playlist for the app session so the "Saved in" sheet can show
    // check marks without re-fetching on every open. Bounded LRU (accessOrder,
    // synchronized map access): unbounded, it grew with every playlist opened
    // in the session and kept every track id of each.
    private const val MEMBERSHIP_CACHE_MAX = 50
    private val membershipCache = object : LinkedHashMap<String, MutableSet<String>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MutableSet<String>>?): Boolean =
            size > MEMBERSHIP_CACHE_MAX
    }

    private fun cachedMembership(playlistId: String): MutableSet<String>? = synchronized(membershipCache) {
        membershipCache[playlistId]
    }

    private fun cacheMembership(playlistId: String, set: MutableSet<String>) = synchronized(membershipCache) {
        membershipCache[playlistId] = set
    }

    /** Track ids contained in [playlistId] (first call fetches, then cached). */
    suspend fun playlistTrackIds(context: Context, playlistId: String): Set<String> {
        cachedMembership(playlistId)?.let { return it }
        if (!SpotifyTokenProvider.ensureToken(context.applicationContext)) return emptySet()
        val ids = allPlaylistTracks(playlistId)
            .mapNotNull { it.track?.id?.ifBlank { null } }
            .toMutableSet()
        val set = ConcurrentHashMap.newKeySet<String>().apply { addAll(ids) }
        cacheMembership(playlistId, set)
        return set
    }
}
