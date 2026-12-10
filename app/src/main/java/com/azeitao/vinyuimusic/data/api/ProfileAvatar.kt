package com.azeitao.vinyuimusic.data.api

import android.content.Context

import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Foto do perfil da conta, baixada para um arquivo local.
 *
 * O Spotify entrega o avatar pelo GQL, mas a URL costuma apontar para o CDN do
 *Facebook (contas vinculadas) — carregar essa URL direto no Glide falhava sem
 * motivo aparente e deixava um círculo vazio no lugar da foto. Baixando os
 * bytes aqui (com o stack HTTP do próprio app) e mostrando o arquivo local, o
 * carregamento fica sob controle: se o download falhar, quem chama recebe null
 * e mostra a inicial do nome no lugar da imagem quebrada.
 */
object ProfileAvatar {

    private const val FILE_NAME = "profile_avatar.img"

    /** Caminho local da foto, ou null quando não há foto / o download falhou. */
    suspend fun localPath(context: Context, remoteUrl: String?): String? {
        if (remoteUrl.isNullOrBlank()) return null
        if (!remoteUrl.startsWith("http")) return remoteUrl
        return withContext(Dispatchers.IO) {
            runCatching {
                val conn = (URL(remoteUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 8000
                    requestMethod = "GET"
                    instanceFollowRedirects = true
                }
                val bytes = conn.inputStream.use { it.readBytes() }
                conn.disconnect()
                if (bytes.size < 64 || bytes.size > 4 * 1024 * 1024) error("avatar inválido")
                val file = File(context.cacheDir, FILE_NAME)
                file.writeBytes(bytes)
                file.absolutePath
            }.getOrNull()
        }
    }

    /** Apaga a foto salva (logout / troca de conta). */
    fun clear(context: Context) {
        runCatching { File(context.cacheDir, FILE_NAME).delete() }
    }
}