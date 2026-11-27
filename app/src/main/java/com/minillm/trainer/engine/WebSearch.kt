package com.minillm.trainer.engine

import android.text.Html
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.Charset

/** 一条搜索结果。 */
data class SearchResult(val title: String, val url: String, val snippet: String)

/**
 * 联网搜索：纯 Kotlin + HttpURLConnection，无需第三方库、无需 API key。
 * 原生请求不受浏览器同源策略限制，因此不需要 CORS 代理即可直接访问。
 * 国内网络优先用必应中国版，失败时用百度兜底；再抓取结果页正文。
 */
object WebSearch {

    private const val UA =
        "Mozilla/5.0 (Linux; Android 10; AGM3-W09HN) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"

    /** 搜索：先提取关键词，再必应 → 百度，任一成功即返回；都失败返回空列表。 */
    fun search(rawQuery: String, maxResults: Int = 5): List<SearchResult> {
        val query = Keywords.extract(rawQuery)
        val bing = runCatching { searchBing(query, maxResults) }.getOrDefault(emptyList())
        if (bing.isNotEmpty()) return bing
        return runCatching { searchBaidu(query, maxResults) }.getOrDefault(emptyList())
    }

    private fun clean(s: String?): String =
        Html.fromHtml(s ?: "", Html.FROM_HTML_MODE_COMPACT).toString().trim()

    private fun searchBing(query: String, maxResults: Int): List<SearchResult> {
        val url = "https://cn.bing.com/search?q=" + enc(query) + "&setlang=zh-CN&mkt=zh-CN"
        val html = httpGetString(url)
        val out = ArrayList<SearchResult>()
        for (blk in html.split("<li class=\"b_algo\"").drop(1)) {
            val a = Regex("<a[^>]+href=\"(http[^\"]+)\"").find(blk) ?: continue
            val h2 = Regex("<h2[^>]*>(.*?)</h2>", RegexOption.DOT_MATCHES_ALL).find(blk)
            val p = Regex(
                "<p class=\"b_lineclamp[^\"]*\"[^>]*>(.*?)</p>",
                RegexOption.DOT_MATCHES_ALL
            ).find(blk)
            val title = clean(h2?.groupValues?.get(1))
            val snip = clean(p?.groupValues?.get(1))
            if (title.isNotEmpty()) {
                out.add(SearchResult(title, a.groupValues[1], snip))
                if (out.size >= maxResults) break
            }
        }
        return out
    }

    private fun searchBaidu(query: String, maxResults: Int): List<SearchResult> {
        val url = "https://www.baidu.com/s?wd=" + enc(query)
        val html = httpGetString(url)
        val out = ArrayList<SearchResult>()
        // 每个结果容器含 c-container；在块内找 h3 链接与摘要
        for (blk in html.split("c-container").drop(1)) {
            val h3 = Regex(
                "<h3[^>]*>(.*?)</h3>",
                RegexOption.DOT_MATCHES_ALL
            ).find(blk) ?: continue
            val a = Regex("<a[^>]+href=\"([^\"]+)\"").find(h3.groupValues[1]) ?: continue
            val title = clean(h3.groupValues[1])
            // 摘要：块内 content-right 或普通 span，宽松取第一个较长文本
            val snip = clean(
                Regex(
                    "<span[^>]*class=\"[^\"]*content-right[^\"]*\"[^>]*>(.*?)</span>",
                    RegexOption.DOT_MATCHES_ALL
                ).find(blk)?.groupValues?.get(1)
            )
            if (title.isNotEmpty()) {
                out.add(SearchResult(title, a.groupValues[1], snip))
                if (out.size >= maxResults) break
            }
        }
        return out
    }

    /** 抓取一个网页并提取正文纯文本，最多 maxChars 字符；失败自动重试一次。 */
    fun fetchText(url: String, maxChars: Int = 1200): String {
        repeat(2) { attempt ->
            val text = runCatching {
                val html = httpGetString(url)
                if (html.isEmpty()) return@runCatching ""
                var h = html
                // 去掉不相关块
                h = Regex("(?is)<(script|style|head|noscript|footer|nav|aside)\\b.*?</\\1>").replace(h, " ")
                // 块级元素转换行
                h = Regex("(?i)</?(p|div|br|li|h[1-6]|tr|section|article)[^>]*>").replace(h, "\n")
                h = h.replace(Regex("<[^>]+>"), "")
                h = Html.fromHtml(h, Html.FROM_HTML_MODE_COMPACT).toString()
                h.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }
                    .joinToString("\n").take(maxChars)
            }.getOrDefault("")
            if (text.isNotEmpty() || attempt == 1) return text
        }
        return ""
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    /** 发起 GET，自动跟随重定向、处理字符编码，返回解码后的字符串。 */
    private fun httpGetString(startUrl: String): String {
        var current = startUrl
        repeat(6) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9")
                connectTimeout = 12000
                readTimeout = 12000
                instanceFollowRedirects = true
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location") ?: return ""
                    current = if (loc.startsWith("http")) loc else URL(URL(current), loc).toString()
                    return@repeat
                }
                val bytes = (if (code >= 400) conn.errorStream else conn.inputStream)
                    ?.use { it.readBytes() } ?: return ""
                val charset = detectCharset(conn.contentType, bytes)
                return String(bytes, charset)
            } finally {
                conn.disconnect()
            }
        }
        return ""
    }

    /**
     * 抽取式总结：不依赖模型，从网页正文与搜索摘要中挑最相关的几句，
     * 去重、过滤残句后按原文顺序拼接成通顺回答。
     */
    fun summarize(
        question: String,
        rawText: String,
        snippets: List<String>,
        topK: Int = 5
    ): String {
        val sents = KnowledgeBase.splitSentences(rawText).toMutableList()
        for (sn in snippets) {
            val s = sn.trim()
            if (s.length >= 8) sents.add(s)
        }
        if (sents.isEmpty()) return ""

        // 评分并过滤：阈值放宽到 0.10，丢掉过短的残句
        val scored = sents.map { it to KnowledgeBase.score(question, it) }
            .filter { it.second >= 0.10 && it.first.trim().length >= 8 }
            .sortedByDescending { it.second }
        if (scored.isEmpty()) return ""

        // 去重：内容字符重叠超过 60% 的句子，只留评分更高的那条
        val picked = ArrayList<Pair<String, Double>>()
        outer@ for (cand in scored) {
            val candChars = cand.first.toHashSet()
            for (p in picked) {
                val common = candChars.count { it in p.first.toHashSet() }
                val overlap = common.toDouble() / minOf(candChars.size, p.first.toHashSet().size)
                if (overlap > 0.6) continue@outer
            }
            picked.add(cand)
            if (picked.size >= topK) break
        }
        if (picked.isEmpty()) return ""

        // 按原文出现顺序拼接，保证读起来连贯
        return picked.sortedBy { sents.indexOf(it.first) }
            .joinToString("") { it.first }
    }

    /** 先看响应头，再看 HTML meta，最后默认 UTF-8。 */
    private fun detectCharset(contentType: String?, bytes: ByteArray): Charset {
        val header = contentType?.let {
            Regex("(?i)charset=([\\w-]+)").find(it)?.groupValues?.get(1)
        }
        val head = runCatching {
            String(bytes, 0, minOf(bytes.size, 2048), Charsets.UTF_8)
        }.getOrNull()
        val meta = head?.let {
            Regex("(?i)charset=[\"']?([\\w-]+)").find(it)?.groupValues?.get(1)
        }
        val name = header ?: meta
        return runCatching { Charset.forName(name) }.getOrElse { Charsets.UTF_8 }
    }
}
