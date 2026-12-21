package com.wristdiscover.core.storage

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.wristdiscover.core.engine.StarterProfile
import com.wristdiscover.core.model.FeedItem
import com.wristdiscover.core.model.FeedbackAction
import com.wristdiscover.core.model.InterestProfile
import com.wristdiscover.core.model.PhoneTrainerStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.wristDiscoverDataStore by preferencesDataStore(name = "wrist_discover_store")

class AppStore(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private object Keys {
        val PROFILE = stringPreferencesKey("interest_profile")
        val FEED_ITEMS = stringPreferencesKey("feed_items")
        val SAVED_ITEMS = stringPreferencesKey("saved_items")
        val DISCOVER_MIRROR = stringPreferencesKey("discover_mirror")
        val FEEDBACK_MAP = stringPreferencesKey("feedback_map")
        val TRAINER_STATUS = stringPreferencesKey("trainer_status")
        val DEBUG_LOGS = stringPreferencesKey("debug_logs")
    }

    val profileFlow: Flow<InterestProfile> = context.wristDiscoverDataStore.data.map { prefs ->
        decode(prefs, Keys.PROFILE) ?: StarterProfile.default()
    }

    val feedItemsFlow: Flow<List<FeedItem>> = context.wristDiscoverDataStore.data.map { prefs ->
        decode(prefs, Keys.FEED_ITEMS) ?: emptyList()
    }

    val savedItemsFlow: Flow<List<FeedItem>> = context.wristDiscoverDataStore.data.map { prefs ->
        decode(prefs, Keys.SAVED_ITEMS) ?: emptyList()
    }

    val discoverMirrorFlow: Flow<List<FeedItem>> = context.wristDiscoverDataStore.data.map { prefs ->
        decode(prefs, Keys.DISCOVER_MIRROR) ?: emptyList()
    }

    val feedbackMapFlow: Flow<Map<String, FeedbackAction>> = context.wristDiscoverDataStore.data.map { prefs ->
        decode(prefs, Keys.FEEDBACK_MAP) ?: emptyMap()
    }

    val trainerStatusFlow: Flow<PhoneTrainerStatus> = context.wristDiscoverDataStore.data.map { prefs ->
        decode(prefs, Keys.TRAINER_STATUS) ?: PhoneTrainerStatus()
    }

    val debugLogsFlow: Flow<List<String>> = context.wristDiscoverDataStore.data.map { prefs ->
        decode(prefs, Keys.DEBUG_LOGS) ?: emptyList()
    }

    suspend fun getProfile(): InterestProfile = profileFlow.first()
    suspend fun getFeedItems(): List<FeedItem> = feedItemsFlow.first()
    suspend fun getSavedItems(): List<FeedItem> = savedItemsFlow.first()
    suspend fun getDiscoverMirror(): List<FeedItem> = discoverMirrorFlow.first()
    suspend fun getFeedbackMap(): Map<String, FeedbackAction> = feedbackMapFlow.first()
    suspend fun getTrainerStatus(): PhoneTrainerStatus = trainerStatusFlow.first()

    suspend fun saveProfile(profile: InterestProfile) {
        context.wristDiscoverDataStore.edit { prefs ->
            prefs[Keys.PROFILE] = json.encodeToString(InterestProfile.serializer(), profile)
        }
    }

    suspend fun saveFeedItems(items: List<FeedItem>) {
        context.wristDiscoverDataStore.edit { prefs ->
            prefs[Keys.FEED_ITEMS] = json.encodeToString(items)
        }
    }

    suspend fun toggleSaveItem(item: FeedItem): Boolean {
        var nowSaved = false
        context.wristDiscoverDataStore.edit { prefs ->
            val current = decode<List<FeedItem>>(prefs, Keys.SAVED_ITEMS)?.toMutableList() ?: mutableListOf()
            val idx = current.indexOfFirst { it.id == item.id }
            if (idx >= 0) {
                current.removeAt(idx)
                nowSaved = false
            } else {
                current.add(0, item.copy(isSaved = true))
                nowSaved = true
            }
            prefs[Keys.SAVED_ITEMS] = json.encodeToString(current.take(60))
        }
        return nowSaved
    }

    suspend fun recordFeedback(itemId: String, action: FeedbackAction) {
        context.wristDiscoverDataStore.edit { prefs ->
            val current = decode<Map<String, FeedbackAction>>(prefs, Keys.FEEDBACK_MAP)?.toMutableMap()
                ?: mutableMapOf()
            current[itemId] = action
            prefs[Keys.FEEDBACK_MAP] = json.encodeToString(current)
        }
    }

    suspend fun appendDiscoverMirror(items: List<FeedItem>) {
        if (items.isEmpty()) return
        context.wristDiscoverDataStore.edit { prefs ->
            val existing = decode<List<FeedItem>>(prefs, Keys.DISCOVER_MIRROR) ?: emptyList()
            val merged = (items + existing).distinctBy { it.id }.take(30)
            prefs[Keys.DISCOVER_MIRROR] = json.encodeToString(merged)
        }
    }

    suspend fun saveTrainerStatus(status: PhoneTrainerStatus) {
        context.wristDiscoverDataStore.edit { prefs ->
            prefs[Keys.TRAINER_STATUS] = json.encodeToString(PhoneTrainerStatus.serializer(), status)
        }
    }

    suspend fun appendDebugLog(message: String) {
        context.wristDiscoverDataStore.edit { prefs ->
            val existing = decode<List<String>>(prefs, Keys.DEBUG_LOGS) ?: emptyList()
            val stamped = "[${java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())}] $message"
            prefs[Keys.DEBUG_LOGS] = json.encodeToString((listOf(stamped) + existing).take(40))
        }
    }

    suspend fun resetAll() {
        context.wristDiscoverDataStore.edit { prefs ->
            prefs.clear()
        }
    }

    private inline fun <reified T> decode(prefs: Preferences, key: Preferences.Key<String>): T? {
        val raw = prefs[key] ?: return null
        return runCatching { json.decodeFromString<T>(raw) }.getOrNull()
    }
}
