package io.github.aedev.flow.adminbridge

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Durable, append-only-until-ACK queue for consent revocations made while offline. */
object ConsentRevocationQueue {
    private const val PREFS = "prime_tube_consent_revocation_queue"
    private const val KEY = "pending"
    @Synchronized fun enqueue(context: Context, kind: String, epoch: String, eventId: String) {
        require(kind == "diagnostics" || kind == "push")
        require(epoch.isNotBlank() && epoch.length <= 32 && eventId.matches(Regex("^[A-Za-z0-9_-]{12,80}$")))
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = runCatching { JSONArray(p.getString(KEY, "[]")) }.getOrDefault(JSONArray())
        val exists = (0 until old.length()).any { i -> old.optJSONObject(i)?.let { it.optString("kind") == kind && it.optString("eventId") == eventId } == true }
        if (!exists) old.put(JSONObject().put("kind", kind).put("epoch", epoch).put("eventId", eventId).put("createdAt", System.currentTimeMillis()))
        check(p.edit().putString(KEY, old.toString()).commit())
    }
    fun pending(context: Context): List<JSONObject> {
        val a = runCatching { JSONArray(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]")) }.getOrDefault(JSONArray())
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }
    }
    @Synchronized fun acknowledge(context: Context, kind: String, eventId: String) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = runCatching { JSONArray(p.getString(KEY, "[]")) }.getOrDefault(JSONArray())
        val next = JSONArray()
        for (i in 0 until old.length()) {
            val item = old.optJSONObject(i) ?: continue
            if (item.optString("kind") != kind || item.optString("eventId") != eventId) next.put(item)
        }
        check(p.edit().putString(KEY, next.toString()).commit())
    }
}
