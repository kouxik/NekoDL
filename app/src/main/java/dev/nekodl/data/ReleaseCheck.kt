package dev.nekodl

import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

/** User initiated only. No token, device identifier, download history or installed version is sent. */
suspend fun checkLatestRelease(): UpdateResult = withContext(Dispatchers.IO) {
    val url = URL("https://api.github.com/repos/kouxik/NekoDL/releases/latest")
    val request = url.openConnection() as HttpsURLConnection
    try {
        request.connectTimeout = 5000
        request.readTimeout = 6000
        request.instanceFollowRedirects = false
        request.useCaches = false
        request.setRequestProperty("Accept", "application/vnd.github+json")
        request.setRequestProperty("User-Agent", "NekoDL-Android")
        when (request.responseCode) {
            404 -> UpdateResult.Unlisted
            403, 429 -> UpdateResult.Limited
            200 -> {
                val body = request.inputStream.use { it.readLimited(512 * 1024) }
                val info = JSONObject(body.toString(Charsets.UTF_8))
                if (info.getBoolean("draft") || info.getBoolean("prerelease")) UpdateResult.Unlisted
                else compareRelease(BuildConfig.VERSION_NAME, info.getString("tag_name"))
            }
            else -> UpdateResult.Failed
        }
    } catch (_: IOException) {
        UpdateResult.Failed
    } catch (_: JSONException) {
        UpdateResult.Failed
    } finally {
        request.disconnect()
    }
}
