package com.wristdiscover.core.rss

import android.util.Xml
import com.wristdiscover.core.engine.InterestEngine
import com.wristdiscover.core.model.FeedItem
import com.wristdiscover.core.model.FeedOrigin
import com.wristdiscover.core.model.InterestProfile
import com.wristdiscover.core.model.LocaleEdition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class RssClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) {

    private val userAgent =
        "Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    suspend fun fetchPersonalizedCandidates(
        profile: InterestProfile,
        mirroredDiscoverItems: List<FeedItem> = emptyList(),
        maxTopicQueries: Int = 6
    ): List<FeedItem> = coroutineScope {
        val edition = profile.edition
        val topTopics = profile.topActiveTopics.take(maxTopicQueries).map { it.topic }

        val urls = buildList {
            // 1. Top Stories for user's edition
            add(googleNewsTopUrl(edition) to FeedOrigin.GOOGLE_NEWS_RSS)
            // 2. Dynamic Google News RSS queries for top trained topics
            for (topic in topTopics) {
                add(googleNewsSearchUrl(topic, edition) to FeedOrigin.GOOGLE_NEWS_RSS)
            }
            // 3. Any user-added custom RSS feeds
            for (custom in profile.customRssUrls) {
                val trimmed = custom.trim()
                if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                    add(trimmed to FeedOrigin.CUSTOM_RSS)
                }
            }
        }.distinctBy { it.first }

        val fetchedLists = urls.map { (url, origin) ->
            async(Dispatchers.IO) {
                runCatching { fetchFeed(url, origin) }.getOrDefault(emptyList())
            }
        }.awaitAll()

        val all = mutableListOf<FeedItem>()
        if (profile.mirrorDiscoverCards) {
            all.addAll(mirroredDiscoverItems)
        }
        fetchedLists.forEach { all.addAll(it) }
        all
    }

    suspend fun fetchFeed(
        url: String,
        origin: FeedOrigin = FeedOrigin.GOOGLE_NEWS_RSS
    ): List<FeedItem> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@withContext emptyList()
            val body = response.body?.string() ?: return@withContext emptyList()
            parseFeedXml(body, origin)
        }
    }

    fun parseFeedXml(xml: String, origin: FeedOrigin): List<FeedItem> {
        val items = mutableListOf<FeedItem>()
        runCatching {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(StringReader(xml))

            var eventType = parser.eventType
            var insideEntry = false
            var title = ""
            var link = ""
            var description = ""
            var pubDate = ""
            var source = ""
            var imageUrl = ""

            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name.lowercase(Locale.ROOT)
                        if (tag == "item" || tag == "entry") {
                            insideEntry = true
                            title = ""
                            link = ""
                            description = ""
                            pubDate = ""
                            source = ""
                            imageUrl = ""
                        } else if (insideEntry) {
                            when (tag) {
                                "title" -> title = parser.nextTextSafe()
                                "link" -> {
                                    val href = parser.getAttributeValue(null, "href")
                                    val text = parser.nextTextSafe()
                                    link = if (!href.isNullOrBlank()) href else text
                                }
                                "description", "summary", "content" -> {
                                    val text = parser.nextTextSafe()
                                    if (description.isBlank()) description = text
                                }
                                "pubdate", "published", "updated", "dc:date" -> {
                                    val text = parser.nextTextSafe()
                                    if (pubDate.isBlank()) pubDate = text
                                }
                                "source" -> source = parser.nextTextSafe()
                                "media:thumbnail", "media:content", "enclosure" -> {
                                    val u = parser.getAttributeValue(null, "url").orEmpty()
                                    val type = parser.getAttributeValue(null, "type").orEmpty()
                                    if (imageUrl.isBlank() && u.startsWith("http") &&
                                        (type.isBlank() || type.startsWith("image"))
                                    ) {
                                        imageUrl = u
                                    }
                                }
                            }
                        }
                    }

                    XmlPullParser.END_TAG -> {
                        val tag = parser.name.lowercase(Locale.ROOT)
                        if ((tag == "item" || tag == "entry") && insideEntry) {
                            insideEntry = false
                            val (cleanTitle, inferredSource) = splitTitleAndSource(title, source)
                            val cleanSummary = stripHtml(description)
                                .let { s ->
                                    if (inferredSource.isNotBlank() && s.endsWith(inferredSource)) {
                                        s.removeSuffix(inferredSource).trim().trimEnd('-', '–', '—')
                                    } else s
                                }
                                .take(280)

                            if (cleanTitle.length >= 4) {
                                val id = stableId(cleanTitle, link)
                                items.add(
                                    FeedItem(
                                        id = id,
                                        title = cleanTitle,
                                        url = link.trim(),
                                        source = inferredSource.ifBlank { extractDomain(link) },
                                        publishedAtMillis = parseDate(pubDate),
                                        summary = cleanSummary,
                                        imageUrl = imageUrl,
                                        origin = origin
                                    )
                                )
                            }
                        }
                    }
                }
                eventType = parser.next()
            }
        }
        return items.take(20)
    }

    /**
     * Fetches readable metadata/lead paragraphs when the user opens a story on their watch.
     */
    suspend fun fetchArticleExcerpt(url: String): String = withContext(Dispatchers.IO) {
        if (!url.startsWith("http")) return@withContext ""
        val targetUrl = if (ArticleMediaResolver.isGoogleNewsUrl(url)) {
            ArticleMediaResolver.resolve(url)?.finalUrl ?: url
        } else {
            url
        }
        runCatching {
            val request = Request.Builder()
                .url(targetUrl)
                .header("User-Agent", userAgent)
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext ""
                val html = response.body?.string()?.take(200_000) ?: return@withContext ""
                val doc = Jsoup.parse(html, targetUrl)

                val ogDesc = doc.selectFirst("meta[property=og:description]")?.attr("content")?.trim()
                val metaDesc = doc.selectFirst("meta[name=description]")?.attr("content")?.trim()
                val paragraphs = doc.select("article p, main p, p")
                    .map { it.text().trim() }
                    .filter { it.length >= 70 && !it.contains("cookie", ignoreCase = true) }
                    .take(4)

                val combined = if (paragraphs.isNotEmpty()) {
                    paragraphs.joinToString("\n\n")
                } else {
                    ogDesc ?: metaDesc.orEmpty()
                }
                combined.take(1600)
            }
        }.getOrDefault("")
    }

    private fun googleNewsTopUrl(edition: LocaleEdition): String =
        "https://news.google.com/rss?hl=${edition.hl}&gl=${edition.gl}&ceid=${edition.ceid}"

    private fun googleNewsSearchUrl(topic: String, edition: LocaleEdition): String {
        val q = URLEncoder.encode(topic, StandardCharsets.UTF_8.name())
        return "https://news.google.com/rss/search?q=$q&hl=${edition.hl}&gl=${edition.gl}&ceid=${edition.ceid}"
    }

    private fun splitTitleAndSource(rawTitle: String, explicitSource: String): Pair<String, String> {
        val title = rawTitle.trim().replace(Regex("\\s+"), " ")
        if (explicitSource.isNotBlank()) {
            val suffix = " - ${explicitSource.trim()}"
            return if (title.endsWith(suffix)) {
                title.removeSuffix(suffix).trim() to explicitSource.trim()
            } else {
                title to explicitSource.trim()
            }
        }
        val idx = title.lastIndexOf(" - ")
        return if (idx in 12 until title.length - 2) {
            title.substring(0, idx).trim() to title.substring(idx + 3).trim()
        } else {
            title to ""
        }
    }

    private fun stripHtml(raw: String): String {
        if (raw.isBlank()) return ""
        return runCatching { Jsoup.parse(raw).text().trim() }.getOrDefault(raw)
    }

    private fun extractDomain(url: String): String =
        runCatching {
            val host = java.net.URI(url).host.orEmpty()
            host.removePrefix("www.")
        }.getOrDefault("")

    private fun XmlPullParser.nextTextSafe(): String =
        runCatching { nextText().trim() }.getOrDefault("")

    private fun parseDate(raw: String): Long {
        if (raw.isBlank()) return System.currentTimeMillis()
        val formats = listOf(
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'"
        )
        for (pattern in formats) {
            runCatching {
                val sdf = SimpleDateFormat(pattern, Locale.US)
                sdf.timeZone = TimeZone.getTimeZone("UTC")
                val parsed = sdf.parse(raw.trim())
                if (parsed != null) return parsed.time
            }
        }
        return System.currentTimeMillis()
    }

    companion object {
        fun stableId(title: String, url: String): String {
            val key = InterestEngine.titleFingerprint(title).ifBlank { url }
            val bytes = MessageDigest.getInstance("SHA-1").digest(key.toByteArray(Charsets.UTF_8))
            return bytes.take(8).joinToString("") { "%02x".format(it) }
        }
    }
}
