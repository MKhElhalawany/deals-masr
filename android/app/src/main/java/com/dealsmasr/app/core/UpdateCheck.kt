package com.dealsmasr.app.core

import android.content.Context
import com.dealsmasr.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * The APK customers install by hand doesn't update itself: once a day the app looks at the newest published build
 * and, when it is newer, the home screen shows «نسخة جديدة» with a download button. Store builds skip this.
 */
object UpdateCheck {
    private const val API = "https://api.github.com/repos/MKhElhalawany/deals-masr/releases/latest"

    /** download link of a newer build, or null */
    suspend fun newer(ctx: Context, maxAgeMs: Long = 10 * 60_000L): String? = withContext(Dispatchers.IO) {
        if (BuildConfig.BUILD_RUN <= 0 || !ctx.packageName.endsWith(".debug")) return@withContext null
        val p = ctx.getSharedPreferences("update_check", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        var run = p.getInt("latest_run", 0); var url = p.getString("latest_url", null)
        // looked again every time the app opens (at most every 10 minutes — GitHub allows 60 looks an hour)
        if (run <= BuildConfig.BUILD_RUN || now - p.getLong("checked", 0) > maxAgeMs) runCatching {
            val c = URL(API).openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 8000; c.setRequestProperty("Accept", "application/vnd.github+json")
            val o = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            run = Regex("^build-(\\d+)").find(o.optString("tag_name"))?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val assets = o.optJSONArray("assets")
            url = (0 until (assets?.length() ?: 0)).map { assets!!.getJSONObject(it) }
                .firstOrNull { it.optString("name").endsWith(".apk") }?.optString("browser_download_url")
            p.edit().putLong("checked", now).putInt("latest_run", run).putString("latest_url", url).apply()
        }
        if (run > BuildConfig.BUILD_RUN && !url.isNullOrBlank()) url else null
    }
}
