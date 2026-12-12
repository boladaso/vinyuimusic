package com.azeitao.vinyuimusic.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import com.azeitao.vinyuimusic.BuildConfig
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Metadados de um release publicado no site. */
data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val notes: String,
)

/**
 * Atualização pelo site público: o repositório do app é privado, então o
 * GitHub não serve como fonte anônima. O site publica `version.json` com a
 * versão mais nova; o APK é baixado e conferido pelo SHA256 antes de instalar.
 */
object UpdateChecker {
    private const val TAG = "UpdateChecker"
    const val MANIFEST_URL = "https://boladaso.github.io/vinyuimusic/version.json"

    /** Lê o version.json; devolve null quando não há rede, erro ou nada mais novo. */
    fun check(installedCode: Int = BuildConfig.VERSION_CODE): UpdateInfo? = runCatching {
        val conn = (URL(MANIFEST_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", "VinyUiMusic/${BuildConfig.VERSION_NAME}")
        }
        try {
            if (conn.responseCode != 200) return null
            val obj = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val info = UpdateInfo(
                versionCode = obj.optInt("versionCode"),
                versionName = obj.optString("versionName"),
                apkUrl = obj.optString("apkUrl"),
                sha256 = obj.optString("sha256"),
                notes = obj.optString("notes"),
            )
            if (info.versionCode > installedCode && info.apkUrl.isNotBlank()) info else null
        } finally {
            conn.disconnect()
        }
    }.onFailure { Log.w(TAG, "check falhou: ${it.message}") }.getOrNull()

    /** Baixa o APK e confere o SHA256. Devolve o arquivo pronto para instalar. */
    fun download(context: Context, info: UpdateInfo): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val out = File(dir, "vinyui-${info.versionName}.apk")
        if (out.exists() && (info.sha256.isBlank() || sha256(out) == info.sha256)) return out

        val conn = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
        }
        try {
            if (conn.responseCode != 200) error("HTTP ${conn.responseCode}")
            conn.inputStream.use { input -> out.outputStream().use { input.copyTo(it) } }
        } finally {
            conn.disconnect()
        }
        check(info.sha256.isBlank() || sha256(out) == info.sha256) { "SHA256 não confere" }
        return out
    }

    private fun sha256(file: File): String =
        MessageDigest.getInstance("SHA-256")
            .digest(file.readBytes())
            .joinToString("") { "%02x".format(it) }

    /** Abre o instalador do Android (pede "instalar apps desconhecidos" se preciso). */
    fun install(context: Context, apk: File) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(
                    android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
    }
}
