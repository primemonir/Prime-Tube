package io.github.aedev.flow.innertube

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * YouTube TV device-code sign-in (hybrid playback, same method as MM Tube):
 * Prime Tube works signed-out first; sign-in is only the fallback when
 * YouTube's bot check blocks the network. The user confirms a short code at
 * youtube.com/activate; no password ever touches the app. Tokens live only
 * in app-private storage and are sent only to Google endpoints.
 */
object YouTubeAuth {
    private const val CLIENT_ID = "861556708454-d6dlm3lh05idd8npek18k6be8ba3oc68.apps.googleusercontent.com"
    private const val CLIENT_SECRET = "SboVhoG9s0rNafixCSGGKXAT"
    private const val SCOPE = "https://www.googleapis.com/auth/youtube-paid-content"
    private const val DEVICE_URL = "https://www.youtube.com/o/oauth2/device/code"
    private const val TOKEN_URL = "https://oauth2.googleapis.com/token"
    private const val PREFS = "youtube_auth"

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs?.getString("cookie", null)?.takeIf { it.isNotEmpty() }?.let { YouTube.cookie = it }
    }

    val hasCookie: Boolean
        get() = !prefs?.getString("cookie", null).isNullOrEmpty()

    /** Direct Google sign-in (WebView): store the captured youtube.com cookie. */
    fun saveCookie(raw: String): Boolean {
        val map = raw.split(";").mapNotNull {
            val i = it.indexOf('='); if (i <= 0) null else it.substring(0, i).trim() to it.substring(i + 1).trim()
        }.toMap()
        val sapisid = map["SAPISID"] ?: map["__Secure-3PAPISID"] ?: return false
        val cookie = if ("SAPISID" in map) raw else "$raw; SAPISID=$sapisid"
        prefs?.edit()?.putString("cookie", cookie)?.apply()
        YouTube.cookie = cookie
        return true
    }

    val isSignedIn: Boolean
        get() = hasCookie ||
            !prefs?.getString("refresh_token", null).isNullOrEmpty() ||
            !prefs?.getString("access_token", null).isNullOrEmpty()

    data class DeviceCode(val deviceCode: String, val userCode: String, val verificationUrl: String, val intervalSec: Int)

    suspend fun requestDeviceCode(): DeviceCode = withContext(Dispatchers.IO) {
        val r = postForm(DEVICE_URL, "client_id=" + enc(CLIENT_ID) + "&scope=" + enc(SCOPE))
        val d = DeviceCode(
            r.optString("device_code"),
            r.optString("user_code"),
            r.optString("verification_url", "https://www.youtube.com/activate"),
            maxOf(3, r.optInt("interval", 5)),
        )
        check(d.deviceCode.isNotEmpty() && d.userCode.isNotEmpty()) { "Could not get a sign-in code" }
        d
    }

    /** Poll once. True when tokens are stored; throws with the OAuth error name otherwise. */
    suspend fun pollOnce(deviceCode: String): Boolean = withContext(Dispatchers.IO) {
        val r = postForm(
            TOKEN_URL,
            "client_id=" + enc(CLIENT_ID) + "&client_secret=" + enc(CLIENT_SECRET) +
                "&device_code=" + enc(deviceCode) +
                "&grant_type=" + enc("urn:ietf:params:oauth:grant-type:device_code"),
        )
        val err = r.optString("error")
        if (err.isNotEmpty()) throw IllegalStateException(err)
        val access = r.optString("access_token")
        if (access.isEmpty()) throw IllegalStateException("authorization_pending")
        store(access, r.optString("refresh_token"), r.optLong("expires_in", 3600))
        true
    }

    /** Valid access token, refreshing when expired. Null when signed out or refresh fails. */
    suspend fun accessToken(): String? = withContext(Dispatchers.IO) {
        val p = prefs ?: return@withContext null
        val access = p.getString("access_token", null)
        if (!access.isNullOrEmpty() && System.currentTimeMillis() < p.getLong("expiry", 0) - 60_000) {
            return@withContext access
        }
        val refresh = p.getString("refresh_token", null)
        if (refresh.isNullOrEmpty()) return@withContext null
        runCatching {
            val r = postForm(
                TOKEN_URL,
                "client_id=" + enc(CLIENT_ID) + "&client_secret=" + enc(CLIENT_SECRET) +
                    "&refresh_token=" + enc(refresh) + "&grant_type=refresh_token",
            )
            val fresh = r.optString("access_token")
            if (fresh.isEmpty()) return@withContext null
            store(fresh, r.optString("refresh_token"), r.optLong("expires_in", 3600))
            fresh
        }.getOrNull()
    }

    fun signOut() {
        prefs?.edit()?.clear()?.apply()
        YouTube.bearerToken = null
        YouTube.cookie = null
    }

    private fun store(access: String, refresh: String, expiresInSec: Long) {
        val e = prefs?.edit() ?: return
        e.putString("access_token", access)
        if (refresh.isNotEmpty()) e.putString("refresh_token", refresh)
        e.putLong("expiry", System.currentTimeMillis() + expiresInSec * 1000)
        e.apply()
        YouTube.bearerToken = access
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun postForm(url: String, body: String): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 18_000
        c.requestMethod = "POST"
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val stream = if (c.responseCode in 200..299) c.inputStream else c.errorStream
        val text = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
        return JSONObject(text)
    }
}
