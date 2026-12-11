package io.github.synthetize.cashflow.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.synthetize.cashflow.BuildConfig
import io.github.synthetize.cashflow.R
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

/** A newer APK published as a GitHub Release (tag v0.1.<versionCode>). */
data class Release(val versionCode: Int, val name: String, val apkUrl: String)

/**
 * Checks the GitHub Releases of this repository for a newer APK (at most every few hours, when the app starts)
 * and shows "Aggiornamento disponibile"; its button opens UpdateActivity, which downloads and installs it.
 */
object Updater {
    private const val RELEASES = "https://api.github.com/repos/Synthetize/cashflow-android/releases?per_page=5"
    private const val CHANNEL = "updates"
    private const val NOTIFICATION_ID = 7001
    private const val PREFS = "updates"
    private const val EVERY_MS = 6L * 3600 * 1000

    fun currentVersion(): Int = BuildConfig.VERSION_CODE

    /** Newest release with an APK, if newer than this app. Network call: not on the main thread. */
    fun latest(): Release? {
        val conn = (URL(RELEASES).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "cashflow-android")
        }
        try {
            if (conn.responseCode != 200) return null
            val a = JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
            var best: Release? = null
            for (i in 0 until a.length()) {
                val r = a.getJSONObject(i)
                if (r.optBoolean("draft")) continue
                val code = Regex("""(\d+)$""").find(r.optString("tag_name"))?.groupValues?.get(1)?.toIntOrNull() ?: continue
                val assets = r.optJSONArray("assets") ?: continue
                val apk = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.optString("name").endsWith(".apk") } ?: continue
                if (best == null || code > best.versionCode) {
                    best = Release(code, r.optString("name").ifBlank { r.optString("tag_name") }, apk.getString("browser_download_url"))
                }
            }
            return best?.takeIf { it.versionCode > currentVersion() }
        } finally {
            conn.disconnect()
        }
    }

    /** At app start: in the background, at most every 6 hours. */
    fun checkInBackground(c: Context, force: Boolean = false, onDone: ((Release?) -> Unit)? = null) {
        val app = c.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!force && now - prefs.getLong("checkedAt", 0) < EVERY_MS) return
        prefs.edit().putLong("checkedAt", now).apply()
        Thread {
            val r = try {
                latest()
            } catch (e: Exception) {
                null
            }
            if (r != null) notify(app, r)
            onDone?.invoke(r)
        }.start()
    }

    private fun notify(c: Context, r: Release) {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = c.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, c.getString(R.string.channel_updates), NotificationManager.IMPORTANCE_DEFAULT))
            }
        }
        val pi = PendingIntent.getActivity(c, NOTIFICATION_ID, UpdateActivity.intent(c, r), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_expense)
            .setColor(c.getColor(R.color.brand))
            .setContentTitle(c.getString(R.string.update_available))
            .setContentText(c.getString(R.string.update_available_text, r.name))
            .setContentIntent(pi)
            .addAction(0, c.getString(R.string.update_now), pi)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(c).notify(NOTIFICATION_ID, n)
        } catch (e: SecurityException) {
            // notifications off: the update is offered again from the setup screen
        }
    }

    fun cancelNotification(c: Context) = NotificationManagerCompat.from(c).cancel(NOTIFICATION_ID)
}
