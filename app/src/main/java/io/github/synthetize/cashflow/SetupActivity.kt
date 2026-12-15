package io.github.synthetize.cashflow

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.NotificationManagerCompat
import android.widget.Toast
import io.github.synthetize.cashflow.notify.PaymentListenerService
import io.github.synthetize.cashflow.update.UpdateActivity
import io.github.synthetize.cashflow.update.Updater

/**
 * Turns on "spese automatiche": notification access (to read the bank's notifications) and, on Android 13+,
 * permission to show the app's own alerts. Shown before the web app until it is done or skipped; always
 * reachable later from the launcher icon's long-press menu.
 */
class SetupActivity : Activity() {

    companion object {
        private const val PREFS = "setup"
        private const val SKIPPED = "skipped"

        fun listenerEnabled(c: Context) = NotificationManagerCompat.getEnabledListenerPackages(c).contains(c.packageName)

        fun canNotify(c: Context) = NotificationManagerCompat.from(c).areNotificationsEnabled()

        fun shouldShow(c: Context) =
            !(listenerEnabled(c) && canNotify(c)) && !c.getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(SKIPPED, false)
    }

    private lateinit var accessStatus: TextView
    private lateinit var accessButton: Button
    private lateinit var notifyStatus: TextView
    private lateinit var notifyButton: Button

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun text(s: CharSequence, sizeSp: Float = 15f, bold: Boolean = false, top: Int = 8) = TextView(this).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(0xFF1E293B.toInt())
        if (bold) setTypeface(typeface, Typeface.BOLD)
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }
    }

    private fun button(label: String, primary: Boolean = true, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        if (primary) {
            setBackgroundColor(getColor(R.color.brand)); setTextColor(0xFFFFFFFF.toInt())
        }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        setOnClickListener { onClick() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = getColor(R.color.brand)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(28), dp(24), dp(28))
            setBackgroundColor(0xFFF8FAFC.toInt())
        }
        col.addView(text(getString(R.string.setup_title), 24f, bold = true, top = 0))
        col.addView(text(getString(R.string.setup_intro), top = 12))

        col.addView(text(getString(R.string.setup_step_access), 17f, bold = true, top = 28))
        col.addView(text(getString(R.string.setup_step_access_desc)))
        accessStatus = text("", bold = true).also { col.addView(it) }
        accessButton = button(getString(R.string.setup_open_access)) { openListenerSettings() }.also { col.addView(it) }
        col.addView(text(getString(R.string.setup_restricted), 13f, top = 12).apply { setTextColor(0xFF64748B.toInt()) })
        col.addView(button(getString(R.string.setup_open_app_info), primary = false) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        })

        col.addView(text(getString(R.string.setup_step_notify), 17f, bold = true, top = 28))
        col.addView(text(getString(R.string.setup_step_notify_desc)))
        notifyStatus = text("", bold = true).also { col.addView(it) }
        notifyButton = button(getString(R.string.setup_allow_notify)) { askNotify() }.also { col.addView(it) }

        col.addView(text(getString(R.string.setup_battery), 13f, top = 28).apply { setTextColor(0xFF64748B.toInt()) })
        col.addView(button(getString(R.string.setup_open_battery), primary = false) {
            runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        })

        if (isHonorOrHuawei()) {
            col.addView(text(getString(R.string.setup_autostart), 13f, top = 16).apply { setTextColor(0xFF64748B.toInt()) })
            col.addView(button(getString(R.string.setup_open_autostart), primary = false) { openAutostart() })
        }

        col.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(-1, dp(24)) })
        col.addView(button(getString(R.string.setup_open_app)) { leave() })
        col.addView(button(getString(R.string.setup_not_now), primary = false) { leave() })
        col.addView(text(getString(R.string.setup_later_hint), 13f, top = 12).apply {
            setTextColor(0xFF64748B.toInt()); gravity = Gravity.CENTER_HORIZONTAL
        })
        col.addView(button(getString(R.string.setup_check_updates), primary = false) { checkUpdates() }.apply { (layoutParams as LinearLayout.LayoutParams).topMargin = dp(28) })
        col.addView(text(getString(R.string.setup_version, BuildConfig.VERSION_NAME), 12f).apply {
            setTextColor(0xFF94A3B8.toInt()); gravity = Gravity.CENTER_HORIZONTAL
        })
        setContentView(ScrollView(this).apply { addView(col) })
        if (intent?.data?.host == "update") checkUpdates()
    }

    override fun onResume() {
        super.onResume()
        val access = listenerEnabled(this)
        if (access) PaymentListenerService.rebind(this)
        accessStatus.text = getString(if (access) R.string.setup_done else R.string.setup_todo)
        accessStatus.setTextColor(if (access) 0xFF059669.toInt() else 0xFFDC2626.toInt())
        accessButton.text = getString(if (access) R.string.setup_change_access else R.string.setup_open_access)
        val notify = canNotify(this)
        notifyStatus.text = getString(if (notify) R.string.setup_done else R.string.setup_todo)
        notifyStatus.setTextColor(if (notify) 0xFF059669.toInt() else 0xFFDC2626.toInt())
        notifyButton.visibility = if (notify) View.GONE else View.VISIBLE
    }

    private fun isHonorOrHuawei() = Build.MANUFACTURER.lowercase().let { it.contains("honor") || it.contains("huawei") }

    /** Honor / Huawei "App launch" list (names change between versions): the app's info page as a fallback */
    private fun openAutostart() {
        val targets = listOf(
            "com.hihonor.systemmanager" to "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            "com.huawei.systemmanager" to "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity",
        )
        for ((pkg, cls) in targets) {
            val ok = runCatching { startActivity(Intent().setClassName(pkg, cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
            if (ok) return
        }
        runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))) }
    }

    private fun openListenerSettings() {
        val detail = if (Build.VERSION.SDK_INT >= 30) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                ComponentName(this, PaymentListenerService::class.java).flattenToString(),
            )
        } else null
        val ok = detail != null && runCatching { startActivity(detail) }.isSuccess
        if (!ok) startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    private fun askNotify() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("asked_notify", false)
        ) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("asked_notify", true).apply()
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        } else {
            // asked already (Android won't ask twice): the app's notification settings
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        onResume()
    }

    /** opened from the web app (cashflow-app://…): going back returns to it, no new launch */
    private val fromWebApp get() = intent?.data?.scheme == "cashflow-app"

    private fun leave() {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(SKIPPED, true).apply()
        if (!fromWebApp) startActivity(MainActivity.open(this))
        finish()
    }

    private fun checkUpdates() {
        Updater.checkInBackground(this, force = true) { r ->
            runOnUiThread {
                if (r != null) startActivity(UpdateActivity.intent(this, r))
                else Toast.makeText(this, getString(R.string.setup_up_to_date, BuildConfig.VERSION_NAME), Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.data?.host == "update") checkUpdates()
    }
}
