package io.github.synthetize.cashflow.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.synthetize.cashflow.MainActivity
import io.github.synthetize.cashflow.R
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/** The app's own notification: "Spesa trovata" with Conferma / Più tardi. */
object Alerts {
    private const val CHANNEL = "found_expenses"
    const val EXTRA_OPEN = "cf_open"
    const val EXTRA_NOTIFICATION = "notification_id"

    fun notificationId(id: String) = id.hashCode()

    fun money(cents: Long): String =
        NumberFormat.getCurrencyInstance(Locale.ITALY).apply { currency = Currency.getInstance("EUR") }.format(cents / 100.0)

    private fun channel(c: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = c.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, c.getString(R.string.channel_found), NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = c.getString(R.string.channel_found_desc)
                },
            )
        }
    }

    fun show(c: Context, q: QueuedExpense) {
        channel(c)
        val nid = notificationId(q.id)
        val open = Intent(c, MainActivity::class.java).apply {
            putExtra(EXTRA_OPEN, q.id)
            putExtra(EXTRA_NOTIFICATION, nid)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val confirm = PendingIntent.getActivity(c, nid, open, flags)
        val later = PendingIntent.getBroadcast(c, nid, Intent(c, LaterReceiver::class.java).putExtra(EXTRA_NOTIFICATION, nid), flags)
        val what = listOfNotNull(money(q.amountCents), q.merchant).joinToString(" · ")
        val n = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_expense)
            .setContentTitle(c.getString(R.string.found_title, q.source))
            .setContentText(what)
            .setStyle(NotificationCompat.BigTextStyle().bigText(what + "\n" + c.getString(R.string.found_hint)))
            .setColor(c.getColor(R.color.brand))
            .setContentIntent(confirm)
            .setAutoCancel(true)
            .addAction(0, c.getString(R.string.action_confirm), confirm)
            .addAction(0, c.getString(R.string.action_later), later)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        try {
            NotificationManagerCompat.from(c).notify(nid, n)
        } catch (e: SecurityException) {
            // notifications not allowed: the expense still waits in the queue for the next app start
        }
    }

    fun cancel(c: Context, nid: Int) = NotificationManagerCompat.from(c).cancel(nid)
}

/** "Più tardi": closes the alert; the expense stays queued and lands in "Da confermare" next time Cashflow opens. */
class LaterReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        Alerts.cancel(c, intent.getIntExtra(Alerts.EXTRA_NOTIFICATION, 0))
    }
}
