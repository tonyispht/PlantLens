package com.plantlens

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Log
import android.widget.LinearLayout
import android.widget.ProgressBar
import androidx.core.content.FileProvider
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** The dialogs around [Updater]: check, ask, download with a progress bar, hand to Android to install. */
class UpdateFlow(private val activity: Activity) {
    /** The check or download under way. Each has its own flag, so a cancelled one can never revive. */
    private var job: AtomicBoolean? = null
    private var dialog: AlertDialog? = null
    private var waitingForPermission: File? = null

    private val folder = File(activity.cacheDir, "updates")
    private val installed: String
        get() = activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: "0"

    private val prefs get() = activity.getSharedPreferences("updates", android.content.Context.MODE_PRIVATE)

    /** Whether to look for a new version when the app opens. */
    var automatic: Boolean
        get() = prefs.getBoolean("auto", true)
        set(v) { prefs.edit().putBoolean("auto", v).apply() }

    /**
     * Looks quietly, at most every few hours, and calls [found] if there is something newer. Failures
     * (no signal, out in the woods) say nothing.
     */
    fun quietCheck(now: Long = System.currentTimeMillis(), found: (Update) -> Unit) {
        if (!automatic) return
        // A version already known to be waiting keeps being offered, even off line.
        val known = prefs.getString("waiting", null)?.let { runCatching { Updater.parse(it) }.getOrNull() }
        if (known != null && Updater.newer(known.version, installed)) found(known)
        if (now - prefs.getLong("checked", 0) in 0 until QUIET_GAP) return
        Thread {
            val update = runCatching { Updater.latest() }.getOrNull() ?: return@Thread
            prefs.edit().putLong("checked", now).putString("waiting", Updater.describe(update)).apply()
            if (Updater.newer(update.version, installed)) onScreen { found(update) }
        }.start()
    }

    /** Throws away downloads that have already been installed. */
    fun tidy() {
        folder.listFiles()?.forEach {
            if (!Updater.newer(it.name.removePrefix("PlantLens-").removeSuffix(".apk"), installed)) it.delete()
        }
    }

    fun check() {
        if (job != null) return
        val cancelled = AtomicBoolean().also { job = it }
        show(AlertDialog.Builder(activity).setMessage("Checking for updates…")
            .setCancelable(false)
            .setNegativeButton("Cancel") { _, _ -> cancel() })
        Thread {
            val answer = runCatching { Updater.latest() }
            onScreen {
                if (cancelled.get()) return@onScreen
                job = null
                val update = answer.getOrNull()
                when {
                    update == null -> tell("Could not check", "Are you online?\n\n${answer.exceptionOrNull()?.message}")
                    !Updater.newer(update.version, installed) -> tell("Up to date", "You have version $installed.")
                    else -> offer(update)
                }
            }
        }.start()
    }

    fun offer(update: Update) = show(
        AlertDialog.Builder(activity)
            .setTitle("Version ${update.version} is available")
            .setMessage("You have $installed. The download is ${update.size / 1_000_000} MB, so use Wi-Fi " +
                "and keep PlantLens open until it finishes. Your journal is kept." +
                if (update.notes.isEmpty()) "" else "\n\nWhat's new:\n${update.notes}")
            .setPositiveButton("Download") { _, _ -> download(update) }
            .setNegativeButton("Later", null),
    )

    private fun download(update: Update) {
        val file = File(folder, "PlantLens-${update.version}.apk")
        folder.mkdirs()
        // Room for the download and for Android to install it.
        if (folder.usableSpace < (update.size - file.length()) + update.size) {
            tell("Not enough space", "Free up about ${update.size * 2 / 1_000_000} MB and try again.")
            return
        }
        val cancelled = AtomicBoolean().also { job = it }
        val bar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        val holder = LinearLayout(activity).apply {
            setPadding(activity.dp(24), activity.dp(16), activity.dp(24), 0)
            addView(bar, LinearLayout.LayoutParams(-1, -2))
        }
        show(AlertDialog.Builder(activity).setTitle("Downloading ${update.version}").setView(holder)
            .setCancelable(false)
            .setNegativeButton("Cancel") { _, _ -> cancel() })
        Thread {
            val answer = runCatching {
                val done = Updater.download(update, file, cancelled::get) { p -> onScreen { bar.progress = p } }
                if (done) verify(file)
                done
            }
            onScreen {
                if (cancelled.get()) return@onScreen
                job = null
                dialog?.dismiss()
                answer.onFailure {
                    Log.e("PlantLens", "update failed", it)
                    tell("Update failed", it.message ?: it.toString())
                }.onSuccess { done -> if (done) install(file) }
            }
        }.start()
    }

    /** Refuses anything that is not a newer PlantLens signed with the same key. */
    @Suppress("DEPRECATION")
    private fun verify(file: File) {
        val pm = activity.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val new = pm.getPackageArchiveInfo(file.path, flags)
        val old = pm.getPackageInfo(activity.packageName, flags)
        fun reject(why: String): Nothing { file.delete(); error(why) }
        if (new == null || new.packageName != activity.packageName) reject("that file is not PlantLens")
        if (new.longVersionCode <= old.longVersionCode) reject("that file is not newer than this version")
        val theirs = new.signingInfo?.apkContentsSigners
        val ours = old.signingInfo?.apkContentsSigners
        // Android checks the signature again when installing, so a missing answer here is not fatal.
        if (theirs != null && ours != null && !theirs.contentEquals(ours)) reject("that file was signed by someone else")
    }

    private fun install(file: File) {
        if (!activity.packageManager.canRequestPackageInstalls()) {
            waitingForPermission = file
            show(AlertDialog.Builder(activity)
                .setTitle("Allow installing")
                .setMessage("Android needs your permission for PlantLens to install its own update. " +
                    "Turn it on, then come back.")
                .setPositiveButton("Open settings") { _, _ ->
                    activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${activity.packageName}")))
                }
                .setNegativeButton("Cancel") { _, _ -> waitingForPermission = null })
            return
        }
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.files", file)
        activity.startActivity(Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    fun resumed() {
        val file = waitingForPermission ?: return
        if (file.exists() && activity.packageManager.canRequestPackageInstalls()) {
            waitingForPermission = null
            dialog?.dismiss()
            install(file)
        }
    }

    /** Nothing carries on off screen. A part-finished download is picked up next time. */
    fun stopped() {
        if (job == null) return
        cancel()
        dialog?.dismiss()
    }

    private fun cancel() {
        job?.set(true)
        job = null
    }

    private fun tell(title: String, message: String) =
        show(AlertDialog.Builder(activity).setTitle(title).setMessage(message).setPositiveButton("OK", null))

    private fun show(builder: AlertDialog.Builder) {
        dialog?.dismiss()
        dialog = builder.show()
    }

    private fun onScreen(block: () -> Unit) = activity.runOnUiThread {
        if (!activity.isFinishing && !activity.isDestroyed) block()
    }

    private companion object { const val QUIET_GAP = 6 * 60 * 60 * 1000L }
}
