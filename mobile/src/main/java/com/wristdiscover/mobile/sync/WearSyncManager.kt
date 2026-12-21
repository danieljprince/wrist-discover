package com.wristdiscover.mobile.sync

import android.content.Context
import android.os.Build
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.wristdiscover.core.model.FeedItem
import com.wristdiscover.core.model.InterestProfile
import com.wristdiscover.core.model.PhoneTrainerStatus
import com.wristdiscover.core.model.SyncBundle
import com.wristdiscover.core.storage.AppStore
import com.wristdiscover.core.sync.WearPaths
import com.wristdiscover.mobile.trainer.DiscoverTrainerService
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class WearSyncManager(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val dataClient by lazy { Wearable.getDataClient(context) }
    private val nodeClient by lazy { Wearable.getNodeClient(context) }
    private val store by lazy { AppStore(context) }

    suspend fun connectedWatchNames(): List<String> = runCatching {
        nodeClient.connectedNodes.await().map { it.displayName }
    }.getOrDefault(emptyList())

    suspend fun pushBundle(
        items: List<FeedItem>,
        profile: InterestProfile
    ): Boolean {
        val status = buildStatus(profile, lastSync = System.currentTimeMillis())
        store.saveTrainerStatus(status)
        val bundle = SyncBundle(
            items = items.take(profile.maxWatchItems),
            profile = profile,
            status = status,
            syncedAtMillis = System.currentTimeMillis()
        )
        return putDataString(WearPaths.FEED_BUNDLE, json.encodeToString(bundle))
    }

    suspend fun pushProfileAndStatus(
        profile: InterestProfile,
        accessibilityEnabled: Boolean = DiscoverTrainerService.isServiceEnabled(context)
    ): Boolean {
        val status = buildStatus(profile, accessibilityEnabled = accessibilityEnabled)
        store.saveTrainerStatus(status)
        val pOk = putDataString(WearPaths.PROFILE_SYNC, json.encodeToString(profile))
        val sOk = putDataString(WearPaths.TRAINER_STATUS, json.encodeToString(status))
        return pOk && sOk
    }

    private fun buildStatus(
        profile: InterestProfile,
        accessibilityEnabled: Boolean = DiscoverTrainerService.isServiceEnabled(context),
        lastSync: Long = System.currentTimeMillis()
    ): PhoneTrainerStatus = PhoneTrainerStatus(
        accessibilityEnabled = accessibilityEnabled,
        discoverCardsCaptured = profile.discoverCardsCapturedCount,
        activeTopicsCount = profile.topActiveTopics.size,
        lastDiscoverSeenMillis = profile.lastTrainedFromDiscoverMillis,
        lastFeedSyncMillis = lastSync,
        phoneName = Build.MODEL.orEmpty()
    )

    private suspend fun putDataString(path: String, payload: String): Boolean {
        return runCatching {
            val req = PutDataMapRequest.create(path).apply {
                dataMap.putString(WearPaths.KEY_PAYLOAD, payload)
                dataMap.putLong(WearPaths.KEY_UPDATED_AT, System.currentTimeMillis())
            }.asPutDataRequest().setUrgent()
            dataClient.putDataItem(req).await()
            true
        }.getOrDefault(false)
    }
}
