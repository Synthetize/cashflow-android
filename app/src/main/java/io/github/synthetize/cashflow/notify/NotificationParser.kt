package io.github.synthetize.cashflow.notify

import java.util.Locale

/** An expense found in a notification (amount in cents). */
data class ParsedExpense(
    val amountCents: Long,
    val merchant: String?,
    val last4: String?,
)

/** Payment apps the parser knows by name. Any other app goes through the generic rules. */
object KnownApps {
    data class App(val label: String, val wallet: Boolean = false)

    val apps: Map<String, App> = mapOf(
        "it.bnl.apps.banking" to App("BNL"),
        "it.bnl.apps.enterprise.hellobank" to App("Hello bank!"),
        "it.bnl.apps.enterprise.bnlpay" to App("BNL Pay"),
        "com.revolut.revolut" to App("Revolut"),
        "de.traderepublic.app" to App("Trade Republic"),
        "com.paypal.android.p2pmobile" to App("PayPal"),
        // Google Wallet: "Esselunga" / "12,50 € con Visa •••• 1234" (no payment word at all)
        "com.google.android.apps.walletnfcrel" to App("Google Wallet", wallet = true),
        "com.samsung.android.spay" to App("Samsung Wallet", wallet = true),
    )

    /** Apps whose notifications are never payments of the user (chats, mail, social): "ti mando 10€" is not a payment. */
    val ignored: Set<String> = setOf(
        "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.thoughtcrime.securesms",
        "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms",
        "com.google.android.gm", "com.microsoft.office.outlook", "com.instagram.android",
        "com.facebook.katana", "com.facebook.orca", "com.discord", "com.snapchat.android",
        "com.twitter.android", "com.reddit.frontpage", "com.linkedin.android", "com.android.chrome",
        "com.google.android.youtube", "com.android.systemui", "android",
    )
}

/**
 * Reads amount, shop and last card digits from the text of a payment notification.
 * Generic rules for any bank (Italian, English, German wording), so a new bank works at least for amount and
 * shop without its own rules.
 */
object NotificationParser {

    private const val NUM = """\d{1,3}(?:[.\s'’]\d{3})+(?:[.,]\d{1,2})?|\d+(?:[.,]\d{1,2})?"""
    private val amountBefore = Regex("""(?:€|EUR|eur)\s?-?\s?($NUM)(?![\d])""")
    private val amountAfter = Regex("""(?<![\d.,])-?($NUM)\s?(?:€|EUR\b|eur\b|euro\b)""", RegexOption.IGNORE_CASE)

    /** a payment made by the user */
    private val outgoing = Regex(
        """pagat|pagament|addebit|acquist|\bspes[oaie]\b|transazion|operazione con carta|prelev|hai inviato|inviato a|""" +
            """\bpaid\b|payment|purchase|\bspent\b|charged|card transaction|you sent|sent to|withdraw|""" +
            """bezahlt|zahlung|kartenzahlung|abgebucht|ausgegeben|gesendet|""" +
            """\bcon (?:la )?carta\b|\bwith (?:your )?card\b""",
        RegexOption.IGNORE_CASE,
    )

    /** money coming in, codes, sign-ins, offers: not an expense */
    private val notExpense = Regex(
        """ricevut|accredit|hai ricevuto|ti ha inviato|rimbors|\breceived\b|refund|sent you|has sent|erhalten|gutschrift|erstattung|""" +
            """\bcodice\b|\bcode\b|\botp\b|password|\bpin\b|accesso|login|sign.?in|anmeld|""" +
            """cashback|guadagna|vinci|offerta|promo|sconto|\bearn\b|\bwin\b|rifiutat|declined|non riuscit|failed|abgelehnt""",
        RegexOption.IGNORE_CASE,
    )

    private val last4Re = Regex(
        """(?:\*{1,4}|•{1,4}|·{2,4}|\.{3,4}|x{2,4}|X{2,4}|carta|card|karte|termina(?:nte)?\s+(?:in|con|per)|ending(?:\s+in)?|endet\s+auf|finale)\s*:?\s*(\d{4})\b""",
        RegexOption.IGNORE_CASE,
    )

    // "presso ESSELUNGA", "at Amazon", "bei Lidl" first; then the more ambiguous "a / da / to / su / an"
    private val merchantStrong = Regex("""(?:\bpresso|\bat|\bbei|\besercente:?|\bmerchant:?)\s+(.+)""", RegexOption.IGNORE_CASE)
    private val merchantWeak = Regex("""(?:\ba|\bda|\bto|\bsu|\ban|\bverso|\bfor)\s+(.+)""", RegexOption.IGNORE_CASE)
    private val merchantCut = Regex(
        """\s+(?:con|il|alle|del|in data|tramite|with|on|using|via|mit|am|um|per un|for a|bezahlt|gezahlt|pagat[oa]|paid|addebitat[oa]|abgebucht)\b.*$|""" +
            """\s*[,;!|(\n].*$|\.\s.*$|\.$|\s+\d{1,2}[/.-]\d{1,2}(?:[/.-]\d{2,4})?.*$|\s+(?:€|EUR\b).*$""",
        RegexOption.IGNORE_CASE,
    )
    private val genericWords = Regex(
        """^(?:la tua |your |deine |il tuo )?(?:carta|card|karte|conto|account|konto|pagamento|payment|zahlung|notifica|transazione|transaction|acquisto|purchase|spesa|nuovo movimento|movimento|addebito|operazione|paypal|revolut|bnl|trade republic|google wallet|wallet|euro|eur)\b.*""",
        RegexOption.IGNORE_CASE,
    )

    fun parse(packageName: String, title: String?, text: String?): ParsedExpense? {
        if (packageName in KnownApps.ignored) return null
        val known = KnownApps.apps[packageName]
        val t = spaces(title).trim()
        val body = spaces(text).trim()
        val all = "$t\n$body"
        if (notExpense.containsMatchIn(all)) return null
        val amount = findAmount(body) ?: findAmount(t) ?: return null
        if (amount <= 0) return null
        // generic apps must say it's a payment; known wallet apps never do
        if (known?.wallet != true && !outgoing.containsMatchIn(all)) return null
        return ParsedExpense(amount, findMerchant(t, body, known), last4Re.find(all)?.groupValues?.get(1))
    }

    /** no-break and narrow spaces (Android's Italian/French number format: "34,99 €") count as spaces */
    private fun spaces(s: String?) = s.orEmpty().replace(Regex("""[\u00A0\u2007\u202F]"""), " ")

    fun findAmount(s: String): Long? {
        val m = amountBefore.find(s) ?: amountAfter.find(s) ?: return null
        return toCents(m.groupValues[1])
    }

    /** "1.234,56" / "1,234.56" / "12,5" / "12.50" / "1 234" → cents */
    fun toCents(raw: String): Long? {
        var s = raw.replace(Regex("""[\s'’]"""), "")
        val lastDot = s.lastIndexOf('.')
        val lastComma = s.lastIndexOf(',')
        val dec = maxOf(lastDot, lastComma)
        s = if (dec >= 0 && s.length - dec - 1 in 1..2) {
            s.substring(0, dec).replace(".", "").replace(",", "") + "." + s.substring(dec + 1)
        } else {
            s.replace(".", "").replace(",", "")
        }
        val v = s.toBigDecimalOrNull() ?: return null
        return v.movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).toLong()
    }

    private fun clean(raw: String?): String? {
        var s = raw?.replace(merchantCut, "")?.trim()?.trim('"', '\'', '“', '”', '.', ':', '-', ' ') ?: return null
        s = s.replace(Regex("""\s+"""), " ")
        if (s.length < 2 || !s.any { it.isLetter() }) return null
        if (findAmount(s) != null) return null
        if (genericWords.matches(s)) return null
        if (Regex("""^\d""").containsMatchIn(s)) return null
        return prettify(s.take(40).trim())
    }

    /** "ESSELUNGA SPA" → "Esselunga Spa"; mixed case stays as written */
    private fun prettify(s: String): String =
        if (s.any { it.isLowerCase() }) s
        else s.lowercase(Locale.ITALIAN).split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.titlecase(Locale.ITALIAN) } }

    private fun findMerchant(title: String, body: String, known: KnownApps.App?): String? {
        for (src in listOf(body, title)) {
            merchantStrong.find(src)?.let { m -> clean(m.groupValues[1])?.let { return it } }
        }
        // wallet apps and many banks put the shop in the title
        val titleOk = title.isNotBlank() && !title.equals(known?.label, ignoreCase = true) && findAmount(title) == null
        if (known?.wallet == true && titleOk) clean(title)?.let { return it }
        for (src in listOf(body, title)) {
            // only after the amount: "Hai pagato 12 € a Netflix", not "Pagamento a rate di…"
            val amt = (amountBefore.find(src) ?: amountAfter.find(src))
            val tail = if (amt != null) src.substring(amt.range.last + 1) else src
            merchantWeak.find(tail)?.let { m -> clean(m.groupValues[1])?.let { return it } }
        }
        if (titleOk) clean(title)?.let { return it }
        return null
    }
}
