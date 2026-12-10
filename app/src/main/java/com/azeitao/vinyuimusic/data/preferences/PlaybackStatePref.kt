package com.azeitao.vinyuimusic.data.preferences

import android.content.Context
import com.azeitao.vinyuimusic.data.entity.SongsModel
import org.json.JSONObject

// Persists the last playing track + position so a fresh app launch can restore
// the session (mini player shows the track, play resumes where it stopped).

private const val PREF = "PlaybackState"
private const val KEY_SONG = "song"
private const val KEY_POSITION = "positionMs"

/** Saves the track (resets the stored position when the track changed). */
fun saveLastPlayback(context: Context, song: SongsModel) {
    if (song.title.isBlank() || song.url.isBlank()) return
    val p = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    val prevId = runCatching { p.getString(KEY_SONG, null)?.let { JSONObject(it).optInt("id", -1) } }
        .getOrNull() ?: -1
    val json = JSONObject().apply {
        put("id", song.id); put("title", song.title); put("album", song.album)
        put("singer", song.singer); put("coverUri", song.coverUri)
        put("url", song.url); put("spotifyTrackId", song.spotifyTrackId)
        put("explicit", song.explicit); put("durationMs", song.durationMs)
    }
    p.edit().apply {
        putString(KEY_SONG, json.toString())
        if (prevId != song.id) putLong(KEY_POSITION, 0L)
    }.apply()
}

// Persiste a FILA inteira (além da faixa atual) para que, ao voltar ao app, o
// player volte com a lista completa — não só com a música que ficou toando.
private const val KEY_QUEUE = "queue"

fun saveQueue(context: Context, songs: List<SongsModel>) {
    if (songs.isEmpty()) return
    val capped = songs.take(500)
    val arr = org.json.JSONArray()
    capped.forEach { s ->
        arr.put(
            JSONObject().apply {
                put("id", s.id); put("title", s.title); put("album", s.album)
                put("singer", s.singer); put("coverUri", s.coverUri); put("url", s.url)
                put("spotifyTrackId", s.spotifyTrackId); put("explicit", s.explicit)
                put("durationMs", s.durationMs); put("trackNumber", s.trackNumber)
                put("year", s.year); put("albumArtist", s.albumArtist)
                put("genre", s.genre); put("isrc", s.isrc)
            },
        )
    }
    context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        .edit().putString(KEY_QUEUE, arr.toString()).apply()
}

fun loadQueue(context: Context): List<SongsModel> {
    val p = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    val raw = p.getString(KEY_QUEUE, null) ?: return emptyList()
    return runCatching {
        val arr = org.json.JSONArray(raw)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val song = SongsModel(
                id = o.optInt("id", -1),
                title = o.optString("title"),
                album = o.optString("album"),
                singer = o.optString("singer"),
                coverUri = o.optString("coverUri"),
                url = o.optString("url"),
                spotifyTrackId = o.optString("spotifyTrackId"),
                explicit = o.optBoolean("explicit", false),
                durationMs = o.optInt("durationMs", 0),
                trackNumber = o.optInt("trackNumber", 0),
                year = o.optString("year"),
                albumArtist = o.optString("albumArtist"),
                genre = o.optString("genre"),
                isrc = o.optString("isrc"),
            )
            if (song.title.isBlank() || song.url.isBlank()) null else song
        }
    }.getOrElse { emptyList() }
}

/** Updates just the position of the stored track (called periodically). */
fun saveLastPosition(context: Context, positionMs: Long) {
    if (positionMs <= 0) return
    context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        .edit().putLong(KEY_POSITION, positionMs).apply()
}

/** The last track and position, or null if nothing was ever played. */
fun loadLastPlayback(context: Context): Pair<SongsModel, Long>? {
    val p = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    val raw = p.getString(KEY_SONG, null) ?: return null
    return runCatching {
        val o = JSONObject(raw)
        val song = SongsModel(
            id = o.optInt("id", -1),
            title = o.optString("title"),
            album = o.optString("album"),
            singer = o.optString("singer"),
            coverUri = o.optString("coverUri"),
            url = o.optString("url"),
            spotifyTrackId = o.optString("spotifyTrackId"),
            explicit = o.optBoolean("explicit", false),
            durationMs = o.optInt("durationMs", 0),
        )
        if (song.title.isBlank() || song.url.isBlank()) null
        else song to p.getLong(KEY_POSITION, 0L)
    }.getOrNull()
}

/** Whether playback is currently playing (saved state). */
fun getIsPlaying(context: Context): Boolean {
    val p = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    return p.getBoolean(KEY_IS_PLAYING, false)
}

/** Saves whether playback is playing. */
fun setIsPlaying(context: Context, isPlaying: Boolean) {
    context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        .edit().putBoolean(KEY_IS_PLAYING, isPlaying).apply()
}

private const val KEY_IS_PLAYING = "isPlaying"
