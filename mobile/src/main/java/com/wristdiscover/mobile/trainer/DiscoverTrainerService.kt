package com.wristdiscover.mobile.trainer

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.wristdiscover.core.engine.InterestEngine
import com.wristdiscover.core.model.FeedItem
import com.wristdiscover.core.model.FeedOrigin
import com.wristdiscover.core.model.SignalSource
import com.wristdiscover.core.rss.RssClient
import com.wristdiscover.core.storage.AppStore
import com.wristdiscover.mobile.sync.WearSyncManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Passive, opt-in AccessibilityService trainer.
 * Whenever the user naturally views or scrolls Google Discover on their phone,
 * this reads likely article headlines + adjacent publishers to train the local
 * WristDiscover interest profile (and optionally mirror seen cards to the watch).
 */
class DiscoverTrainerService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val store by lazy { AppStore(applicationContext) }
    private val syncManager by lazy { WearSyncManager(applicationContext) }

    private var lastScanMillis = 0L
    private val seenFingerprints = LinkedHashSet<String>()

    private val ignoreExact = setOf(
        "discover", "search", "home", "saved", "activity", "notifications", "share",
        "more", "more options", "like", "heart", "voice search", "google lens",
        "google", "gemini", "ai mode", "settings", "manage interests", "not interested",
        "don't show content from", "follow", "following", "sponsored", "ad", "promoted",
        "see more", "refresh", "try again", "clear", "cancel", "done", "ok"
    )

    private val relativeTimeRegex = Regex(
        "^\\d+\\s*(m|min|mins|minute|minutes|h|hr|hrs|hour|hours|d|day|days|w|week|weeks|mo|y)(\\s+ago)?$",
        RegexOption.IGNORE_CASE
    )

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg !in TARGET_PACKAGES) return

        val now = System.currentTimeMillis()
        if (now - lastScanMillis < SCAN_DEBOUNCE_MS) return
        lastScanMillis = now

        val root = rootInActiveWindow ?: return
        val extracted = mutableListOf<CapturedCard>()
        try {
            val texts = mutableListOf<String>()
            collectVisibleText(root, texts, depth = 0)
            extracted.addAll(groupHeadlinesAndSources(texts, now))
        } finally {
            @Suppress("DEPRECATION")
            runCatching { root.recycle() }
        }

        val fresh = extracted.filter { card ->
            val fp = InterestEngine.titleFingerprint(card.title)
            fp.length >= 10 && fp !in seenFingerprints
        }

        if (fresh.isEmpty()) return

        fresh.forEach { card ->
            seenFingerprints.add(InterestEngine.titleFingerprint(card.title))
            if (seenFingerprints.size > 400) {
                val iter = seenFingerprints.iterator()
                if (iter.hasNext()) {
                    iter.next()
                    iter.remove()
                }
            }
        }

        scope.launch {
            var profile = store.getProfile()
            val mirrored = mutableListOf<FeedItem>()

            for (card in fresh) {
                profile = InterestEngine.reinforceFromText(
                    profile = profile,
                    text = card.title,
                    source = SignalSource.DISCOVER_TRAINER,
                    publisher = card.publisher,
                    strength = 0.85,
                    nowMillis = now
                )
                if (profile.mirrorDiscoverCards) {
                    mirrored.add(
                        FeedItem(
                            id = RssClient.stableId(card.title, card.publisher),
                            title = card.title,
                            source = card.publisher.ifBlank { "Google Discover" },
                            publishedAtMillis = now,
                            summary = "Observed in your Google Discover feed on phone.",
                            origin = FeedOrigin.DISCOVER_MIRROR
                        )
                    )
                }
            }

            profile = profile.copy(
                lastTrainedFromDiscoverMillis = now,
                discoverCardsCapturedCount = profile.discoverCardsCapturedCount + fresh.size,
                updatedAtMillis = now
            )
            store.saveProfile(profile)
            if (mirrored.isNotEmpty()) {
                store.appendDiscoverMirror(mirrored)
            }

            val sample = fresh.first().title.take(64)
            store.appendDebugLog("Captured ${fresh.size} Discover card(s): \"$sample\"")

            syncManager.pushProfileAndStatus(
                profile = profile,
                accessibilityEnabled = true
            )
        }
    }

    override fun onInterrupt() {
        // Nothing to interrupt
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun collectVisibleText(node: AccessibilityNodeInfo?, out: MutableList<String>, depth: Int) {
        if (node == null || depth > 18 || out.size > 240) return
        if (!node.isVisibleToUser) return

        val text = node.text?.toString()?.trim()
        val contentDesc = node.contentDescription?.toString()?.trim()

        if (!text.isNullOrBlank()) {
            out.add(text)
        } else if (!contentDesc.isNullOrBlank() && contentDesc.length >= 24) {
            out.add(contentDesc)
        }

        val count = node.childCount
        for (i in 0 until count) {
            val child = node.getChild(i)
            if (child != null) {
                try {
                    collectVisibleText(child, out, depth + 1)
                } finally {
                    @Suppress("DEPRECATION")
                    runCatching { child.recycle() }
                }
            }
        }
    }

    private fun groupHeadlinesAndSources(rawTexts: List<String>, now: Long): List<CapturedCard> {
        val cleaned = rawTexts
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { isUsefulText(it) }

        val cards = mutableListOf<CapturedCard>()
        var i = 0
        while (i < cleaned.size) {
            val current = cleaned[i]
            if (looksLikeHeadline(current)) {
                val prev = if (i > 0) cleaned[i - 1] else ""
                val next = if (i + 1 < cleaned.size) cleaned[i + 1] else ""
                val publisher = when {
                    looksLikePublisher(prev) -> prev
                    looksLikePublisher(next) -> next
                    else -> ""
                }
                cards.add(CapturedCard(title = current, publisher = publisher, capturedAt = now))
            }
            i++
        }
        return cards.distinctBy { InterestEngine.titleFingerprint(it.title) }.take(12)
    }

    private fun isUsefulText(s: String): Boolean {
        if (s.length < 2 || s.length > 200) return false
        val lower = s.lowercase(Locale.ROOT)
        if (lower in ignoreExact) return false
        if (relativeTimeRegex.matches(s)) return false
        if (s.startsWith("http://") || s.startsWith("https://")) return false
        return true
    }

    private fun looksLikeHeadline(s: String): Boolean {
        val wordCount = s.split(' ').count { it.isNotBlank() }
        return s.length in 28..165 && wordCount >= 5 && !s.endsWith("...") && !s.startsWith("Search ")
    }

    private fun looksLikePublisher(s: String): Boolean {
        if (s.isBlank() || s.length > 36) return false
        val wordCount = s.split(' ').count { it.isNotBlank() }
        return wordCount in 1..4 && !s.endsWith('?') && !s.endsWith('!') && !relativeTimeRegex.matches(s)
    }

    private data class CapturedCard(
        val title: String,
        val publisher: String,
        val capturedAt: Long
    )

    companion object {
        private const val SCAN_DEBOUNCE_MS = 1_800L

        private val TARGET_PACKAGES = setOf(
            "com.google.android.googlequicksearchbox",
            "com.google.android.apps.nexuslauncher",
            "com.sec.android.app.launcher",
            "com.oneplus.launcher",
            "com.miui.home"
        )

        fun isServiceEnabled(context: Context): Boolean {
            val expected = ComponentName(context, DiscoverTrainerService::class.java).flattenToString()
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
        }
    }
}
