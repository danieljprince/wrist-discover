package com.wristdiscover.wear.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wristdiscover.core.engine.InterestEngine
import com.wristdiscover.core.engine.StarterProfile
import com.wristdiscover.core.model.FeedItem
import com.wristdiscover.core.model.FeedbackAction
import com.wristdiscover.core.model.InterestProfile
import com.wristdiscover.core.model.LocaleEdition
import com.wristdiscover.core.model.PhoneTrainerStatus
import com.wristdiscover.core.model.UserFeedbackEvent
import com.wristdiscover.core.rss.ArticleMediaResolver
import com.wristdiscover.core.rss.RssClient
import com.wristdiscover.core.storage.AppStore
import com.wristdiscover.wear.sync.WatchSyncClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class WatchUiState(
    val items: List<FeedItem> = emptyList(),
    val savedItems: List<FeedItem> = emptyList(),
    val profile: InterestProfile = StarterProfile.default(),
    val trainerStatus: PhoneTrainerStatus = PhoneTrainerStatus(),
    val isRefreshing: Boolean = false,
    val isPhoneConnected: Boolean = false,
    val toastMessage: String? = null,
    val activeExcerpt: String = "",
    val isExcerptLoading: Boolean = false,
    val lastError: String? = null
)

class WatchViewModel(application: Application) : AndroidViewModel(application) {

    private val store = AppStore(application)
    private val rssClient = RssClient()
    private val syncClient = WatchSyncClient(application)

    private val _isRefreshing = MutableStateFlow(false)
    private val _isPhoneConnected = MutableStateFlow(false)
    private val _toastMessage = MutableStateFlow<String?>(null)
    private val _activeExcerpt = MutableStateFlow("")
    private val _isExcerptLoading = MutableStateFlow(false)
    private val _lastError = MutableStateFlow<String?>(null)

    val uiState: StateFlow<WatchUiState> = combine(
        store.feedItemsFlow,
        store.savedItemsFlow,
        store.profileFlow,
        store.trainerStatusFlow,
        _isRefreshing,
        _isPhoneConnected,
        _toastMessage,
        _activeExcerpt,
        _isExcerptLoading,
        _lastError
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        WatchUiState(
            items = values[0] as List<FeedItem>,
            savedItems = values[1] as List<FeedItem>,
            profile = values[2] as InterestProfile,
            trainerStatus = values[3] as PhoneTrainerStatus,
            isRefreshing = values[4] as Boolean,
            isPhoneConnected = values[5] as Boolean,
            toastMessage = values[6] as String?,
            activeExcerpt = values[7] as String,
            isExcerptLoading = values[8] as Boolean,
            lastError = values[9] as String?
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = WatchUiState()
    )

    init {
        viewModelScope.launch {
            _isPhoneConnected.value = syncClient.hasConnectedPhone()
            val cached = store.getFeedItems()
            if (cached.isEmpty()) {
                refreshFeed(preferPhone = true)
            } else if (cached.count { it.imageUrl.isNotBlank() } < 3) {
                enrichMissingThumbnails(cached)
            }
        }
    }

    fun findStory(storyId: String): FeedItem? =
        uiState.value.items.firstOrNull { it.id == storyId }
            ?: uiState.value.savedItems.firstOrNull { it.id == storyId }

    fun refreshFeed(preferPhone: Boolean = false) {
        if (_isRefreshing.value) return
        viewModelScope.launch {
            _isRefreshing.value = true
            _lastError.value = null

            val phoneConnected = syncClient.hasConnectedPhone()
            _isPhoneConnected.value = phoneConnected

            if (preferPhone && phoneConnected) {
                syncClient.requestPhoneSync()
            }

            runCatching {
                val profile = store.getProfile()
                val mirror = store.getDiscoverMirror()
                val savedIds = store.getSavedItems().map { it.id }.toSet()
                val feedbackMap = store.getFeedbackMap()
                val previousById = store.getFeedItems().associateBy { it.id }

                val candidates = rssClient.fetchPersonalizedCandidates(profile, mirror)
                if (candidates.isEmpty()) {
                    _lastError.value = "No stories loaded yet. Check watch internet."
                } else {
                    val ranked = withContext(Dispatchers.Default) {
                        InterestEngine.rankAndFilter(
                            candidates = candidates,
                            profile = profile,
                            savedIds = savedIds,
                            feedbackMap = feedbackMap
                        ).map { item ->
                            // Reuse any already-resolved real URL / thumbnail immediately
                            val prev = previousById[item.id]
                            if (prev != null && item.imageUrl.isBlank() && prev.imageUrl.isNotBlank()) {
                                item.copy(url = prev.url.ifBlank { item.url }, imageUrl = prev.imageUrl)
                            } else item
                        }
                    }
                    store.saveFeedItems(ranked)
                    _toastMessage.value = "Feed updated"
                    // Resolve original og:image thumbnails quietly in background
                    enrichMissingThumbnails(ranked)
                }
            }.onFailure { err ->
                _lastError.value = err.message ?: "Refresh failed"
            }

            _isRefreshing.value = false
        }
    }

    private fun enrichMissingThumbnails(items: List<FeedItem>) {
        if (items.none { it.imageUrl.isBlank() }) return
        viewModelScope.launch(Dispatchers.IO) {
            val enriched = ArticleMediaResolver.enrichItems(
                items = items,
                maxToResolve = 14,
                concurrency = 3
            )
            // Only overwrite if user still has overlapping stories (don't clobber a newer sync)
            val current = store.getFeedItems()
            if (current.isNotEmpty()) {
                val enrichedById = enriched.associateBy { it.id }
                val merged = current.map { cur ->
                    val found = enrichedById[cur.id]
                    if (found != null && cur.imageUrl.isBlank() && found.imageUrl.isNotBlank()) {
                        cur.copy(url = found.url.ifBlank { cur.url }, imageUrl = found.imageUrl)
                    } else cur
                }
                if (merged != current) {
                    store.saveFeedItems(merged)
                }
            }
        }
    }

    fun syncWithPhone() {
        viewModelScope.launch {
            val ok = syncClient.requestPhoneSync()
            _isPhoneConnected.value = ok
            if (ok) {
                _toastMessage.value = "Syncing from phone"
            } else {
                refreshFeed(preferPhone = false)
                _toastMessage.value = "Standalone refresh"
            }
        }
    }

    fun loadExcerpt(item: FeedItem) {
        _activeExcerpt.value = item.summary
        if (!item.hasDirectUrl) return
        viewModelScope.launch {
            _isExcerptLoading.value = true
            val excerpt = rssClient.fetchArticleExcerpt(item.url)
            if (excerpt.isNotBlank()) {
                _activeExcerpt.value = excerpt
            }
            _isExcerptLoading.value = false
        }
    }

    fun sendFeedback(item: FeedItem, action: FeedbackAction) {
        viewModelScope.launch {
            val event = UserFeedbackEvent(
                itemId = item.id,
                title = item.title,
                source = item.source,
                url = item.url,
                action = action
            )

            val updatedProfile = withContext(Dispatchers.Default) {
                InterestEngine.applyFeedback(store.getProfile(), event)
            }
            store.saveProfile(updatedProfile)
            store.recordFeedback(item.id, action)

            val savedIds = store.getSavedItems().map { it.id }.toSet()
            val feedbackMap = store.getFeedbackMap()
            val reRanked = withContext(Dispatchers.Default) {
                InterestEngine.rankAndFilter(
                    candidates = store.getFeedItems(),
                    profile = updatedProfile,
                    savedIds = savedIds,
                    feedbackMap = feedbackMap
                )
            }
            store.saveFeedItems(reRanked)

            syncClient.sendFeedback(event)

            _toastMessage.value = when (action) {
                FeedbackAction.MORE -> "More like this"
                FeedbackAction.LESS -> "Less like this"
                FeedbackAction.BLOCK_SOURCE -> "Hid ${item.source}"
                else -> "Updated"
            }
        }
    }

    fun toggleSave(item: FeedItem) {
        viewModelScope.launch {
            val nowSaved = store.toggleSaveItem(item)
            val currentItems = store.getFeedItems().map {
                if (it.id == item.id) it.copy(isSaved = nowSaved) else it
            }
            store.saveFeedItems(currentItems)
            if (nowSaved) {
                val event = UserFeedbackEvent(item.id, item.title, item.source, item.url, FeedbackAction.SAVE)
                val updated = withContext(Dispatchers.Default) {
                    InterestEngine.applyFeedback(store.getProfile(), event)
                }
                store.saveProfile(updated)
                syncClient.sendFeedback(event)
            }
            _toastMessage.value = if (nowSaved) "Saved" else "Removed"
        }
    }

    fun openOnPhone(item: FeedItem) {
        viewModelScope.launch {
            val ok = syncClient.openOnPhone(item.url, item.title)
            val event = UserFeedbackEvent(item.id, item.title, item.source, item.url, FeedbackAction.OPENED)
            val updated = withContext(Dispatchers.Default) {
                InterestEngine.applyFeedback(store.getProfile(), event)
            }
            store.saveProfile(updated)
            _toastMessage.value = if (ok) "Opening on phone" else "Phone unreachable"
        }
    }

    fun boostTopic(topic: String, delta: Double) {
        viewModelScope.launch {
            val updated = InterestEngine.addOrBoostTopic(store.getProfile(), topic, delta = delta)
            store.saveProfile(updated)
            _toastMessage.value = if (delta > 0) "Boosted $topic" else "Lowered $topic"
        }
    }

    fun toggleMuteTopic(topic: String, currentlyMuted: Boolean) {
        viewModelScope.launch {
            val updated = InterestEngine.setTopicMuted(store.getProfile(), topic, !currentlyMuted)
            store.saveProfile(updated)
            _toastMessage.value = if (!currentlyMuted) "Muted $topic" else "Unmuted $topic"
        }
    }

    fun selectEdition(edition: LocaleEdition) {
        viewModelScope.launch {
            val updated = store.getProfile().copy(
                localeEditionId = edition.id,
                updatedAtMillis = System.currentTimeMillis()
            )
            store.saveProfile(updated)
            refreshFeed(preferPhone = false)
        }
    }

    fun clearToast() {
        _toastMessage.value = null
    }
}
