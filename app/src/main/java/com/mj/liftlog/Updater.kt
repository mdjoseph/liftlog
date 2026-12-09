package com.mj.liftlog

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import androidx.core.content.pm.PackageInfoCompat
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.concurrent.thread

/**
 * Self-updates from the project's GitHub Releases. On launch the app fetches latest.json; if there's
 * a newer build it downloads and checks it, then installs when the app is left (never mid-workout)
 * or straight away from the banner. Android only accepts the update if it's signed with the same
 * key as the installed app.
 */
object Updater {
    /** Always the newest release's copy; its "apk" field is the full download address of that build. */
    private const val LATEST = "https://github.com/mdjoseph/liftlog/releases/latest/download/latest.json"
    private const val CHECK_EVERY_MS = 15 * 60 * 1000L

    data class Info(val versionCode: Long, val versionName: String, val apk: String, val sha256: String, val notes: String)

    /** A newer build than the installed one, once a check has found it. */
    var available by mutableStateOf<Info?>(null)
        private set

    /** True when [available] is downloaded, verified and ready to install. */
    var ready by mutableStateOf(false)
        private set

    /** What's happening right now, e.g. "Downloading 1.4…"; null when idle. */
    var busy by mutableStateOf<String?>(null)
        private set

    /** The last outcome worth telling the user about. */
    var message by mutableStateOf<String?>(null)
        private set

    /** Android's own "Update this app?" screen, when it asks for a tap. */
    var pendingConfirm by mutableStateOf<Intent?>(null)

    /** Set by MainActivity: whether the app is on screen. */
    var foreground = false

    private var lastCheck = 0L
    private val main = Handler(Looper.getMainLooper())
    private fun ui(f: () -> Unit) {
        main.post(f)
    }

    fun versionName(ctx: Context): String =
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"

    private fun versionCode(ctx: Context): Long =
        PackageInfoCompat.getLongVersionCode(ctx.packageManager.getPackageInfo(ctx.packageName, 0))

    private fun apkFile(ctx: Context) = File(ctx.cacheDir, "update/LiftLog.apk")

    /** Quiet check on app open, at most every 15 minutes. */
    fun checkOnOpen(ctx: Context) {
        if (SystemClock.elapsedRealtime() - lastCheck < CHECK_EVERY_MS && lastCheck != 0L) return
        check(ctx, userAsked = false)
    }

    /** Looks for a newer build on GitHub and downloads it, ready to install. */
    fun check(ctx: Context, userAsked: Boolean) {
        if (busy != null) return
        val app = ctx.applicationContext
        lastCheck = SystemClock.elapsedRealtime()
        busy = "Checking for updates…"
        message = null
        thread(name = "update-check") {
            try {
                val json = JSONObject(String(fetch(LATEST), Charsets.UTF_8))
                val info = Info(
                    json.getLong("versionCode"),
                    json.getString("versionName"),
                    json.getString("apk"),
                    json.getString("sha256").lowercase(),
                    json.optString("notes"),
                )
                if (info.versionCode <= versionCode(app)) {
                    ui {
                        available = null
                        ready = false
                        busy = null
                        if (userAsked) message = "You're on the latest version."
                    }
                    return@thread
                }
                ui {
                    available = info
                    busy = "Downloading ${info.versionName}…"
                }
                val f = apkFile(app)
                if (!(f.exists() && sha256(f) == info.sha256)) {
                    f.parentFile?.mkdirs()
                    val part = File(f.path + ".part")
                    part.writeBytes(fetch(URL(URL(LATEST), info.apk).toString()))
                    if (sha256(part) != info.sha256) {
                        part.delete()
                        throw IllegalStateException("The download was damaged. Try again.")
                    }
                    if (!part.renameTo(f)) throw IOException("Couldn't save the update.")
                }
                ui {
                    ready = true
                    busy = null
                }
            } catch (e: Exception) {
                ui {
                    busy = null
                    if (userAsked) {
                        message = if (e is IOException) {
                            "Couldn't reach GitHub to check for updates. Check your connection and try again."
                        } else {
                            e.message ?: "The update check failed."
                        }
                    }
                }
            }
        }
    }

    fun canInstall(ctx: Context) = ctx.packageManager.canRequestPackageInstalls()

    /** Android's one-time "Allow from this source" switch for LiftLog. */
    fun openInstallPermission(ctx: Context) {
        ctx.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    /** Hands the verified APK to Android. LiftLog closes when the update lands. */
    fun install(ctx: Context) {
        val app = ctx.applicationContext
        val f = apkFile(app)
        if (!ready || !f.exists() || busy != null || !canInstall(app)) return
        busy = "Installing…"
        thread(name = "update-install") {
            try {
                val installer = app.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(app.packageName)
                    setSize(f.length())
                    if (Build.VERSION.SDK_INT >= 31) {
                        setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                    }
                }
                val id = installer.createSession(params)
                installer.openSession(id).use { session ->
                    f.inputStream().use { input ->
                        session.openWrite("base.apk", 0, f.length()).use { out ->
                            input.copyTo(out)
                            session.fsync(out)
                        }
                    }
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                        (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                    val result = PendingIntent.getBroadcast(app, id, Intent(app, InstallReceiver::class.java), flags)
                    session.commit(result.intentSender)
                }
            } catch (e: Exception) {
                ui {
                    busy = null
                    message = "The update didn't install: ${e.message}"
                }
            }
        }
    }

    internal fun onResult(ctx: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                    ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ui {
                    busy = null
                    if (confirm != null && foreground) ctx.startActivity(confirm) else pendingConfirm = confirm
                }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit // Android replaces the app; this process ends.
            else -> ui {
                busy = null
                message = "The update didn't install: " +
                    (intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "unknown error")
            }
        }
    }

    private fun fetch(url: String): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.instanceFollowRedirects = true
        c.readTimeout = 20_000
        c.useCaches = false
        try {
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            return c.inputStream.use { it.readBytes() }
        } finally {
            c.disconnect()
        }
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}

/** Receives the install result from Android's package installer. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Updater.onResult(context, intent)
}
