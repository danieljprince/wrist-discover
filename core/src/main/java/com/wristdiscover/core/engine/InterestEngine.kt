package com.wristdiscover.core.engine

import com.wristdiscover.core.model.FeedItem
import com.wristdiscover.core.model.FeedOrigin
import com.wristdiscover.core.model.FeedbackAction
import com.wristdiscover.core.model.InterestProfile
import com.wristdiscover.core.model.PublisherAffinity
import com.wristdiscover.core.model.SignalSource
import com.wristdiscover.core.model.TopicWeight
import com.wristdiscover.core.model.UserFeedbackEvent
import java.util.Locale
import kotlin.math.exp
import kotlin.math.ln

object InterestEngine {

    private const val MAX_TOPICS = 120
    private const val MAX_PUBLISHERS = 80
    private const val HALF_LIFE_HOURS = 20.0

    fun reinforceFromText(
        profile: InterestProfile,
        text: String,
        source: SignalSource,
        publisher: String = "",
        strength: Double = 1.0,
        nowMillis: Long = System.currentTimeMillis()
    ): InterestProfile {
        val extracted = KeywordExtractor.extract(text, maxKeywords = 6)
        val topicMap = profile.topics.associateBy { it.topic.lowercase(Locale.ROOT) }.toMutableMap()

        for (kw in extracted) {
            val key = kw.term.lowercase(Locale.ROOT)
            val existing = topicMap[key]
            val delta = kw.weight * strength
            topicMap[key] = if (existing == null) {
                TopicWeight(
                    topic = kw.term,
                    weight = delta.coerceIn(-10.0, 25.0),
                    sources = setOf(source),
                    lastUpdatedMillis = nowMillis,
                    muted = false
                )
            } else {
                existing.copy(
                    weight = (existing.weight + delta).coerceIn(-10.0, 30.0),
                    sources = existing.sources + source,
                    lastUpdatedMillis = nowMillis
                )
            }
        }

        val pubMap = profile.publishers.associateBy { it.publisher.lowercase(Locale.ROOT) }.toMutableMap()
        val cleanPub = publisher.trim()
        if (cleanPub.length in 2..40) {
            val pKey = cleanPub.lowercase(Locale.ROOT)
            val existingPub = pubMap[pKey]
            val pubDelta = strength * 0.4
            pubMap[pKey] = if (existingPub == null) {
                PublisherAffinity(publisher = cleanPub, weight = pubDelta.coerceIn(-10.0, 15.0))
            } else {
                existingPub.copy(weight = (existingPub.weight + pubDelta).coerceIn(-10.0, 15.0))
            }
        }

        return profile.copy(
            topics = trimTopics(topicMap.values),
            publishers = pubMap.values.sortedByDescending { it.weight }.take(MAX_PUBLISHERS),
            updatedAtMillis = nowMillis
        )
    }

    fun addOrBoostTopic(
        profile: InterestProfile,
        topic: String,
        delta: Double = 4.0,
        source: SignalSource = SignalSource.MANUAL,
        nowMillis: Long = System.currentTimeMillis()
    ): InterestProfile {
        val clean = topic.trim()
        if (clean.length < 2) return profile
        val key = clean.lowercase(Locale.ROOT)
        val map = profile.topics.associateBy { it.topic.lowercase(Locale.ROOT) }.toMutableMap()
        val existing = map[key]
        map[key] = if (existing == null) {
            TopicWeight(clean, delta.coerceIn(0.5, 30.0), setOf(source), nowMillis, muted = false)
        } else {
            existing.copy(
                weight = (existing.weight + delta).coerceIn(-10.0, 30.0),
                sources = existing.sources + source,
                muted = if (delta > 0) false else existing.muted,
                lastUpdatedMillis = nowMillis
            )
        }
        return profile.copy(topics = trimTopics(map.values), updatedAtMillis = nowMillis)
    }

    fun setTopicMuted(profile: InterestProfile, topic: String, muted: Boolean): InterestProfile {
        val key = topic.lowercase(Locale.ROOT)
        return profile.copy(
            topics = profile.topics.map {
                if (it.topic.lowercase(Locale.ROOT) == key) it.copy(muted = muted) else it
            },
            updatedAtMillis = System.currentTimeMillis()
        )
    }

    fun removeTopic(profile: InterestProfile, topic: String): InterestProfile {
        val key = topic.lowercase(Locale.ROOT)
        return profile.copy(
            topics = profile.topics.filterNot { it.topic.lowercase(Locale.ROOT) == key },
            updatedAtMillis = System.currentTimeMillis()
        )
    }

    fun setPublisherBlocked(
        profile: InterestProfile,
        publisher: String,
        blocked: Boolean
    ): InterestProfile {
        val clean = publisher.trim()
        if (clean.isEmpty()) return profile
        val key = clean.lowercase(Locale.ROOT)
        val map = profile.publishers.associateBy { it.publisher.lowercase(Locale.ROOT) }.toMutableMap()
        val existing = map[key]
        map[key] = existing?.copy(blocked = blocked) ?: PublisherAffinity(clean, weight = 0.0, blocked = blocked)
        return profile.copy(publishers = map.values.toList(), updatedAtMillis = System.currentTimeMillis())
    }

    fun applyFeedback(
        profile: InterestProfile,
        event: UserFeedbackEvent
    ): InterestProfile {
        return when (event.action) {
            FeedbackAction.MORE -> reinforceFromText(
                profile = profile,
                text = event.title,
                source = SignalSource.WATCH_FEEDBACK,
                publisher = event.source,
                strength = 2.6,
                nowMillis = event.timestampMillis
            )
            FeedbackAction.LESS -> reinforceFromText(
                profile = profile,
                text = event.title,
                source = SignalSource.WATCH_FEEDBACK,
                publisher = event.source,
                strength = -2.2,
                nowMillis = event.timestampMillis
            )
            FeedbackAction.SAVE -> reinforceFromText(
                profile = profile,
                text = event.title,
                source = SignalSource.WATCH_FEEDBACK,
                publisher = event.source,
                strength = 1.6,
                nowMillis = event.timestampMillis
            )
            FeedbackAction.OPENED -> reinforceFromText(
                profile = profile,
                text = event.title,
                source = SignalSource.WATCH_FEEDBACK,
                publisher = event.source,
                strength = 0.9,
                nowMillis = event.timestampMillis
            )
            FeedbackAction.BLOCK_SOURCE -> setPublisherBlocked(profile, event.source, blocked = true)
            FeedbackAction.NONE, FeedbackAction.UNSAVE -> profile
        }
    }

    fun rankAndFilter(
        candidates: List<FeedItem>,
        profile: InterestProfile,
        savedIds: Set<String> = emptySet(),
        readIds: Set<String> = emptySet(),
        feedbackMap: Map<String, FeedbackAction> = emptyMap(),
        nowMillis: Long = System.currentTimeMillis()
    ): List<FeedItem> {
        val blockedPublishers = profile.publishers
            .filter { it.blocked }
            .map { it.publisher.lowercase(Locale.ROOT) }
            .toSet()

        val pubAffinity = profile.publishers
            .associate { it.publisher.lowercase(Locale.ROOT) to it.weight }

        val activeTopics = profile.topics.filter { it.weight != 0.0 }

        val deduped = deduplicate(candidates)

        val scored = deduped
            .filter { item ->
                val pKey = item.source.lowercase(Locale.ROOT)
                pKey !in blockedPublishers && feedbackMap[item.id] != FeedbackAction.LESS
            }
            .map { item ->
                val haystack = "${item.title} ${item.summary}".lowercase(Locale.ROOT)
                val matches = mutableListOf<Pair<String, Double>>()
                var mutedHit = false

                for (tw in activeTopics) {
                    val needle = tw.topic.lowercase(Locale.ROOT)
                    if (needle.length >= 2 && haystack.contains(needle)) {
                        if (tw.muted) {
                            mutedHit = true
                        } else {
                            val phraseBonus = if (needle.contains(' ')) 1.45 else 1.0
                            matches.add(tw.topic to (tw.weight * phraseBonus))
                        }
                    }
                }

                val topicScore = matches.sumOf { ( _, w) -> if (w > 0) ln(1.0 + w) * 3.0 else w * 1.8 }
                val sourceScore = (pubAffinity[item.source.lowercase(Locale.ROOT)] ?: 0.0) * 0.65

                val ageHours = ((nowMillis - item.publishedAtMillis).coerceAtLeast(0L)) / 3_600_000.0
                val freshnessMultiplier = exp(-0.693 * ageHours / HALF_LIFE_HOURS).coerceIn(0.15, 1.0)
                val freshnessScore = freshnessMultiplier * 4.0

                val originBonus = when (item.origin) {
                    FeedOrigin.DISCOVER_MIRROR -> if (profile.mirrorDiscoverCards) 5.5 else -100.0
                    FeedOrigin.CUSTOM_RSS -> 1.1
                    FeedOrigin.GOOGLE_NEWS_RSS -> 0.0
                }

                val feedback = feedbackMap[item.id] ?: item.feedback
                val feedbackBonus = if (feedback == FeedbackAction.MORE) 3.0 else 0.0
                val mutedPenalty = if (mutedHit) -18.0 else 0.0

                val finalScore = (topicScore + sourceScore + freshnessScore + originBonus + feedbackBonus + mutedPenalty)

                item.copy(
                    matchedTopics = matches
                        .filter { it.second > 0 }
                        .sortedByDescending { it.second }
                        .map { it.first }
                        .distinct()
                        .take(3),
                    score = finalScore,
                    isSaved = item.isSaved || item.id in savedIds,
                    isRead = item.isRead || item.id in readIds,
                    feedback = feedback
                )
            }
            .filter { it.score > -50.0 }
            .sortedByDescending { it.score }

        // Apply light publisher diversity so one outlet doesn't flood the top slots
        val result = mutableListOf<FeedItem>()
        val publisherCounts = mutableMapOf<String, Int>()
        val deferred = mutableListOf<FeedItem>()

        for (item in scored) {
            val pKey = item.source.lowercase(Locale.ROOT)
            val count = publisherCounts[pKey] ?: 0
            if (pKey.isNotEmpty() && count >= 2 && result.size < 12) {
                deferred.add(item)
            } else {
                result.add(item)
                publisherCounts[pKey] = count + 1
            }
        }
        result.addAll(deferred)

        return result.take(profile.maxWatchItems)
    }

    private fun deduplicate(items: List<FeedItem>): List<FeedItem> {
        val seen = linkedMapOf<String, FeedItem>()
        for (item in items) {
            val fingerprint = titleFingerprint(item.title)
            val existing = seen[fingerprint]
            if (existing == null) {
                seen[fingerprint] = item
            } else {
                // Prefer items with direct URL, summary, or Discover mirror origin
                val newWins = (item.origin == FeedOrigin.DISCOVER_MIRROR && existing.origin != FeedOrigin.DISCOVER_MIRROR) ||
                    (item.summary.length > existing.summary.length + 20) ||
                    (item.hasDirectUrl && !existing.hasDirectUrl)
                if (newWins) seen[fingerprint] = item
            }
        }
        return seen.values.toList()
    }

    fun titleFingerprint(title: String): String =
        KeywordExtractor.cleanTitle(title)
            .lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}]"), "")
            .take(56)

    private fun trimTopics(values: Collection<TopicWeight>): List<TopicWeight> {
        val muted = values.filter { it.muted }
        val active = values.filter { !it.muted }
            .sortedByDescending { kotlin.math.abs(it.weight) }
            .take((MAX_TOPICS - muted.size).coerceAtLeast(20))
        return (muted + active).sortedByDescending { it.weight }
    }
}
