package com.wristdiscover.wear.sync

import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService
import com.wristdiscover.core.model.InterestProfile
import com.wristdiscover.core.model.PhoneTrainerStatus
import com.wristdiscover.core.model.SyncBundle
import com.wristdiscover.core.storage.AppStore
import com.wristdiscover.core.sync.WearPaths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

class WatchSyncListenerService : WearableListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val store by lazy { AppStore(applicationContext) }

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        super.onDataChanged(dataEvents)
        dataEvents.forEach { event ->
            if (event.type != DataEvent.TYPE_CHANGED) return@forEach
            val path = event.dataItem.uri.path ?: return@forEach
            val dataMap = DataMapItem.fromDataItem(event.dataItem).dataMap
            val payload = dataMap.getString(WearPaths.KEY_PAYLOAD) ?: return@forEach

            when (path) {
                WearPaths.FEED_BUNDLE -> scope.launch {
                    runCatching { json.decodeFromString<SyncBundle>(payload) }.onSuccess { bundle ->
                        val savedIds = store.getSavedItems().map { it.id }.toSet()
                        val merged = bundle.items.map { it.copy(isSaved = it.id in savedIds || it.isSaved) }
                        store.saveFeedItems(merged)
                        store.saveProfile(bundle.profile)
                        store.saveTrainerStatus(bundle.status)
                    }
                }

                WearPaths.PROFILE_SYNC -> scope.launch {
                    runCatching { json.decodeFromString<InterestProfile>(payload) }.onSuccess { profile ->
                        store.saveProfile(profile)
                    }
                }

                WearPaths.TRAINER_STATUS -> scope.launch {
                    runCatching { json.decodeFromString<PhoneTrainerStatus>(payload) }.onSuccess { status ->
                        store.saveTrainerStatus(status)
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
