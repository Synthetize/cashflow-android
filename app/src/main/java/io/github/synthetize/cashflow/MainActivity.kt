package io.github.synthetize.cashflow

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import com.google.androidbrowserhelper.trusted.LauncherActivity
import io.github.synthetize.cashflow.notify.Alerts
import io.github.synthetize.cashflow.notify.PaymentListenerService
import io.github.synthetize.cashflow.notify.PendingStore
import io.github.synthetize.cashflow.update.Updater
import org.json.JSONArray

/**
 * Opens Cashflow full screen inside Chrome (Trusted Web Activity), so Google sign-in, Drive sync and web app
 * updates work exactly as in the browser.
 *
 * The expenses queued from bank notifications ride along in the launch address
 * (?cf_pending=<base64url JSON>&cf_open=<id>): the web app puts them in "Da confermare" and, with cf_open,
 * opens that one right away. The first time, the notification-access setup is shown before the web app.
 */
class MainActivity : LauncherActivity() {

    companion object {
        /**
         * Intent that always opens the web app, also when Cashflow is already running. The launch address as data
         * matters: LauncherActivity ignores a data-less start while another instance is alive (it assumes the
         * launcher icon was tapped again and just finishes), which made "Apri Cashflow" and "Conferma" do nothing.
         */
        fun open(c: Context): Intent = Intent(c, MainActivity::class.java)
            .setData(Uri.parse(c.getString(R.string.launch_url)))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        intent?.getIntExtra(Alerts.EXTRA_NOTIFICATION, 0)?.takeIf { it != 0 }?.let { Alerts.cancel(this, it) }
        super.onCreate(savedInstanceState)
        Updater.checkInBackground(this)
        if (SetupActivity.listenerEnabled(this)) PaymentListenerService.rebind(this)
        if (!shouldLaunchImmediately()) {
            startActivity(Intent(this, SetupActivity::class.java))
            finish()
        }
    }

    override fun shouldLaunchImmediately(): Boolean = !SetupActivity.shouldShow(this)

    override fun getLaunchingUrl(): Uri {
        val base = super.getLaunchingUrl()
        val items = PendingStore.takeForWeb(this)
        val open = intent?.getStringExtra(Alerts.EXTRA_OPEN)
        // tells the web app it runs inside this app (Settings shows "App Android": updates, automatic expenses)
        val b = base.buildUpon().appendQueryParameter("cf_app", BuildConfig.VERSION_CODE.toString())
        if (items.isNotEmpty()) {
            val json = JSONArray(items.map { it.toWebJson() }).toString()
            val enc = Base64.encodeToString(json.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
            b.appendQueryParameter("cf_pending", enc)
        }
        open?.let { b.appendQueryParameter("cf_open", it) }
        return b.build()
    }
}
