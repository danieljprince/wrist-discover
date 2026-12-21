package com.wristdiscover.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class FeedOrigin {
    GOOGLE_NEWS_RSS,
    CUSTOM_RSS,
    DISCOVER_MIRROR
}

@Serializable
enum class SignalSource {
    DISCOVER_TRAINER,
    TAKEOUT,
    YOUTUBE_API,
    WATCH_FEEDBACK,
    MANUAL
}

@Serializable
enum class FeedbackAction {
    NONE,
    MORE,
    LESS,
    BLOCK_SOURCE,
    SAVE,
    UNSAVE,
    OPENED
}

@Serializable
data class FeedItem(
    val id: String,
    val title: String,
    val url: String = "",
    val source: String = "",
    val publishedAtMillis: Long = System.currentTimeMillis(),
    val summary: String = "",
    val imageUrl: String = "",
    val matchedTopics: List<String> = emptyList(),
    val score: Double = 0.0,
    val origin: FeedOrigin = FeedOrigin.GOOGLE_NEWS_RSS,
    val isSaved: Boolean = false,
    val isRead: Boolean = false,
    val feedback: FeedbackAction = FeedbackAction.NONE
) {
    val hasDirectUrl: Boolean
        get() = url.startsWith("http://") || url.startsWith("https://")
}

@Serializable
data class TopicWeight(
    val topic: String,
    val weight: Double,
    val sources: Set<SignalSource> = emptySet(),
    val lastUpdatedMillis: Long = System.currentTimeMillis(),
    val muted: Boolean = false
)

@Serializable
data class PublisherAffinity(
    val publisher: String,
    val weight: Double = 0.0,
    val blocked: Boolean = false
)

@Serializable
data class LocaleEdition(
    val id: String,
    val label: String,
    val hl: String,
    val gl: String,
    val ceid: String
) {
    companion object {
        val ALL = listOf(
            LocaleEdition("en-US", "English (US)", "en-US", "US", "US:en"),
            LocaleEdition("en-IL", "English (Israel)", "en-IL", "IL", "IL:en"),
            LocaleEdition("he-IL", "Hebrew (Israel)", "he", "IL", "IL:he"),
            LocaleEdition("en-GB", "English (UK)", "en-GB", "GB", "GB:en"),
            LocaleEdition("en-CA", "English (Canada)", "en-CA", "CA", "CA:en"),
            LocaleEdition("de-DE", "Deutsch (DE)", "de", "DE", "DE:de")
        )

        fun byId(id: String): LocaleEdition = ALL.firstOrNull { it.id == id } ?: ALL.first()
    }
}

@Serializable
data class InterestProfile(
    val topics: List<TopicWeight> = emptyList(),
    val publishers: List<PublisherAffinity> = emptyList(),
    val customRssUrls: List<String> = emptyList(),
    val localeEditionId: String = "en-US",
    val maxWatchItems: Int = 25,
    val refreshIntervalHours: Int = 3,
    val mirrorDiscoverCards: Boolean = true,
    val lastTrainedFromDiscoverMillis: Long = 0L,
    val discoverCardsCapturedCount: Int = 0,
    val takeoutItemsImportedCount: Int = 0,
    val youtubeItemsImportedCount: Int = 0,
    val youtubeOAuthClientId: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    val edition: LocaleEdition
        get() = LocaleEdition.byId(localeEditionId)

    val topActiveTopics: List<TopicWeight>
        get() = topics
            .filter { !it.muted && it.weight > 0.0 }
            .sortedByDescending { it.weight }
}

@Serializable
data class UserFeedbackEvent(
    val itemId: String,
    val title: String,
    val source: String = "",
    val url: String = "",
    val action: FeedbackAction,
    val timestampMillis: Long = System.currentTimeMillis()
)

@Serializable
data class PhoneTrainerStatus(
    val accessibilityEnabled: Boolean = false,
    val discoverCardsCaptured: Int = 0,
    val activeTopicsCount: Int = 0,
    val lastDiscoverSeenMillis: Long = 0L,
    val lastFeedSyncMillis: Long = 0L,
    val phoneName: String = ""
)

@Serializable
data class SyncBundle(
    val items: List<FeedItem> = emptyList(),
    val profile: InterestProfile = InterestProfile(),
    val status: PhoneTrainerStatus = PhoneTrainerStatus(),
    val syncedAtMillis: Long = System.currentTimeMillis()
)

@Serializable
data class OpenUrlRequest(
    val url: String,
    val title: String = ""
)
