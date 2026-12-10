package com.azeitao.vinyuimusic.data.download

import android.content.Context
import androidx.work.Data
import androidx.work.ListenableWorker
import androidx.work.ListenableWorker.Result
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.WorkManager
import java.io.File
import java.net.URL

/**
 * [Worker] do WorkManager para download de músicas em background.
 *
 * Sobrevive ao modo Doze/standby do Android 15, então downloads longos (ex: FLAC
 * via Soulseek) não são interrompidos quando o app é minimizado.
 *
 * Parâmetros (via [Data]):
 *   - "song_id":      id da música (String)
 *   - "song_url":     URL do áudio para baixar (String)
 *   - "song_title":   título (String)
 *   - "song_artist":  artista (String)
 *   - "song_album":   álbum (String)
 *   - "song_cover":   URL da capa (String)
 *   - "song_spotify": id do Spotify (String, opcional)
 *   - "song_explicit": se é explicit (Boolean, opcional)
 *   - "song_duration": duração em ms (Int, opcional)
 */
class DownloadWorker(context: Context, params: WorkerParameters) : Worker(context, params) {

    private val songId: String
        get() = inputData.getString("song_id") ?: throw IllegalArgumentException("song_id obrigatório")

    private val songUrl: String
        get() = inputData.getString("song_url") ?: throw IllegalArgumentException("song_url obrigatório")

    private val songTitle: String
        get() = inputData.getString("song_title") ?: ""

    private val songArtist: String
        get() = inputData.getString("song_artist") ?: ""

    private val songAlbum: String
        get() = inputData.getString("song_album") ?: ""

    private val songCover: String
        get() = inputData.getString("song_cover") ?: ""

    private val songSpotifyId: String
        get() = inputData.getString("song_spotify") ?: ""

    private val songExplicit: Boolean
        get() = inputData.getBoolean("song_explicit", false)

    private val songDurationMs: Int
        get() = inputData.getInt("song_duration", 0)

    override fun doWork(): Result {
        return try {
            val filePath = downloadSong(songUrl)
            if (filePath.isNotBlank()) {
                // TODO: Salvar no DownloadPref quando a integração estiver pronta
                Result.success()
            } else {
                Result.failure()
            }
        } catch (e: Exception) {
            Result.failure()
        }
    }

    /** Baixa o áudio da URL para o diretório de cache privado do app. */
    private fun downloadSong(url: String): String {
        val file = File(applicationContext.cacheDir, "download_${songId}_${System.currentTimeMillis()}.tmp")
        val connection = URL(url).openConnection()
        connection.connectTimeout = 30_000
        connection.readTimeout = 60_000

        try {
            val input = connection.inputStream
            val output = java.io.FileOutputStream(file)
            val buffer = ByteArray(8192)
            var read: Int
            while (true) {
                read = input.read(buffer)
                if (read == -1) break
                output.write(buffer, 0, read)
            }
            output.flush()
            output.close()
            input.close()
            (connection as? java.net.HttpURLConnection)?.disconnect()

            val finalFile = File(applicationContext.cacheDir, "download_${songId}.flac")
            if (!file.renameTo(finalFile)) {
                java.nio.file.Files.copy(file.toPath(), finalFile.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                file.delete()
            }
            return finalFile.absolutePath
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }

    companion object {
        const val WORKER_TAG_PREFIX = "download_"
        const val KEY_SONG_ID = "song_id"
        const val KEY_SONG_URL = "song_url"
        const val KEY_SONG_TITLE = "song_title"
        const val KEY_SONG_ARTIST = "song_artist"
        const val KEY_SONG_ALBUM = "song_album"
        const val KEY_SONG_COVER = "song_cover"
        const val KEY_SONG_SPOTIFY = "song_spotify"
        const val KEY_SONG_EXPLICIT = "song_explicit"
        const val KEY_SONG_DURATION = "song_duration"
    }
}

/** Funções auxiliares para enfileirar downloads via WorkManager. */
object DownloadManager {

    private const val WORK_PREFIX = "spotui_download_"

    /**
     * Enfileira um download de música via WorkManager.
     * O download roda em background e sobrevive ao app ser minimizado.
     */
    fun enqueueDownload(
        context: Context,
        songId: String,
        songUrl: String,
        songTitle: String,
        songArtist: String,
        songAlbum: String,
        songCover: String = "",
        songSpotifyId: String = "",
        songExplicit: Boolean = false,
        songDurationMs: Int = 0,
    ): String {
        val workId = "$WORK_PREFIX${System.currentTimeMillis()}"
        val inputData = Data.Builder()
            .putString(DownloadWorker.KEY_SONG_ID, songId)
            .putString(DownloadWorker.KEY_SONG_URL, songUrl)
            .putString(DownloadWorker.KEY_SONG_TITLE, songTitle)
            .putString(DownloadWorker.KEY_SONG_ARTIST, songArtist)
            .putString(DownloadWorker.KEY_SONG_ALBUM, songAlbum)
            .putString(DownloadWorker.KEY_SONG_COVER, songCover)
            .putString(DownloadWorker.KEY_SONG_SPOTIFY, songSpotifyId)
            .putBoolean(DownloadWorker.KEY_SONG_EXPLICIT, songExplicit)
            .putInt(DownloadWorker.KEY_SONG_DURATION, songDurationMs)
            .build()

        val request = androidx.work.OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(inputData)
            .addTag(DownloadWorker.WORKER_TAG_PREFIX + songId)
            .setBackoffCriteria(
                androidx.work.BackoffPolicy.EXPONENTIAL,
                androidx.work.WorkRequest.DEFAULT_BACKOFF_DELAY_MILLIS,
                java.util.concurrent.TimeUnit.MILLISECONDS
            )
            .setConstraints(
                androidx.work.Constraints.Builder()
                    .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
                    .setRequiresBatteryNotLow(false)
                    .build()
            )
            .build()

        WorkManager.getInstance(context)
            .enqueueUniqueWork(workId, androidx.work.ExistingWorkPolicy.KEEP, request)

        return workId
    }

    /** Cancela todos os downloads pendentes de uma música específica. */
    fun cancelDownload(context: Context, songId: String) {
        WorkManager.getInstance(context)
            .cancelAllWorkByTag(DownloadWorker.WORKER_TAG_PREFIX + songId)
    }

    /** Cancela todos os downloads pendentes. */
    fun cancelAllDownloads(context: Context) {
        WorkManager.getInstance(context).cancelAllWork()
    }

    /** Verifica se há um download em andamento para esta música. */
    fun isDownloading(context: Context, songId: String): Boolean {
        val status = WorkManager.getInstance(context)
            .getWorkInfosByTag(DownloadWorker.WORKER_TAG_PREFIX + songId)
            .get()
        return status.any { it.state == androidx.work.WorkInfo.State.RUNNING }
    }
}
