package com.wristdiscover.core.rss

import com.wristdiscover.core.model.FeedItem
import com.wristdiscover.core.model.FeedOrigin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class ResolvedArticleMedia(
    val finalUrl: String,
    val imageUrl: String
)

/**
 * Resolves opaque Google News RSS redirect links (news.google.com/rss/articles/...)
 * to the real publisher article URL and extracts the original og:image / twitter:image thumbnail.
 */
object ArticleMediaResolver {

    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private val sgRegex = Regex("""data-n-a-sg="([^"]+)"""")
    private val tsRegex = Regex("""data-n-a-ts="(\d+)"""")
    private val idRegex = Regex("""data-n-a-id="([^"]+)"""")
    private val gartUrlRegex = Regex("""garturlres\\",\\"(https?://[^\\"]+)""")

    private val cache = ConcurrentHashMap<String, ResolvedArticleMedia>()

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    private val ignoredImageSubstrings = listOf(
        "J6_coFbogxhRI9iM864NL_liGXvsQp2AupsKei7z0cNNfD", // generic Google News logo
        "google.com/images",
        "gstatic.com/images",
        "favicon",
        "sprite",
        "1x1",
        "pixel.gif",
        "blank.gif",
        "logo-default"
    )

    suspend fun enrichItems(
        items: List<FeedItem>,
        maxToResolve: Int = 18,
        concurrency: Int = 4,
        onProgress: (suspend (List<FeedItem>) -> Unit)? = null
    ): List<FeedItem> = coroutineScope {
        val semaphore = Semaphore(concurrency)
        val targets = items.take(maxToResolve)
        val updated = items.toMutableList()

        val resolved = targets.mapIndexed { index, item ->
            async(Dispatchers.IO) {
                if (item.imageUrl.isNotBlank() && !isGoogleNewsUrl(item.url)) {
                    return@async index to item
                }
                semaphore.withPermit {
                    val media = resolveForItem(item)
                    if (media == null) {
                        index to item
                    } else {
                        val nextUrl = if (media.finalUrl.startsWith("http")) media.finalUrl else item.url
                        val nextImg = item.imageUrl.ifBlank { media.imageUrl }
                        index to item.copy(url = nextUrl, imageUrl = nextImg)
                    }
                }
            }
        }.awaitAll()

        resolved.forEach { (idx, newItem) ->
            updated[idx] = newItem
        }
        onProgress?.invoke(updated)
        updated
    }

    suspend fun resolveForItem(item: FeedItem): ResolvedArticleMedia? {
        // Discover mirror items may not have a URL yet; search Google News RSS by headline
        val sourceUrl = if (item.hasDirectUrl) {
            item.url
        } else if (item.origin == FeedOrigin.DISCOVER_MIRROR && item.title.length >= 12) {
            findGoogleNewsLinkByTitle(item.title) ?: return null
        } else {
            return null
        }
        return resolve(sourceUrl)
    }

    suspend fun resolve(rawUrl: String): ResolvedArticleMedia? = withContext(Dispatchers.IO) {
        if (!rawUrl.startsWith("http")) return@withContext null
        cache[rawUrl]?.let { return@withContext it }

        val realUrl = if (isGoogleNewsUrl(rawUrl)) {
            decodeGoogleNewsUrl(rawUrl) ?: rawUrl
        } else {
            rawUrl
        }

        val imageUrl = if (!isGoogleNewsUrl(realUrl)) {
            extractOgImage(realUrl).orEmpty()
        } else {
            ""
        }

        val result = ResolvedArticleMedia(finalUrl = realUrl, imageUrl = imageUrl)
        if (imageUrl.isNotBlank() || !isGoogleNewsUrl(realUrl)) {
            cache[rawUrl] = result
        }
        result
    }

    fun isGoogleNewsUrl(url: String): Boolean =
        url.contains("news.google.com/rss/articles/") || url.contains("news.google.com/articles/")

    private fun decodeGoogleNewsUrl(gNewsUrl: String): String? = runCatching {
        val pageReq = Request.Builder()
            .url(gNewsUrl)
            .header("User-Agent", USER_AGENT)
            .build()
        val html = client.newCall(pageReq).execute().use { resp ->
            if (!resp.isSuccessful) return null
            // Direct redirect case
            val landed = resp.request.url.toString()
            if (!isGoogleNewsUrl(landed) && landed.startsWith("http")) return landed
            resp.body?.string().orEmpty()
        }

        val sg = sgRegex.find(html)?.groupValues?.get(1) ?: return null
        val ts = tsRegex.find(html)?.groupValues?.get(1) ?: return null
        val id = idRegex.find(html)?.groupValues?.get(1) ?: return null

        val inner = """["garturlreq",[["X","X",["X","X"],null,null,1,1,"US:en",null,1,null,null,null,null,null,0,1],"X","X",1,[1,1,1],1,1,null,0,0,null,0],"$id",$ts,"$sg"]"""
        val escapedInner = inner.replace("\\", "\\\\").replace("\"", "\\\"")
        val fReq = """[[["Fbv4je","$escapedInner",null,"generic"]]]"""

        val batchReq = Request.Builder()
            .url("https://news.google.com/_/DotsSplashUi/data/batchexecute")
            .header("User-Agent", USER_AGENT)
            .header("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8")
            .post(FormBody.Builder().add("f.req", fReq).build())
            .build()

        val respBody = client.newCall(batchReq).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.body?.string().orEmpty()
        }

        val regexMatch = gartUrlRegex.find(respBody)?.groupValues?.get(1)
        if (!regexMatch.isNullOrBlank()) {
            return regexMatch.replace("\\u003d", "=").replace("\\u0026", "&")
        }

        // Fallback JSON parse if escaping format shifts
        val jsonStart = respBody.indexOf("[[")
        if (jsonStart >= 0) {
            val arr = json.parseToJsonElement(respBody.substring(jsonStart).trim()).jsonArray
            val payloadStr = arr[0].jsonArray[2].jsonPrimitive.content
            val innerArr = json.parseToJsonElement(payloadStr).jsonArray
            val decoded = innerArr[1].jsonPrimitive.content
            if (decoded.startsWith("http")) return decoded
        }
        null
    }.getOrNull()

    private fun extractOgImage(articleUrl: String): String? = runCatching {
        val req = Request.Builder()
            .url(articleUrl)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml")
            .build()

        val html = client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            // Read up to 160 KB (meta tags are always in <head>)
            resp.body?.byteStream()?.use { stream ->
                val buffer = ByteArray(160_000)
                var total = 0
                while (total < buffer.size) {
                    val read = stream.read(buffer, total, buffer.size - total)
                    if (read <= 0) break
                    total += read
                    val partial = String(buffer, 0, total, Charsets.UTF_8)
                    if (partial.contains("</head>", ignoreCase = true)) {
                        return@use partial
                    }
                }
                String(buffer, 0, total, Charsets.UTF_8)
            }.orEmpty()
        }

        val doc = Jsoup.parse(html, articleUrl)
        val candidates = listOfNotNull(
            doc.selectFirst("meta[property=og:image:secure_url]")?.attr("abs:content"),
            doc.selectFirst("meta[property=og:image]")?.attr("abs:content"),
            doc.selectFirst("meta[name=twitter:image]")?.attr("abs:content"),
            doc.selectFirst("meta[name=twitter:image:src]")?.attr("abs:content"),
            doc.selectFirst("meta[property=og:image]")?.attr("content"),
            doc.selectFirst("meta[name=twitter:image]")?.attr("content")
        )

        for (raw in candidates) {
            val resolved = resolveAbsoluteUrl(articleUrl, raw.trim()) ?: continue
            if (isUsableImageUrl(resolved)) return resolved
        }
        null
    }.getOrNull()

    private fun findGoogleNewsLinkByTitle(title: String): String? = runCatching {
        val q = URLEncoder.encode(title.take(80), StandardCharsets.UTF_8.name())
        val rssUrl = "https://news.google.com/rss/search?q=$q&hl=en-US&gl=US&ceid=US:en"
        val req = Request.Builder().url(rssUrl).header("User-Agent", USER_AGENT).build()
        val xml = client.newCall(req).execute().use { it.body?.string().orEmpty() }
        Regex("<item>.*?<link>(https://news\\.google\\.com/rss/articles/[^<]+)</link>", RegexOption.DOT_MATCHES_ALL)
            .find(xml)?.groupValues?.get(1)
    }.getOrNull()

    private fun resolveAbsoluteUrl(base: String, raw: String): String? {
        if (raw.isBlank()) return null
        return when {
            raw.startsWith("https://") || raw.startsWith("http://") -> raw
            raw.startsWith("//") -> "https:$raw"
            else -> runCatching { URI(base).resolve(raw).toString() }.getOrNull()
        }
    }

    private fun isUsableImageUrl(url: String): Boolean {
        if (!url.startsWith("http")) return false
        val lower = url.lowercase()
        if (ignoredImageSubstrings.any { lower.contains(it.lowercase()) }) return false
        if (lower.endsWith(".svg") || lower.endsWith(".ico")) return false
        return true
    }
}
