package com.wristdiscover.mobile.trainer

import com.wristdiscover.core.engine.InterestEngine
import com.wristdiscover.core.model.InterestProfile
import com.wristdiscover.core.model.SignalSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class YouTubeImportResult(
    val updatedProfile: InterestProfile,
    val subscriptionsCount: Int,
    val likedVideosCount: Int,
    val error: String? = null
)

/**
 * Uses the official YouTube Data API v3 (youtube.readonly scope) with a user-provided
 * OAuth access token to import Subscriptions and Liked Videos.
 * (Google deprecated the Watch History REST endpoint, so full watch/search history
 * is handled via local Google Takeout JSON import instead.)
 */
class YouTubeApiClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun importPersonalSignals(
        profile: InterestProfile,
        accessToken: String
    ): YouTubeImportResult = withContext(Dispatchers.IO) {
        val token = accessToken.trim()
        if (token.isBlank()) {
            return@withContext YouTubeImportResult(profile, 0, 0, "Paste a valid OAuth access token (youtube.readonly).")
        }

        var current = profile
        var subsCount = 0
        var likedCount = 0

        val subsResult = fetchJson(
            "https://www.googleapis.com/youtube/v3/subscriptions?part=snippet&mine=true&maxResults=50",
            token
        )
        if (subsResult.isFailure) {
            return@withContext YouTubeImportResult(
                profile,
                0,
                0,
                "YouTube API error: ${subsResult.exceptionOrNull()?.message}"
            )
        }

        val subsItems = subsResult.getOrNull()?.let { body ->
            runCatching { json.parseToJsonElement(body).jsonObject["items"]?.jsonArray }.getOrNull()
        }
        subsItems?.forEach { elem ->
            val snippet = elem.jsonObject["snippet"]?.jsonObject ?: return@forEach
            val title = snippet["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (title.length >= 2) {
                current = InterestEngine.addOrBoostTopic(
                    profile = current,
                    topic = title,
                    delta = 2.0,
                    source = SignalSource.YOUTUBE_API
                )
                subsCount++
            }
        }

        val likesResult = fetchJson(
            "https://www.googleapis.com/youtube/v3/videos?part=snippet&myRating=like&maxResults=50",
            token
        )
        val likesItems = likesResult.getOrNull()?.let { body ->
            runCatching { json.parseToJsonElement(body).jsonObject["items"]?.jsonArray }.getOrNull()
        }
        likesItems?.forEach { elem ->
            val snippet = elem.jsonObject["snippet"]?.jsonObject ?: return@forEach
            val title = snippet["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val channel = snippet["channelTitle"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (title.length >= 4) {
                current = InterestEngine.reinforceFromText(
                    profile = current,
                    text = title,
                    source = SignalSource.YOUTUBE_API,
                    publisher = channel,
                    strength = 0.65
                )
                likedCount++
            }
        }

        val updated = current.copy(
            youtubeItemsImportedCount = current.youtubeItemsImportedCount + subsCount + likedCount
        )
        YouTubeImportResult(updated, subsCount, likedCount)
    }

    private fun fetchJson(url: String, accessToken: String): Result<String> = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                error("HTTP ${response.code}")
            }
            body
        }
    }
}
