package io.github.synthetize.cashflow.notify

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** An expense found in a notification, queued on the phone until Cashflow (the web app) takes it. */
data class QueuedExpense(
    val id: String,
    val amountCents: Long,
    val merchant: String?,
    val source: String,
    val sourceKey: String,
    val text: String?,
    val postedAt: Long,
    val wallet: Boolean,
    /** when it was last handed to the web app (0 = never) */
    val sentAt: Long = 0,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("amountCents", amountCents); put("merchant", merchant ?: JSONObject.NULL)
        put("source", source); put("sourceKey", sourceKey); put("text", text ?: JSONObject.NULL)
        put("postedAt", postedAt); put("wallet", wallet); put("sentAt", sentAt)
    }

    /** the shape the web app reads (cf_pending) */
    fun toWebJson(): JSONObject = JSONObject().apply {
        val d = Date(postedAt)
        put("id", id)
        put("amount", amountCents)
        put("date", SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(d))
        put("time", SimpleDateFormat("HH:mm", Locale.ROOT).format(d))
        merchant?.let { put("merchant", it) }
        put("source", source)
        put("sourceKey", sourceKey)
        text?.let { put("text", it.take(200)) }
        put("type", "expense")
    }

    companion object {
        fun fromJson(o: JSONObject) = QueuedExpense(
            id = o.getString("id"),
            amountCents = o.getLong("amountCents"),
            merchant = o.optString("merchant").takeIf { !o.isNull("merchant") && it.isNotBlank() },
            source = o.optString("source"),
            sourceKey = o.optString("sourceKey"),
            text = o.optString("text").takeIf { !o.isNull("text") && it.isNotBlank() },
            postedAt = o.getLong("postedAt"),
            wallet = o.optBoolean("wallet"),
            sentAt = o.optLong("sentAt"),
        )
    }
}

object PendingStore {
    private const val PREFS = "pending"
    private const val KEY = "queue"
    /** handed-over expenses are sent again for a week (the web app ignores what it already has), so a
     * notification tapped later still opens its expense */
    private const val RESEND_MS = 7L * 24 * 3600 * 1000
    /** a bank and a wallet app notifying the same payment within this time are one expense */
    private const val SAME_PAYMENT_MS = 5L * 60 * 1000

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun all(c: Context): List<QueuedExpense> {
        val raw = prefs(c).getString(KEY, null) ?: return emptyList()
        return try {
            val a = JSONArray(raw)
            (0 until a.length()).map { QueuedExpense.fromJson(a.getJSONObject(it)) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    @Synchronized
    private fun save(c: Context, items: List<QueuedExpense>) {
        val now = System.currentTimeMillis()
        val kept = items.filter { it.sentAt == 0L || now - it.sentAt < RESEND_MS }
        prefs(c).edit().putString(KEY, JSONArray(kept.map { it.toJson() }).toString()).apply()
    }

    /**
     * Queues a found expense. If the same payment is already queued (same amount a few minutes apart,
     * e.g. Google Wallet and the bank), the two are merged and null is returned (no second alert).
     */
    @Synchronized
    fun add(c: Context, e: ParsedExpense, source: String, packageName: String, wallet: Boolean, text: String?, postedAt: Long): QueuedExpense? {
        val items = all(c).toMutableList()
        val key = packageName + (e.last4?.let { "|$it" } ?: "")
        val same = items.indexOfFirst { it.amountCents == e.amountCents && kotlin.math.abs(it.postedAt - postedAt) < SAME_PAYMENT_MS }
        if (same >= 0) {
            val old = items[same]
            // keep the bank's identity for the account (a wallet app only knows the card)
            val bankWins = old.wallet && !wallet
            items[same] = old.copy(
                merchant = old.merchant ?: e.merchant,
                source = if (bankWins) source else old.source,
                sourceKey = if (bankWins) key else old.sourceKey,
                wallet = old.wallet && wallet,
                text = old.text ?: text,
            )
            save(c, items)
            return null
        }
        val q = QueuedExpense(
            id = "n" + postedAt.toString(36) + UUID.randomUUID().toString().take(6),
            amountCents = e.amountCents,
            merchant = e.merchant,
            source = source,
            sourceKey = key,
            text = text,
            postedAt = postedAt,
            wallet = wallet,
        )
        items.add(q)
        save(c, items)
        return q
    }

    /** Everything to hand to the web app now; marks it as sent. */
    @Synchronized
    fun takeForWeb(c: Context): List<QueuedExpense> {
        val items = all(c)
        if (items.isEmpty()) return items
        val now = System.currentTimeMillis()
        save(c, items.map { if (it.sentAt == 0L) it.copy(sentAt = now) else it })
        return items
    }
}
