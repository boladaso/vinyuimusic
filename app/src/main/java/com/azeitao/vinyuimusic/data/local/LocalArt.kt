package com.azeitao.vinyuimusic.data.local

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import com.azeitao.vinyuimusic.data.preferences.getLocalTracks
import com.azeitao.vinyuimusic.data.preferences.updateLocalTrack
import java.io.File

/**
 * Capas das músicas locais.
 *
 * A arte embutida era salva em `cacheDir`, que o Android apaga quando quer
 * espaço: a biblioteca continuava apontando para arquivos que não existiam
 * mais e nenhuma capa aparecia. Agora fica em `filesDir` (persistente) e, se o
 * arquivo sumiu mesmo assim, é reextraída do áudio.
 */
object LocalArt {
    private const val TAG = "LocalArt"

    /** Diretório persistente das capas extraídas. */
    fun dir(context: Context): File = File(context.filesDir, "localart").apply { mkdirs() }

    private fun exists(coverUri: String): Boolean {
        if (!coverUri.startsWith("file://")) return false
        val f = File(Uri.parse(coverUri).path ?: return false)
        return f.exists() && f.length() > 0
    }

    /**
     * Devolve uma capa válida para a faixa: a existente, uma reextraída do
     * áudio, ou "" (a UI então tenta o iTunes). Atualiza a biblioteca.
     */
    fun ensure(context: Context, uri: String, coverUri: String): String {
        if (exists(coverUri)) return coverUri
        val saved = extractAndSave(context, uri).orEmpty()
        // "" limpa o caminho morto para a UI não tentar carregá-lo de novo.
        updateLocalTrack(context, uri, coverUri = saved)
        return saved
    }

    /** Conserta de uma vez as capas que sumiram do disco (chamar em background). */
    fun repairMissing(context: Context) {
        getLocalTracks(context).forEach { t ->
            if (t.coverUri.isNotBlank() && exists(t.coverUri)) return@forEach
            runCatching { ensure(context, t.uri, t.coverUri) }
                .onFailure { Log.w(TAG, "falha ao reparar ${t.title}: ${it.message}") }
        }
    }

    private fun extractAndSave(context: Context, uri: String): String? {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(context, Uri.parse(uri))
            val art = mmr.embeddedPicture ?: return null
            val f = File(dir(context), "${uri.hashCode().toString(36)}-${art.size}.jpg")
            f.writeBytes(art)
            Uri.fromFile(f).toString()
        } catch (e: Exception) {
            Log.w(TAG, "sem capa para $uri: ${e.message}")
            null
        } finally {
            runCatching { mmr.release() }
        }
    }
}
