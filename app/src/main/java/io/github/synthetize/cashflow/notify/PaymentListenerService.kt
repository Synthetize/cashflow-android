package io.github.synthetize.cashflow.notify

import android.app.Notification
import android.content.pm.PackageManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Reads the notifications posted on the phone (once the user grants "notification access") and queues the ones
 * that look like a payment. Everything stays on the phone.
 */
class PaymentListenerService : NotificationListenerService() {

    /** recently seen notifications: apps often update the same one several times */
    private val seen = LinkedHashMap<String, Long>()

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        try {
            handle(sbn)
        } catch (e: Exception) {
            // never let one odd notification stop the service
        }
    }

    private fun handle(sbn: StatusBarNotification) {
        val pkg = sbn.packageName
        if (pkg == packageName) return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_ONGOING_EVENT != 0) return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val ex = n.extras ?: return
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString()
        if (title.isNullOrBlank() && text.isNullOrBlank()) return

        val sig = "$pkg|$title|$text"
        val now = System.currentTimeMillis()
        synchronized(seen) {
            seen.entries.removeAll { now - it.value > 10 * 60 * 1000 }
            if (seen.containsKey(sig)) return
            seen[sig] = now
        }

        val parsed = NotificationParser.parse(pkg, title, text) ?: return
        val known = KnownApps.apps[pkg]
        val label = known?.label ?: appLabel(pkg)
        val full = listOfNotNull(title, text).joinToString(" · ")
        val q = PendingStore.add(this, parsed, label, pkg, known?.wallet == true, full, sbn.postTime.takeIf { it > 0 } ?: now) ?: return
        Alerts.show(this, q)
    }

    private fun appLabel(pkg: String): String = try {
        val pm = packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))).toString()
    } catch (e: Throwable) {
        try {
            @Suppress("DEPRECATION")
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (e2: Exception) {
            pkg
        }
    }
}
