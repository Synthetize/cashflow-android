package io.github.synthetize.cashflow.notify

import android.content.Context
import org.json.JSONArray

/**
 * Notifications already read, kept across restarts: the notifications still open in the tray are read again
 * every time the service (re)connects, and each payment must turn into one expense only.
 */
object SeenStore {
    private const val PREFS = "seen_notifications"
    private const val KEY = "keys"
    private const val MAX = 300

    fun key(pkg: String, postTime: Long, title: String?, text: String?) = "$pkg|$postTime|${(title + "|" + text).hashCode()}"

    /** true the first time this key is seen (and remembers it) */
    @Synchronized
    fun firstTime(c: Context, key: String): Boolean {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val list = runCatching { JSONArray(p.getString(KEY, "[]")) }.getOrElse { JSONArray() }
        for (i in 0 until list.length()) if (list.optString(i) == key) return false
        list.put(key)
        val out = JSONArray()
        for (i in maxOf(0, list.length() - MAX) until list.length()) out.put(list.optString(i))
        p.edit().putString(KEY, out.toString()).apply()
        return true
    }
}
