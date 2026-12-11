package hrln.interactive.phone2.launcher

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import java.io.File
import java.lang.ref.WeakReference
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Keeps phone2 on its latest GitHub release. While Home is showing it checks the latest release
 * (at most every [CHECK_INTERVAL_MS]) and downloads a newer APK; once Home goes to the background it
 * installs it, so the launcher restarts out of sight. Android 12+ lets an app update itself without
 * asking, after the user has once allowed phone2 to install apps and confirmed the first update.
 *
 * Releases are tagged `v<versionName>` with one `.apk` asset, signed with the same key as the
 * installed build (see `scripts/release.sh`).
 */
object Updater {
    private const val TAG = "Updater"
    private const val LATEST = "https://api.github.com/repos/tmansmann0/phone2/releases/latest"
    private const val CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L
    private const val ACTION_STATUS = "hrln.interactive.phone2.UPDATE_STATUS"

    private val checking = AtomicBoolean(false)
    private val installing = AtomicBoolean(false)

    /** A downloaded, verified APK waiting for Home to go to the background. */
    @Volatile private var ready: File? = null

    /** The system's "Update phone2?" confirmation, held until Home can show it. */
    @Volatile private var confirmation: Intent? = null
    private var resumed: WeakReference<Activity>? = null

    /** Home is showing: show a pending confirmation, else check for a release if one is due. */
    fun onHomeResumed(activity: Activity, scope: CoroutineScope) {
        resumed = WeakReference(activity)
        showConfirmation()
        val prefs = activity.getSharedPreferences("updater", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (ready != null || now - prefs.getLong("lastCheck", 0) < CHECK_INTERVAL_MS) return
        if (!checking.compareAndSet(false, true)) return
        prefs.edit().putLong("lastCheck", now).apply()
        val app = activity.applicationContext
        scope.launch(Dispatchers.IO) {
            try {
                ready = download(app)
            } catch (e: Exception) {
                Log.w(TAG, "Update check failed", e)
            } finally {
                checking.set(false)
            }
        }
    }

    fun onHomePaused() {
        resumed = null
    }

    /** Home went to the background: install a downloaded update now. */
    fun onHomeStopped(context: Context) {
        val apk = ready ?: return
        if (!installing.compareAndSet(false, true)) return
        val app = context.applicationContext
        Thread {
            try {
                install(app, apk)
                ready = null
            } catch (e: Exception) {
                Log.w(TAG, "Update install failed", e)
                installing.set(false)
            }
        }.start()
    }

    /** The newest release's APK in the cache if it's newer than what's installed, else null. */
    private fun download(context: Context): File? {
        val release = JSONObject(get(LATEST).bufferedReader().use { it.readText() })
        val tag = release.getString("tag_name")
        val installed = installedInfo(context)
        if (compareVersions(tag.removePrefix("v"), installed.versionName.orEmpty()) <= 0) return null
        val assets = release.getJSONArray("assets")
        val asset = (0 until assets.length()).map { assets.getJSONObject(it) }
            .firstOrNull { it.getString("name").endsWith(".apk") } ?: return null

        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val apk = File(dir, "phone2-$tag.apk")
        get(asset.getString("browser_download_url")).use { input -> apk.outputStream().use { input.copyTo(it) } }

        // Only hand the installer an APK that is phone2, newer, and signed like this build
        val pm = context.packageManager
        val archive = pm.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNING_CERTIFICATES)
        val ok = archive != null &&
            archive.packageName == context.packageName &&
            archive.longVersionCode > installed.longVersionCode &&
            signers(archive) == signers(installed)
        if (!ok) {
            Log.w(TAG, "Ignoring $tag: not a newer phone2 signed with this build's key")
            apk.delete()
            return null
        }
        Log.i(TAG, "Downloaded $tag, installing once Home is in the background")
        return apk
    }

    private fun install(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("phone2.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val status = Intent(context, UpdateStatusReceiver::class.java).setAction(ACTION_STATUS)
            // Mutable: the installer adds the status extras
            val pending = PendingIntent.getBroadcast(context, id, status, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
            session.commit(pending.intentSender)
        }
    }

    internal fun onStatus(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                confirmation = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)
                showConfirmation()
            }
            PackageInstaller.STATUS_SUCCESS -> Log.i(TAG, "Updated")
            // Declined: ask again at the next check rather than every time Home is left
            PackageInstaller.STATUS_FAILURE_ABORTED -> Log.i(TAG, "Update declined")
            else -> {
                Log.w(TAG, "Install failed ($status): ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                // Try again the next time Home shows
                context.getSharedPreferences("updater", Context.MODE_PRIVATE).edit().remove("lastCheck").apply()
            }
        }
        if (status != PackageInstaller.STATUS_PENDING_USER_ACTION) installing.set(false)
    }

    private fun showConfirmation() {
        val activity = resumed?.get() ?: return
        val intent = confirmation ?: return
        confirmation = null
        activity.runOnUiThread {
            try {
                activity.startActivity(intent)
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't show the update confirmation", e)
            }
            installing.set(false)
        }
    }

    private fun get(url: String) = (URL(url).openConnection() as HttpURLConnection).run {
        connectTimeout = 15_000
        readTimeout = 30_000
        setRequestProperty("Accept", "application/vnd.github+json")
        setRequestProperty("User-Agent", "phone2-updater")
        if (responseCode !in 200..299) throw IllegalStateException("GET $url: HTTP $responseCode")
        inputStream
    }

    private fun installedInfo(context: Context): PackageInfo =
        context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)

    private fun signers(info: PackageInfo): Set<String> =
        info.signingInfo?.apkContentsSigners.orEmpty().map { it.toCharsString() }.toSet()

    /** Compares dotted versions numerically: 0.10 > 0.9, 1.0 == 1. */
    internal fun compareVersions(a: String, b: String): Int {
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }
        val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val c = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return 0
    }
}

class UpdateStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Updater.onStatus(context, intent)
}
