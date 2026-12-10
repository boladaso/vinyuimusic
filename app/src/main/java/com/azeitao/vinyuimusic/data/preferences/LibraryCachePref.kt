package com.azeitao.vinyuimusic.data.preferences

import android.content.Context
import com.azeitao.vinyuimusic.data.entity.ArtistsModel
import com.azeitao.vinyuimusic.data.entity.LibraryEntry
import org.json.JSONArray
import org.json.JSONObject

private const val PREF = "LibraryCache"

// Serializes the read-modify-write of the cache blobs (each write rewrites
// the complete value, so concurrent writers lose an update otherwise).
private val lock = Any()

// Keeps an unparseable blob under "<key>.corrupt" so a later write cannot
// silently destroy it, and lets the app start a clean cache.
private fun <T> readArray(context: Context, key: String, map: (JSONObject) -> T): List<T> {
    val raw = context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(key, null)
        ?: return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        (0 until arr.length()).map { map(arr.getJSONObject(it)) }
    }.getOrElse {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString("$key.corrupt", raw)
            .remove(key)
            .apply()
        emptyList()
    }
}

fun cacheLibraryEntries(context: Context, entries: List<LibraryEntry>) = synchronized(lock) {
    val json = JSONArray().apply {
        entries.forEach { e ->
            put(JSONObject().apply {
                put("spotifyId", e.spotifyId)
                put("name", e.name)
                put("subtitle", e.subtitle)
                put("coverUri", e.coverUri)
                put("isPlaylist", e.isPlaylist)
                put("artists", e.artists)
            })
        }
    }.toString()
    context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        .edit().putString("entries", json).apply()
}

fun getCachedLibraryEntries(context: Context): List<LibraryEntry> = readArray(context, "entries") { o ->
    LibraryEntry(
        spotifyId = o.getString("spotifyId"),
        name = o.getString("name"),
        subtitle = o.getString("subtitle"),
        coverUri = o.getString("coverUri"),
        isPlaylist = o.getBoolean("isPlaylist"),
        artists = o.optString("artists", ""),
    )
}

fun cacheFollowedArtists(context: Context, artists: List<ArtistsModel>) = synchronized(lock) {
    val json = JSONArray().apply {
        artists.forEach { a ->
            put(JSONObject().apply {
                put("name", a.name)
                put("coverUri", a.coverUri)
                put("id", a.id)
            })
        }
    }.toString()
    context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        .edit().putString("followedArtists", json).apply()
}

fun getCachedFollowedArtists(context: Context): List<ArtistsModel> = readArray(context, "followedArtists") { o ->
    ArtistsModel(
        name = o.getString("name"),
        coverUri = o.getString("coverUri"),
        id = o.optString("id", ""),
    )
}
