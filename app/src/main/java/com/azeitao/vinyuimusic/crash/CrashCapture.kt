package com.azeitao.vinyuimusic.crash

import android.content.Context
import android.os.Build
import android.os.Process as AndroidProcess
import android.util.Log
import com.azeitao.vinyuimusic.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * In-app crash capture (no logcat needed — it is often unreachable on user devices).
 *
 * A global [Thread.setDefaultUncaughtExceptionHandler] writes the full stack trace,
 * device/app context and the app's own recent logcat lines to
 * `getExternalFilesDir(null)/crash-reports/crash-<timestamp>.txt`, then chains to the
 * previous handler so Android still records/terminates the process normally.
 *
 * On the next launch [MainActivity] shows the newest pending report in a dialog
 * (copy + dismiss), and the files stay on disk for manual collection.
 */
object CrashCapture {
    private const val TAG = "CrashCapture"
    private const val DIR_NAME = "crash-reports"
    private const val MAX_REPORTS = 10

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { writeReport(app, thread, throwable) }
                .onFailure { Log.e(TAG, "failed to write crash report", it) }
            // Keep the system behaviour (FATAL EXCEPTION log + process death).
            previous?.uncaughtException(thread, throwable)
                ?: run {
                    AndroidProcess.killProcess(AndroidProcess.myPid())
                    kotlin.system.exitProcess(10)
                }
        }
    }

    private fun writeReport(context: Context, thread: Thread, throwable: Throwable) {
        val dir = crashDir(context) ?: return
        dir.mkdirs()
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
        val file = File(dir, "crash-$stamp.txt")

        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))

        val runtime = Runtime.getRuntime()
        val freeMb = (runtime.maxMemory() - runtime.totalMemory() + runtime.freeMemory()) / 1048576L

        val report = buildString {
            appendLine("=== Spotui crash report ===")
            appendLine("time: $stamp")
            appendLine("app: ${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE}, debug=${BuildConfig.DEBUG})")
            appendLine("device: ${Build.MANUFACTURER} ${Build.MODEL} / ${Build.DEVICE} / ${Build.PRODUCT}")
            appendLine("android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("thread: ${thread.name} (id=${thread.id})")
            appendLine("heap: ${freeMb}MB free of ${runtime.maxMemory() / 1048576L}MB")
            appendLine()
            appendLine("--- recent app logcat ---")
            appendLine(recentLogcat())
            appendLine()
            appendLine("--- stack trace ---")
            append(sw)
        }
        file.writeText(report)
        Log.i(TAG, "crash report written: ${file.absolutePath}")

        // Keep only the newest MAX_REPORTS.
        dir.listFiles { f -> f.name.startsWith("crash-") && f.name.endsWith(".txt") }
            ?.sortedBy { it.name }
            ?.let { files ->
                if (files.size > MAX_REPORTS) files.take(files.size - MAX_REPORTS).forEach { it.delete() }
            }
    }

    /**
     * The app's own recent logcat lines (an app can only read its own entries,
     * which is exactly the signal we want: SpotifyREST/SpotifyCanvas/Timber logs
     * emitted right before the crash). Best effort: returns a note when blocked.
     */
    private fun recentLogcat(): String = runCatching {
        val pid = AndroidProcess.myPid()
        val process = ProcessBuilder("logcat", "-d", "-t", "300", "--pid=$pid")
            .redirectErrorStream(true)
            .start()
        val text = process.inputStream.bufferedReader().use { it.readText() }
        process.waitFor()
        text.lines().filter { line ->
            line.contains("spotui", ignoreCase = true) ||
                line.contains("SpotifyREST", ignoreCase = true) ||
                line.contains("SpotifyCanvas", ignoreCase = true) ||
                line.contains("ExoPlayer", ignoreCase = true) ||
                line.contains("SongPlayer", ignoreCase = true)
        }.takeLast(120).joinToString("\n").ifBlank { "(no matching app log lines)" }
    }.getOrElse { "(logcat unavailable: ${it.javaClass.simpleName}: ${it.message})" }

    /** Files on disk the app can show/collect; newest first. */
    fun pendingReports(context: Context): List<File> {
        val dir = crashDir(context) ?: return emptyList()
        return (dir.listFiles { f -> f.name.startsWith("crash-") && f.name.endsWith(".txt") }
            ?: emptyArray())
            .sortedByDescending { it.name }
    }

    fun reportDirName(): String = DIR_NAME

    fun deleteReport(file: File): Boolean = file.delete()

    private fun crashDir(context: Context): File? =
        // External files dir so the report is also collectable over the device storage
        // (/storage/emulated/0/Android/data/<pkg>/files); falls back to internal.
        context.getExternalFilesDir(null)?.let { File(it, DIR_NAME) }
            ?: File(context.filesDir, DIR_NAME)
}