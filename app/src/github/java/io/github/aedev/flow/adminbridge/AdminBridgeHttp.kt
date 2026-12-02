package io.github.aedev.flow.adminbridge

import io.github.aedev.flow.BuildConfig
import okhttp3.HttpUrl.Companion.toHttpUrl
import android.content.Context
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Authenticated transport shared by Android Admin bridge workers. */
internal object AdminBridgeHttp {
    private val client by lazy { OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build() }
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    fun request(context: Context, path: String, method: String = "GET", body: JSONObject? = null, query: Map<String, String> = emptyMap()): Pair<Int, JSONObject?> {
        require(AdminBridgePolicy.isAllowedApiBaseUrl(BuildConfig.PRIME_TUBE_ADMIN_API_BASE_URL))
        val base = BuildConfig.PRIME_TUBE_ADMIN_API_BASE_URL.trimEnd('/') + "/.netlify/functions/" + path
        val builder = base.toHttpUrl().newBuilder()
        query.forEach { (key, value) -> builder.addQueryParameter(key, value) }
        val request = Request.Builder().url(builder.build())
            .header("Authorization", "Bearer ${PrimeTubeFirebase.authToken(context)}")
            .header("X-Firebase-AppCheck", PrimeTubeFirebase.appCheckToken(context))
            .header("Accept", "application/json")
            .method(method, if (method == "GET") null else (body ?: JSONObject()).toString().toRequestBody(jsonType))
            .build()
        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            val parsed = runCatching { JSONObject(raw) }.getOrNull()
            return response.code to parsed
        }
    }
}
