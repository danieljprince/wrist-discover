package com.wristdiscover.mobile.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wristdiscover.core.engine.InterestEngine
import com.wristdiscover.core.engine.StarterProfile
import com.wristdiscover.core.engine.TakeoutParser
import com.wristdiscover.core.model.FeedItem
import com.wristdiscover.core.model.FeedbackAction
import com.wristdiscover.core.model.InterestProfile
import com.wristdiscover.core.model.LocaleEdition
import com.wristdiscover.core.model.UserFeedbackEvent
import com.wristdiscover.core.rss.RssClient
import com.wristdiscover.core.storage.AppStore
import com.wristdiscover.mobile.sync.FeedSyncWorker
import com.wristdiscover.mobile.sync.WearSyncManager
import com.wristdiscover.mobile.trainer.DiscoverTrainerService
import com.wristdiscover.mobile.trainer.YouTubeApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PhoneUiState(
    val items: List<FeedItem> = emptyList(),
    val profile: InterestProfile = StarterProfile.default(),
    val debugLogs: List<String> = emptyList(),
    val accessibilityEnabled: Boolean = false,
    val connectedWatches: List<String> = emptyList(),
    val isRefreshing: Boolean = false,
    val isSyncing: Boolean = false,
    val bannerMessage: String? = null
)

class PhoneViewModel(application: Application) : AndroidViewModel(application) {

    private val store = AppStore(application)
    private val rssClient = RssClient()
    private val syncManager = WearSyncManager(application)
    private val youTubeClient = YouTubeApiClient()

    private val _accessibilityEnabled = MutableStateFlow(false)
    private val _connectedWatches = MutableStateFlow<List<String>>(emptyList())
    private val _isRefreshing = MutableStateFlow(false)
    private val _isSyncing = MutableStateFlow(false)
    private val _bannerMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<PhoneUiState> = combine(
        store.feedItemsFlow,
        store.profileFlow,
        store.debugLogsFlow,
        _accessibilityEnabled,
        _connectedWatches,
        _isRefreshing,
        _isSyncing,
        _bannerMessage
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        PhoneUiState(
            items = values[0] as List<FeedItem>,
            profile = values[1] as InterestProfile,
            debugLogs = values[2] as List<String>,
            accessibilityEnabled = values[3] as Boolean,
            connectedWatches = values[4] as List<String>,
            isRefreshing = values[5] as Boolean,
            isSyncing = values[6] as Boolean,
            bannerMessage = values[7] as String?
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PhoneUiState()
    )

    init {
        refreshSystemStatus()
        viewModelScope.launch {
            val profile = store.getProfile()
            FeedSyncWorker.schedule(getApplication(), profile.refreshIntervalHours)
            if (store.getFeedItems().isEmpty()) {
                refreshFeed(pushToWatch = false)
            }
        }
    }

    fun refreshSystemStatus() {
        _accessibilityEnabled.value = DiscoverTrainerService.isServiceEnabled(getApplication())
        viewModelScope.launch {
            _connectedWatches.value = syncManager.connectedWatchNames()
        }
    }

    fun refreshFeed(pushToWatch: Boolean = true) {
        if (_isRefreshing.value) return
        viewModelScope.launch {
            _isRefreshing.value = true
            runCatching {
                val profile = store.getProfile()
                val mirror = store.getDiscoverMirror()
                val candidates = rssClient.fetchPersonalizedCandidates(profile, mirror)
                val ranked = InterestEngine.rankAndFilter(
                    candidates = candidates,
                    profile = profile,
                    savedIds = store.getSavedItems().map { it.id }.toSet(),
                    feedbackMap = store.getFeedbackMap()
                )
                store.saveFeedItems(ranked)
                if (pushToWatch) {
                    syncManager.pushBundle(ranked, profile)
                }
                _bannerMessage.value = "Loaded ${ranked.size} stories — fetching thumbnails..."

                val enriched = com.wristdiscover.core.rss.ArticleMediaResolver.enrichItems(
                    items = ranked,
                    maxToResolve = ranked.size.coerceAtMost(20),
                    concurrency = 5
                )
                store.saveFeedItems(enriched)
                val withImages = enriched.count { it.imageUrl.isNotBlank() }
                if (pushToWatch) {
                    val synced = syncManager.pushBundle(enriched, profile)
                    _bannerMessage.value = if (synced) {
                        "Synced ${enriched.size} stories ($withImages thumbnails) to watch"
                    } else {
                        "Updated ${enriched.size} stories ($withImages thumbnails)"
                    }
                } else {
                    _bannerMessage.value = "Loaded ${enriched.size} stories ($withImages thumbnails)"
                }
            }.onFailure { err ->
                _bannerMessage.value = "Refresh failed: ${err.message}"
            }
            _isRefreshing.value = false
        }
    }

    fun syncToWatchNow() {
        if (_isSyncing.value) return
        viewModelScope.launch {
            _isSyncing.value = true
            refreshSystemStatus()
            val items = store.getFeedItems()
            val profile = store.getProfile()
            val ok = syncManager.pushBundle(items, profile)
            _bannerMessage.value = if (ok) {
                "Pushed ${items.size} stories to watch"
            } else {
                "Could not reach watch. Ensure Wear OS app is installed & paired."
            }
            _isSyncing.value = false
        }
    }

    fun feedbackOnItem(item: FeedItem, action: FeedbackAction) {
        viewModelScope.launch {
            val event = UserFeedbackEvent(item.id, item.title, item.source, item.url, action)
            val updated = InterestEngine.applyFeedback(store.getProfile(), event)
            store.saveProfile(updated)
            store.recordFeedback(item.id, action)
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

    fun openArticle(item: FeedItem) {
        if (!item.hasDirectUrl) return
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(item.url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { getApplication<Application>().startActivity(intent) }
        feedbackOnItem(item, FeedbackAction.OPENED)
    }

    fun importTakeoutUri(uri: Uri) {
        viewModelScope.launch {
            val (name, text) = withContext(Dispatchers.IO) {
                val cr = getApplication<Application>().contentResolver
                val displayName = cr.query(uri, null, null, null, null)?.use { cursor ->
                    val col = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (cursor.moveToFirst() && col >= 0) cursor.getString(col) else "takeout.json"
                } ?: "takeout.json"
                val content = cr.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                displayName to content
            }

            if (text.isBlank()) {
                _bannerMessage.value = "Selected file was empty"
                return@launch
            }

            val result = withContext(Dispatchers.Default) {
                TakeoutParser.importFile(store.getProfile(), name, text)
            }
            store.saveProfile(result.updatedProfile)
            store.appendDebugLog(result.summary)
            _bannerMessage.value = result.summary
            refreshFeed(pushToWatch = true)
        }
    }

    fun importYouTubeWithToken(accessToken: String) {
        viewModelScope.launch {
            val res = youTubeClient.importPersonalSignals(store.getProfile(), accessToken)
            if (res.error != null) {
                _bannerMessage.value = res.error
                return@launch
            }
            store.saveProfile(res.updatedProfile)
            val msg = "YouTube trained: ${res.subscriptionsCount} subs, ${res.likedVideosCount} likes"
            store.appendDebugLog(msg)
            _bannerMessage.value = msg
            refreshFeed(pushToWatch = true)
        }
    }

    fun setMirrorDiscover(enabled: Boolean) {
        viewModelScope.launch {
            val updated = store.getProfile().copy(mirrorDiscoverCards = enabled)
            store.saveProfile(updated)
            syncManager.pushProfileAndStatus(updated)
        }
    }

    fun addManualTopic(topic: String) {
        if (topic.isBlank()) return
        viewModelScope.launch {
            val updated = InterestEngine.addOrBoostTopic(store.getProfile(), topic.trim(), delta = 4.5)
            store.saveProfile(updated)
            syncManager.pushProfileAndStatus(updated)
            _bannerMessage.value = "Added topic: ${topic.trim()}"
        }
    }

    fun toggleMuteTopic(topic: String, currentlyMuted: Boolean) {
        viewModelScope.launch {
            val updated = InterestEngine.setTopicMuted(store.getProfile(), topic, !currentlyMuted)
            store.saveProfile(updated)
            syncManager.pushProfileAndStatus(updated)
        }
    }

    fun removeTopic(topic: String) {
        viewModelScope.launch {
            val updated = InterestEngine.removeTopic(store.getProfile(), topic)
            store.saveProfile(updated)
            syncManager.pushProfileAndStatus(updated)
        }
    }

    fun addCustomRss(url: String) {
        val clean = url.trim()
        if (!clean.startsWith("http://") && !clean.startsWith("https://")) {
            _bannerMessage.value = "Enter a valid http(s) RSS URL"
            return
        }
        viewModelScope.launch {
            val profile = store.getProfile()
            val updated = profile.copy(customRssUrls = (profile.customRssUrls + clean).distinct())
            store.saveProfile(updated)
            _bannerMessage.value = "Added RSS source"
            refreshFeed(pushToWatch = true)
        }
    }

    fun removeCustomRss(url: String) {
        viewModelScope.launch {
            val profile = store.getProfile()
            store.saveProfile(profile.copy(customRssUrls = profile.customRssUrls - url))
        }
    }

    fun unblockPublisher(publisher: String) {
        viewModelScope.launch {
            val updated = InterestEngine.setPublisherBlocked(store.getProfile(), publisher, blocked = false)
            store.saveProfile(updated)
            refreshFeed(pushToWatch = true)
        }
    }

    fun selectEdition(edition: LocaleEdition) {
        viewModelScope.launch {
            val updated = store.getProfile().copy(localeEditionId = edition.id)
            store.saveProfile(updated)
            refreshFeed(pushToWatch = true)
        }
    }

    fun updateMaxWatchItems(count: Int) {
        viewModelScope.launch {
            val updated = store.getProfile().copy(maxWatchItems = count.coerceIn(10, 40))
            store.saveProfile(updated)
        }
    }

    fun updateRefreshInterval(hours: Int) {
        viewModelScope.launch {
            val clamped = hours.coerceIn(1, 12)
            val updated = store.getProfile().copy(refreshIntervalHours = clamped)
            store.saveProfile(updated)
            FeedSyncWorker.schedule(getApplication(), clamped)
            _bannerMessage.value = "Background watch sync every ${clamped}h"
        }
    }

    fun resetProfile() {
        viewModelScope.launch {
            store.resetAll()
            _bannerMessage.value = "Profile reset to defaults"
            refreshFeed(pushToWatch = true)
        }
    }

    fun dismissBanner() {
        _bannerMessage.value = null
    }
}
