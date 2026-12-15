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

    /**
     * Connected (after granting access, a reboot, or the system restarting the service): the payment notifications
     * still open in the tray are read too, e.g. the ones that arrived while the service was stopped.
     */
    override fun onListenerConnected() {
        val now = System.currentTimeMillis()
        val open = try {
            activeNotifications ?: return
        } catch (e: Exception) {
            return
        }
        open.filter { now - it.postTime < SCAN_MAX_AGE }.sortedBy { it.postTime }.forEach {
            try {
                handle(it)
            } catch (e: Exception) {
            }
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
        // read before (also by an earlier run of the service): never twice
        if (!SeenStore.firstTime(this, SeenStore.key(pkg, sbn.postTime, title, text))) return
        val known = KnownApps.apps[pkg]
        val label = known?.label ?: appLabel(pkg)
        val full = listOfNotNull(title, text).joinToString(" · ")
        val q = PendingStore.add(this, parsed, label, pkg, known?.wallet == true, full, sbn.postTime.takeIf { it > 0 } ?: now) ?: return
        Alerts.show(this, q)
    }

    companion object {
        /** asks Android to connect the service again: some phones (Honor, Xiaomi…) stop it and don't restart it */
        fun rebind(c: android.content.Context) {
            runCatching { requestRebind(android.content.ComponentName(c, PaymentListenerService::class.java)) }
        }

        /** open notifications older than this are not turned into expenses any more */
        private const val SCAN_MAX_AGE = 3L * 24 * 60 * 60 * 1000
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
