package com.azeitao.vinyuimusic.data.preferences

import android.content.Context
import com.azeitao.vinyuimusic.data.entity.HomeFeedModel
import com.azeitao.vinyuimusic.data.entity.HomeItem
import com.azeitao.vinyuimusic.data.entity.HomeSection
import org.json.JSONArray
import org.json.JSONObject

/**
 * Cache em DISCO do feed da Home (o que o app já guardava era só em memória do
 * processo — morria ao fechar o app e a Home não abria offline).
 *
 * Guarda o último feed que veio da REDE com o timestamp, para:
 *   - abrir a Home instantaneamente (mesmo offline), mostrando o feed antigo;
 *   - mostrar "Atualizado às HH:mm" e o aviso "sem conexão" quando for o caso.
 */
object HomeFeedCache {

    private const val PREF = "HomeFeedCache"
    private const val KEY_FEED = "feed"
    private const val KEY_TS = "updatedAt"

    fun save(context: Context, feed: HomeFeedModel, at: Long = System.currentTimeMillis()) {
        if (feed.sections.isEmpty()) return
        runCatching {
            val root = JSONObject()
            root.put("greeting", feed.greeting)
            val sections = JSONArray()
            feed.sections.forEach { section ->
                val items = JSONArray()
                section.items.forEach { item ->
                    val o = JSONObject()
                    when (item) {
                        is HomeItem.Album -> {
                            o.put("type", "album")
                            o.put("name", item.name)
                            o.put("image", item.imageUrl)
                            o.put("subtitle", item.subtitle)
                            o.put("artists", item.artists)
                        }
                        is HomeItem.Artist -> {
                            o.put("type", "artist")
                            o.put("name", item.name)
                            o.put("image", item.imageUrl)
                            o.put("id", item.id)
                        }
                        is HomeItem.Playlist -> {
                            o.put("type", "playlist")
                            o.put("name", item.name)
                            o.put("image", item.imageUrl)
                            o.put("subtitle", item.subtitle)
                            o.put("id", item.id)
                        }
                    }
                    items.put(o)
                }
                val s = JSONObject()
                s.put("title", section.title)
                s.put("items", items)
                sections.put(s)
            }
            root.put("sections", sections)
            context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_FEED, root.toString())
                .putLong(KEY_TS, at)
                .apply()
        }
    }

    /** null quando nunca houve um feed válido guardado. */
    fun load(context: Context): HomeFeedModel? = runCatching {
        val raw = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(KEY_FEED, null) ?: return null
        val root = JSONObject(raw)
        val sections = root.optJSONArray("sections") ?: return null
        val out = ArrayList<HomeSection>()
        for (i in 0 until sections.length()) {
            val s = sections.optJSONObject(i) ?: continue
            val itemsJson = s.optJSONArray("items") ?: continue
            val items = ArrayList<HomeItem>()
            for (j in 0 until itemsJson.length()) {
                val o = itemsJson.optJSONObject(j) ?: continue
                val name = o.optString("name")
                if (name.isBlank()) continue
                val image = o.optString("image")
                when (o.optString("type")) {
                    "album" -> items.add(
                        HomeItem.Album(name, image, o.optString("subtitle"), o.optString("artists")),
                    )
                    "artist" -> items.add(HomeItem.Artist(name, image, o.optString("id")))
                    "playlist" -> items.add(
                        HomeItem.Playlist(name, image, o.optString("subtitle"), o.optString("id")),
                    )
                }
            }
            if (items.isNotEmpty()) out.add(HomeSection(s.optString("title"), items))
        }
        if (out.isEmpty()) null else HomeFeedModel(root.optString("greeting"), out)
    }.getOrNull()

    /** Quando o feed guardado veio da rede (0 = nada guardado). */
    fun timestamp(context: Context): Long =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getLong(KEY_TS, 0L)
}