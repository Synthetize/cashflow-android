package io.github.synthetize.cashflow.update

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.FileProvider
import io.github.synthetize.cashflow.R
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Downloads the new APK and hands it to Android's installer ("Aggiorna"). */
class UpdateActivity : Activity() {

    companion object {
        private const val EXTRA_URL = "url"
        private const val EXTRA_NAME = "name"
        fun intent(c: Context, r: Release) = Intent(c, UpdateActivity::class.java)
            .putExtra(EXTRA_URL, r.apkUrl).putExtra(EXTRA_NAME, r.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private lateinit var status: TextView
    private lateinit var bar: ProgressBar
    private lateinit var action: Button
    private var apk: File? = null
    private var downloading = false

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Updater.cancelNotification(this)
        window.statusBarColor = getColor(R.color.brand)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(28), dp(28), dp(28))
            setBackgroundColor(0xFFF8FAFC.toInt())
        }
        col.addView(TextView(this).apply {
            text = getString(R.string.update_title, intent.getStringExtra(EXTRA_NAME) ?: "")
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setTextColor(0xFF1E293B.toInt())
            gravity = Gravity.CENTER
        })
        status = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(0xFF475569.toInt())
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(16))
        }
        col.addView(status)
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        col.addView(bar, LinearLayout.LayoutParams(-1, -2))
        action = Button(this).apply {
            isAllCaps = false
            setBackgroundColor(getColor(R.color.brand)); setTextColor(0xFFFFFFFF.toInt())
        }
        col.addView(action, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(20) })
        col.addView(Button(this).apply {
            isAllCaps = false
            text = getString(R.string.update_later)
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        setContentView(col)
    }

    override fun onResume() {
        super.onResume()
        step()
    }

    /** Next step: allow installs from this app → download → install. */
    private fun step() {
        if (downloading) return
        if (Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
            status.text = getString(R.string.update_allow_install)
            bar.visibility = android.view.View.GONE
            action.text = getString(R.string.update_open_settings)
            action.setOnClickListener {
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            }
            return
        }
        val file = apk
        if (file != null) {
            status.text = getString(R.string.update_ready)
            bar.visibility = android.view.View.GONE
            action.text = getString(R.string.update_install)
            action.setOnClickListener { install(file) }
            install(file)
            return
        }
        download()
    }

    private fun download() {
        val url = intent.getStringExtra(EXTRA_URL) ?: return finish()
        downloading = true
        bar.visibility = android.view.View.VISIBLE
        bar.progress = 0
        status.text = getString(R.string.update_downloading)
        action.isEnabled = false
        action.text = getString(R.string.update_install)
        Thread {
            val dir = File(cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
            val out = File(dir, "Cashflow.apk")
            val ok = try {
                var conn = URL(url).openConnection() as HttpURLConnection
                conn.instanceFollowRedirects = true
                conn.setRequestProperty("User-Agent", "cashflow-android")
                conn.connectTimeout = 15_000
                conn.readTimeout = 30_000
                val total = conn.contentLengthLong
                conn.inputStream.use { input ->
                    out.outputStream().use { o ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            o.write(buf, 0, n)
                            done += n
                            if (total > 0) runOnUiThread { bar.progress = (done * 100 / total).toInt() }
                        }
                    }
                }
                conn.disconnect()
                out.length() > 0
            } catch (e: Exception) {
                false
            }
            runOnUiThread {
                downloading = false
                action.isEnabled = true
                if (ok) {
                    apk = out
                    step()
                } else {
                    status.text = getString(R.string.update_failed)
                    bar.visibility = android.view.View.GONE
                    action.text = getString(R.string.update_retry)
                    action.setOnClickListener { download() }
                }
            }
        }.start()
    }

    private fun install(file: File) {
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
