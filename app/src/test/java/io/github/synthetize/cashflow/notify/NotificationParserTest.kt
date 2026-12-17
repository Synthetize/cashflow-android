package io.github.synthetize.cashflow.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotificationParserTest {
    private fun p(pkg: String, title: String?, text: String?) = NotificationParser.parse(pkg, title, text)

    @Test fun amounts() {
        assertEquals(1250L, NotificationParser.toCents("12,50"))
        assertEquals(1250L, NotificationParser.toCents("12.50"))
        assertEquals(1250L, NotificationParser.toCents("12,5"))
        assertEquals(123456L, NotificationParser.toCents("1.234,56"))
        assertEquals(123456L, NotificationParser.toCents("1,234.56"))
        assertEquals(120000L, NotificationParser.toCents("1.200"))
        assertEquals(500L, NotificationParser.toCents("5"))
    }

    @Test fun bnlStyle() {
        val e = p("it.bnl.apps.banking", "BNL", "Pagamento di 12,50 EUR con carta *1234 presso ESSELUNGA SPA il 11/12/2026 alle 12:31")!!
        assertEquals(1250L, e.amountCents)
        assertEquals("Esselunga Spa", e.merchant)
        assertEquals("1234", e.last4)
    }

    @Test fun revolutStyle() {
        val e = p("com.revolut.revolut", "Esselunga", "Hai pagato 12,50 €")!!
        assertEquals(1250L, e.amountCents)
        assertEquals("Esselunga", e.merchant)
        val en = p("com.revolut.revolut", "Revolut", "You paid €8.40 at Starbucks")!!
        assertEquals(840L, en.amountCents)
        assertEquals("Starbucks", en.merchant)
    }

    @Test fun revolutRealSample() {
        // real Revolut notification (screenshot): title = shop, body with emoji and the balance after it
        val e = p("com.revolut.revolut", "Circle K Gas Station", "🚌 Paid €4.55 at Circle K Gas Station\nEUR Balance: €1,234.56")!!
        assertEquals(455L, e.amountCents)
        assertEquals("Circle K Gas Station", e.merchant)
        val it = p("com.revolut.revolut", "Esselunga", "🛒 Pagato 12,30 € presso Esselunga\nSaldo EUR: 1.234,56 €")!!
        assertEquals(1230L, it.amountCents)
        assertEquals("Esselunga", it.merchant)
    }

    @Test fun revolutItalianSample() {
        // real sample (Honor, December 2026): shop in the title, balance on the second line
        val e = p("com.revolut.revolut", "Amazon", "🛍 Hai speso 34,99 €\nSaldo di EUR: 657,59 €")!!
        assertEquals(3499L, e.amountCents)
        assertEquals("Amazon", e.merchant)
        // Android's Italian number format puts a no-break space (or a narrow one) before the €
        for (sp in listOf("\u00A0", "\u202F")) {
            val nb = p("com.revolut.revolut", "Amazon", "🛍 Hai speso 34,99${sp}€\nSaldo di EUR: 657,59${sp}€")
            assertEquals(3499L, nb?.amountCents)
        }
        assertEquals(123456L, p("com.revolut.revolut", "Amazon", "Hai speso 1\u202F234,56\u00A0€")?.amountCents)
    }

    @Test fun tradeRepublicStyle() {
        val e = p("de.traderepublic.app", "Lidl", "Hai speso 23,10 € con la tua carta")!!
        assertEquals(2310L, e.amountCents)
        assertEquals("Lidl", e.merchant)
        val de = p("de.traderepublic.app", "Kartenzahlung", "23,10 € bei REWE bezahlt")!!
        assertEquals("Rewe", de.merchant)
        // real sample (Honor, December 2026)
        val real = p("de.traderepublic.app", "Amazon", "Spesi 36,99 € presso Amazon.")!!
        assertEquals(3699L, real.amountCents)
        assertEquals("Amazon", real.merchant)
        // same text from an app that isn't in the known list
        assertEquals(3699L, p("com.example.bank", "Amazon", "Spesi 36,99 € presso Amazon.")!!.amountCents)
    }

    @Test fun paypalStyle() {
        val e = p("com.paypal.android.p2pmobile", "PayPal", "Hai pagato 9,99 € EUR a Netflix International B.V.")!!
        assertEquals(999L, e.amountCents)
        assertEquals("Netflix International B.V", e.merchant)
        val sent = p("com.paypal.android.p2pmobile", "PayPal", "Hai inviato 20,00 € a Mario Rossi")!!
        assertEquals("Mario Rossi", sent.merchant)
    }

    @Test fun walletStyle() {
        val e = p("com.google.android.apps.walletnfcrel", "Esselunga", "12,50 € con Visa •••• 1234")!!
        assertEquals(1250L, e.amountCents)
        assertEquals("Esselunga", e.merchant)
        assertEquals("1234", e.last4)
    }

    @Test fun genericBankWithoutShop() {
        val e = p("com.example.bank", "Nuovo movimento", "Addebito di 45,00 € sul tuo conto")!!
        assertEquals(4500L, e.amountCents)
        assertNull(e.merchant)
    }

    @Test fun notExpenses() {
        assertNull(p("com.revolut.revolut", "Revolut", "Hai ricevuto 50,00 € da Mario"))
        assertNull(p("com.paypal.android.p2pmobile", "PayPal", "Mario ti ha inviato 10,00 €"))
        assertNull(p("it.bnl.apps.banking", "BNL", "Il tuo codice per il pagamento di 12,50 € è 123456"))
        assertNull(p("com.example.shop", "Offerta", "Guadagna 5 € di cashback sul prossimo acquisto"))
        assertNull(p("com.whatsapp", "Mario", "Ti ho pagato 10 € per la pizza"))
        assertNull(p("com.example.bank", "Saldo", "Il tuo saldo è 1.250,00 €"))
        assertNull(p("com.revolut.revolut", "Revolut", "Pagamento di 12,00 € rifiutato"))
    }
}
