package com.shunnoscan.app

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Local crash recorder. Nothing leaves the device unless the user taps Share on the report dialog.
 * The report is offered on every launch until the user shares or dismisses it.
 *
 * Java and Kotlin crashes: the default uncaught exception handler writes the stack trace to
 * filesDir/last_crash.txt, then hands over to the platform handler (the process still stops).
 * Native crashes, ANRs and low memory kills cannot run Java code; on Android 11 and later they are
 * read back from ActivityManager.getHistoricalProcessExitReasons on the next launch.
 */
object CrashLog {

    private const val FILE = "last_crash.txt"
    private const val PREFS = "crashlog"
    private const val KEY_SEEN = "seen_exit_ms"

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val sw = StringWriter()
                PrintWriter(sw).use { pw ->
                    pw.println(header(app))
                    pw.println("Thread: ${thread.name}")
                    error.printStackTrace(pw)
                }
                File(app.filesDir, FILE).writeText(sw.toString())
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /**
     * The report of the last abnormal exit, or null. It stays available until [clear] is called
     * (the user shared or dismissed it), so a second crash before then cannot hide it.
     */
    fun pending(context: Context): String? {
        val file = File(context.filesDir, FILE)
        // A new system recorded exit (native crash, ANR, low memory kill) is saved to the same file,
        // unless a Java crash report is already waiting: that one has the more useful stack trace.
        lastAbnormalExit(context)?.let { report -> if (!file.isFile) runCatching { file.writeText(report) } }
        return if (file.isFile) runCatching { file.readText() }.getOrNull() else null
    }

    fun clear(context: Context) {
        File(context.filesDir, FILE).delete()
    }

    private fun lastAbnormalExit(context: Context): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val am = context.getSystemService(ActivityManager::class.java) ?: return null
        val info = runCatching { am.getHistoricalProcessExitReasons(context.packageName, 0, 1).firstOrNull() }
            .getOrNull() ?: return null
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (info.timestamp <= prefs.getLong(KEY_SEEN, 0L)) return null
        prefs.edit().putLong(KEY_SEEN, info.timestamp).apply()
        val reason = when (info.reason) {
            ApplicationExitInfo.REASON_CRASH -> "Java crash"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "Native crash"
            ApplicationExitInfo.REASON_ANR -> "Not responding (ANR)"
            ApplicationExitInfo.REASON_LOW_MEMORY -> "Killed: low memory"
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "Killed: excessive resource use"
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "Initialization failure"
            else -> return null
        }
        return buildString {
            appendLine(header(context))
            appendLine("Exit: $reason")
            appendLine("At: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(info.timestamp))}")
            appendLine("Importance: ${info.importance}, PSS: ${info.pss} kB, RSS: ${info.rss} kB")
            info.description?.let { appendLine("Description: $it") }
            if (info.reason == ApplicationExitInfo.REASON_ANR) {
                // ANR traces are plain text; native tombstones are binary and are left out.
                runCatching {
                    info.traceInputStream?.bufferedReader()?.use { r -> appendLine(r.readText().take(20_000)) }
                }
            }
        }
    }

    /** Report text for a handled error: device header, context line and full stack trace. */
    fun describe(context: Context, what: String, error: Throwable): String {
        val sw = StringWriter()
        PrintWriter(sw).use { pw ->
            pw.println(header(context))
            pw.println(what)
            error.printStackTrace(pw)
        }
        return sw.toString()
    }

    private fun header(context: Context): String {
        val version = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull()
        return "Shunno Scan $version | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) | " +
            "${Build.MANUFACTURER} ${Build.MODEL} | ABI ${Build.SUPPORTED_ABIS.joinToString()}"
    }
}
