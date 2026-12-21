package com.wristdiscover.mobile.sync

import android.content.Intent
import android.net.Uri
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.wristdiscover.core.engine.InterestEngine
import com.wristdiscover.core.model.FeedbackAction
import com.wristdiscover.core.model.OpenUrlRequest
import com.wristdiscover.core.model.UserFeedbackEvent
import com.wristdiscover.core.rss.RssClient
import com.wristdiscover.core.storage.AppStore
import com.wristdiscover.core.sync.WearPaths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

class PhoneSyncListenerService : WearableListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val store by lazy { AppStore(applicationContext) }
    private val rssClient = RssClient()
    private val syncManager by lazy { WearSyncManager(applicationContext) }

    override fun onMessageReceived(messageEvent: MessageEvent) {
        super.onMessageReceived(messageEvent)
        val payload = messageEvent.data.toString(Charsets.UTF_8)

        when (messageEvent.path) {
            WearPaths.MSG_FEEDBACK -> scope.launch {
                runCatching { json.decodeFromString<UserFeedbackEvent>(payload) }.onSuccess { event ->
                    val updated = InterestEngine.applyFeedback(store.getProfile(), event)
                    store.saveProfile(updated)
                    store.recordFeedback(event.itemId, event.action)
                    store.appendDebugLog("Watch feedback (${event.action}): ${event.title.take(44)}")

                    val ranked = InterestEngine.rankAndFilter(
                        candidates = store.getFeedItems(),
                        profile = updated,
                        savedIds = store.getSavedItems().map { it.id }.toSet(),
                        feedbackMap = store.getFeedbackMap()
                    )
                    store.saveFeedItems(ranked)
                    syncManager.pushBundle(ranked, updated)
                }
            }

            WearPaths.MSG_REQUEST_SYNC -> scope.launch {
                refreshAndPush(store, rssClient, syncManager)
            }

            WearPaths.MSG_OPEN_URL -> scope.launch {
                runCatching { json.decodeFromString<OpenUrlRequest>(payload) }.onSuccess { req ->
                    if (req.url.startsWith("http")) {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(req.url)).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        runCatching { startActivity(intent) }
                        if (req.title.isNotBlank()) {
                            val event = UserFeedbackEvent(
                                itemId = RssClient.stableId(req.title, req.url),
                                title = req.title,
                                url = req.url,
                                action = FeedbackAction.OPENED
                            )
                            store.saveProfile(InterestEngine.applyFeedback(store.getProfile(), event))
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        suspend fun refreshAndPush(
            store: AppStore,
            rssClient: RssClient,
            syncManager: WearSyncManager
        ): Boolean {
            val profile = store.getProfile()
            val mirror = store.getDiscoverMirror()
            val candidates = rssClient.fetchPersonalizedCandidates(profile, mirror)
            if (candidates.isEmpty()) return false
            val ranked = InterestEngine.rankAndFilter(
                candidates = candidates,
                profile = profile,
                savedIds = store.getSavedItems().map { it.id }.toSet(),
                feedbackMap = store.getFeedbackMap()
            )
            store.saveFeedItems(ranked)
            // Push headlines immediately so watch feels instant, then resolve real og:image thumbnails
            val firstPush = syncManager.pushBundle(ranked, profile)
            val enriched = com.wristdiscover.core.rss.ArticleMediaResolver.enrichItems(
                items = ranked,
                maxToResolve = ranked.size.coerceAtMost(20),
                concurrency = 5
            )
            store.saveFeedItems(enriched)
            val thumbPush = syncManager.pushBundle(enriched, profile)
            return firstPush || thumbPush
        }
    }
}
