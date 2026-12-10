package com.azeitao.vinyuimusic.data.preferences

import android.content.Context
import com.azeitao.vinyuimusic.data.entity.SongsModel
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persistent store for user-imported local audio files (folder / individual
 * songs). Each track is kept as its content URI plus the metadata read at import
 * time, and is surfaced as a [SongsModel] whose `url` is the URI itself — so it
 * plays through the normal player/queue like any other track.
 */
private const val PREF = "LocalLibrary"
private const val KEY = "tracks"

// Serializes the get-mutate-write of the whole track list: concurrent
// imports/removals would otherwise lose one another's update (last writer
// wins), since each writes the complete list.
private val lock = Any()

// Keeps an unparseable blob under "<key>.corrupt" so a later write cannot
// silently destroy it, and lets the app start a clean list.
private fun quarantineCorrupt(context: Context, raw: String) {
    context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        .edit()
        .putString("$KEY.corrupt", raw)
        .remove(KEY)
        .apply()
}

data class LocalTrack(
    val id: Int,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Int,
    val coverUri: String,
    val year: String = "",
    val trackNumber: Int = 0,
    val albumArtist: String = "",
    val genre: String = "",
    val isrc: String = "",
)

/** Stable, non-negative id for a local file, matching the app's id convention. */
fun localTrackId(uri: String): Int = "local:$uri".hashCode() and 0x7fffffff

private fun prefs(context: Context) =
    context.getSharedPreferences(PREF, Context.MODE_PRIVATE)

private fun LocalTrack.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("uri", uri)
    put("title", title)
    put("artist", artist)
    put("album", album)
    put("durationMs", durationMs)
    put("coverUri", coverUri)
    put("year", year)
    put("trackNumber", trackNumber)
    put("albumArtist", albumArtist)
    put("genre", genre)
    put("isrc", isrc)
}

private fun parse(obj: JSONObject): LocalTrack? = runCatching {
    val uri = obj.optString("uri")
    if (uri.isBlank()) return@runCatching null
    LocalTrack(
        id = obj.optInt("id", localTrackId(uri)),
        uri = uri,
        title = obj.optString("title"),
        artist = obj.optString("artist"),
        album = obj.optString("album"),
        durationMs = obj.optInt("durationMs"),
        coverUri = obj.optString("coverUri"),
        year = obj.optString("year"),
        trackNumber = obj.optInt("trackNumber", 0),
        albumArtist = obj.optString("albumArtist"),
        genre = obj.optString("genre"),
        isrc = obj.optString("isrc"),
    )
}.getOrNull()

fun getLocalTracks(context: Context): List<LocalTrack> {
    val raw = prefs(context).getString(KEY, null) ?: return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { parse(arr.getJSONObject(it)) }
    }.getOrElse {
        quarantineCorrupt(context, raw)
        emptyList()
    }
}

/** Add tracks, de-duplicating by URI (keeps insertion order, new ones appended). */
fun addLocalTracks(context: Context, tracks: List<LocalTrack>) = synchronized(lock) {
    if (tracks.isEmpty()) return@synchronized
    val existing = getLocalTracks(context)
    val seen = existing.mapTo(HashSet()) { it.uri }
    val merged = existing + tracks.filter { seen.add(it.uri) }
    save(context, merged)
}

fun removeLocalTrack(context: Context, uri: String) = synchronized(lock) {
    save(context, getLocalTracks(context).filterNot { it.uri == uri })
}

/**
 * Atualiza os metadados de uma faixa local já catalogada (usado pelo editor de
 * tags depois de salvar). Parâmetros null = manter o valor atual.
 */
fun updateLocalTrack(
    context: Context,
    uri: String,
    title: String? = null,
    artist: String? = null,
    album: String? = null,
    coverUri: String? = null,
    year: String? = null,
    trackNumber: Int? = null,
    albumArtist: String? = null,
    genre: String? = null,
    isrc: String? = null,
) = synchronized(lock) {
    val tracks = getLocalTracks(context).toMutableList()
    val idx = tracks.indexOfFirst { it.uri == uri }
    if (idx < 0) return@synchronized
    val t = tracks[idx]
    tracks[idx] = t.copy(
        title = title ?: t.title,
        artist = artist ?: t.artist,
        album = album ?: t.album,
        coverUri = coverUri ?: t.coverUri,
        year = year ?: t.year,
        trackNumber = trackNumber ?: t.trackNumber,
        albumArtist = albumArtist ?: t.albumArtist,
        genre = genre ?: t.genre,
        isrc = isrc ?: t.isrc,
    )
    save(context, tracks)
}

fun clearLocalTracks(context: Context) = synchronized(lock) {
    prefs(context).edit().remove(KEY).apply()
}

private fun save(context: Context, tracks: List<LocalTrack>) {
    val arr = JSONArray()
    tracks.forEach { arr.put(it.toJson()) }
    prefs(context).edit().putString(KEY, arr.toString()).apply()
}

fun LocalTrack.toSong(): SongsModel = SongsModel(
    id = id,
    title = title.ifBlank { "Unknown title" },
    album = album,
    singer = artist.ifBlank { "Unknown artist" },
    coverUri = coverUri,
    url = uri,
    trackNumber = trackNumber,
    year = year,
    albumArtist = albumArtist,
    genre = genre,
    isrc = isrc,
    spotifyTrackId = "",
    explicit = false,
    durationMs = durationMs,
)

fun getLocalSongs(context: Context): List<SongsModel> =
    getLocalTracks(context).map { it.toSong() }
