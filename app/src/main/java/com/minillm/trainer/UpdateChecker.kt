package com.minillm.trainer

import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** 一次 GitHub 发布的信息。 */
data class ReleaseInfo(
    val versionCode: Int,
    val versionName: String,
    val notes: String,
    val apkUrl: String
)

/**
 * 从 GitHub 核对版本并下载 APK。纯 HttpURLConnection，无第三方库。
 * 发布约定：tag_name 形如 "v28"（数字即 versionCode），assets 里放 APK。
 */
object UpdateChecker {

    private const val OWNER = "Morefux"
    private const val REPO = "MiniLLMTrainer"
    private const val API = "https://api.github.com/repos/$OWNER/$REPO/releases/latest"

    private const val UA =
        "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36"

    /** 拉取最新发布；网络失败或无发布返回 null。 */
    fun fetchLatestRelease(): ReleaseInfo? {
        return runCatching {
            val conn = (URL(API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Accept", "application/vnd.github+json")
                connectTimeout = 10000
                readTimeout = 10000
            }
            try {
                if (conn.responseCode != 200) return null
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                val obj = JSONObject(text)
                val tag = obj.optString("tag_name", "")
                val code = Regex("\\d+").find(tag)?.value?.toIntOrNull() ?: return null
                val name = obj.optString("name", tag)
                val body = obj.optString("body", "").trim()
                val arr = obj.optJSONArray("assets")
                var apkUrl = ""
                if (arr != null) for (i in 0 until arr.length()) {
                    val a = arr.getJSONObject(i)
                    val assetName = a.optString("name", "")
                    if (assetName.endsWith(".apk")) {
                        apkUrl = a.optString("browser_download_url", "")
                        break
                    }
                }
                if (apkUrl.isEmpty()) return null
                ReleaseInfo(code, name, body, apkUrl)
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    /**
     * 下载 APK 到缓存目录，onProgress 回调 0..100；返回下载好的文件，失败返回 null。
     */
    fun downloadApk(
        target: File,
        apkUrl: String,
        onProgress: (Int) -> Unit
    ): File? {
        return runCatching {
            var current = apkUrl
            var conn: HttpURLConnection
            // 手动跟随重定向（GitHub 下载会 302）
            repeat(6) {
                conn = (URL(current).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", UA)
                    connectTimeout = 15000
                    readTimeout = 30000
                    instanceFollowRedirects = true
                }
                try {
                    val code = conn.responseCode
                    if (code in 300..399) {
                        val loc = conn.getHeaderField("Location") ?: return null
                        current = if (loc.startsWith("http")) loc
                        else URL(URL(current), loc).toString()
                        return@repeat
                    }
                    if (code != 200) return null
                    val total = conn.contentLengthLong
                    target.outputStream().use { out ->
                        val buf = ByteArray(8192)
                        var read: Int
                        var done = 0L
                        var lastPercent = -1
                        while (conn.inputStream.read(buf).also { read = it } > 0) {
                            out.write(buf, 0, read)
                            done += read
                            if (total > 0) {
                                val percent = (done * 100 / total).toInt()
                                if (percent != lastPercent) {
                                    lastPercent = percent
                                    onProgress(percent)
                                }
                            }
                        }
                    }
                    onProgress(100)
                    return target
                } finally {
                    conn.disconnect()
                }
            }
            null
        }.getOrNull()
    }
}
