package com.azeitao.vinyuimusic.data.local

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Capa de álbum via iTunes Search (pública, sem key), usada como fallback
 * quando a faixa local não tem arte embutida nem match no Spotify.
 *
 * Os bytes da imagem ficam no cache de disco do Glide automaticamente
 * (nenhuma configuração especial é necessária), então a lista não repete
 * download a cada rolagem.
 */
object ItunesArt {

    /** "title|artist" -> resolved artwork URL ("" = not found). */
    private val memCache = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val inflight = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /**
     * Arquivos locais vêm com títulos sujos: "(Official Music Video)",
     * "Best of 2024", emojis, "_", "feat.". Sem limpar isso, o termo enviado ao
     * iTunes não casa com nada (resultCount=0) e a capa nunca aparece.
     */
    private fun clean(input: String): String {
        if (input.isBlank()) return ""
        var s = input
        // Colchetes/parênteses com conteúdo de vídeo/letra/versão.
        s = s.replace(
            Regex("\\((?:official|lyrics?|audio|video|visualizer|hd|hq|explicit|clean|live|remix|radio edit|mv)[^)]*\\)", RegexOption.IGNORE_CASE),
            " ",
        )
        s = s.replace(Regex("\\[[^]]*]"), " ")
        // "Best of 2024", "Top 50", "Mix 2025" etc.
        s = s.replace(Regex("\\b(best of|top \\d+|hits|mix)\\b", RegexOption.IGNORE_CASE), " ")
        // Emojis / símbolos decorativos.
        s = s.replace(Regex("[\\p{So}\\p{Sk}\\p{Cn}]"), " ")
        // "feat./ft./com" costuma virar sujeira, mas ajuda a manter o nome base.
        s = s.replace(Regex("\\b(feat\\.?|ft\\.?|com)\\b", RegexOption.IGNORE_CASE), " ")
        // Canal no nome: "Artista - Titulo" (o artista real vem à frente).
        if (s.contains(" - ")) s = s.substringAfterLast(" - ")
        s = s.replace(Regex("[_]"), " ")
        s = s.replace(Regex("\\s+"), " ").trim()
        return s
    }

    /** Returns "" when nothing usable is found. Never throws. */
    suspend fun artworkUrl(rawTitle: String, rawArtist: String): String =
        withContext(Dispatchers.IO) {
            val title = clean(rawTitle)
            val artist = clean(rawArtist)
            if (title.isBlank()) return@withContext ""

            val key = "${title.lowercase()}|${artist.lowercase()}"
            memCache[key]?.let { return@withContext it }
            // Uma tentativa por faixa por processo: faixa morta não é
            // martelada cada vez que a linha volta à tela.
            if (!inflight.add(key)) return@withContext ""

            val result = runCatching {
                // Termos em ordem de especificidade: o primeiro que casar ganha.
                val terms = listOfNotNull(
                    "$title $artist".takeIf { artist.isNotBlank() },
                    title,
                    title.takeIf { artist.isNotBlank() }?.let { "$it $artist" },
                ).distinct()

                val titleWords = title.lowercase().split(' ').filter { it.length > 2 }
                val artistHint = artist.substringBefore(",").trim().lowercase()

                for (term in terms) {
                    val hits = search(term) ?: continue
                    if (hits.isEmpty()) continue
                    val best = hits.firstOrNull { r ->
                        val tn = r.optString("trackName")
                        val cn = r.optString("collectionName")
                        val an = r.optString("artistName")
                        (titleWords.isNotEmpty() && titleWords.all { tn.contains(it, true) || cn.contains(it, true) }) ||
                            (artistHint.isNotBlank() && an.contains(artistHint, true)) ||
                            tn.contains(tn, true) && tn.isNotBlank() && title.contains(tn, true)
                    } ?: hits[0]
                    val art = best.optString("artworkUrl100")
                        .takeIf { it.isNotBlank() }
                        ?.replace("100x100", "600x600")
                    if (!art.isNullOrBlank()) return@runCatching art
                }
                ""
            }.getOrNull().orEmpty()

            if (result.isNotBlank()) memCache[key] = result
            inflight.remove(key)
            result
        }

    private fun search(term: String): List<JSONObject>? = runCatching {
        val q = URLEncoder.encode(term.take(160), "UTF-8")
        val conn = (URL("https://itunes.apple.com/search?term=$q&entity=song&limit=5")
            .openConnection() as HttpURLConnection).apply {
            connectTimeout = 4000
            readTimeout = 4000
            requestMethod = "GET"
        }
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()
        val arr = JSONObject(body).optJSONArray("results")
        (0 until (arr?.length() ?: 0)).mapNotNull { arr?.optJSONObject(it) }
    }.getOrNull()

    /** Clears the in-memory memo (the disk cache belongs to the image loader). */
    fun clearMemory() = memCache.clear()
}