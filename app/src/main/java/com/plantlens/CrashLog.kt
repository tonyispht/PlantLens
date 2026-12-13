package com.plantlens

import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.app.ApplicationExitInfo
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import java.io.File

/*
 * Keeps the reason for the last crash on the phone and shows it at the next start, so it can be
 * copied and sent to whoever is fixing the app. Nothing is sent anywhere by itself.
 */
object CrashLog {
    private const val FILE = "crash.txt"
    private const val SEEN = "exit_seen"
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        installed = true
        val file = File(context.applicationContext.filesDir, FILE)
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { file.writeText("thread ${thread.name}\n" + Log.getStackTraceString(error).take(6000)) }
            before?.uncaughtException(thread, error)
        }
    }

    /** What Android itself recorded about ways the app died that never reach Java code. */
    private fun systemReason(context: Context): String? {
        if (Build.VERSION.SDK_INT < 30) return null
        val exits = context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 8)
        val prefs = context.getSharedPreferences("crash", Context.MODE_PRIVATE)
        val seen = prefs.getLong(SEEN, 0L)
        exits.firstOrNull()?.let { prefs.edit().putLong(SEEN, it.timestamp).apply() }
        val bad = setOf(ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE,
            ApplicationExitInfo.REASON_LOW_MEMORY, ApplicationExitInfo.REASON_ANR,
            ApplicationExitInfo.REASON_SIGNALED, ApplicationExitInfo.REASON_INITIALIZATION_FAILURE)
        // Android also ends apps in the background to free memory; only deaths while in use are worth reporting.
        val exit = exits.firstOrNull {
            it.timestamp > seen && it.reason in bad && it.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
        } ?: return null
        return "Android exit reason ${exit.reason}, status ${exit.status}, memory ${exit.pss / 1024} MB\n${exit.description ?: ""}"
    }

    /** The report about the last crash, once. Null when the app closed normally. */
    fun take(context: Context): String? {
        val file = File(context.filesDir, FILE)
        val java = if (file.exists()) file.readText().also { file.delete() } else null
        val system = runCatching { systemReason(context) }.getOrNull()
        if (java == null && system == null) return null
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
        return listOfNotNull("PlantLens $version · Android ${Build.VERSION.RELEASE} · ${Build.MANUFACTURER} ${Build.MODEL}", system, java)
            .joinToString("\n\n")
    }

    fun show(activity: Activity) {
        val report = take(activity) ?: return
        AlertDialog.Builder(activity)
            .setTitle("PlantLens closed unexpectedly")
            .setMessage(report)
            .setPositiveButton("Copy") { _, _ ->
                activity.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("PlantLens crash", report))
            }
            .setNeutralButton("Share") { _, _ ->
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report)
                activity.startActivity(Intent.createChooser(send, "Send the crash report"))
            }
            .setNegativeButton("Close", null)
            .show()
    }
}
