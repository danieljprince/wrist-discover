package com.wristdiscover.wear.sync

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.wear.remote.interactions.RemoteActivityHelper
import com.google.android.gms.wearable.Wearable
import com.wristdiscover.core.model.OpenUrlRequest
import com.wristdiscover.core.model.UserFeedbackEvent
import com.wristdiscover.core.sync.WearPaths
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class WatchSyncClient(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val messageClient by lazy { Wearable.getMessageClient(context) }
    private val nodeClient by lazy { Wearable.getNodeClient(context) }
    private val remoteActivityHelper by lazy { RemoteActivityHelper(context) }

    suspend fun hasConnectedPhone(): Boolean =
        runCatching { nodeClient.connectedNodes.await().isNotEmpty() }.getOrDefault(false)

    suspend fun sendFeedback(event: UserFeedbackEvent): Boolean =
        sendMessageToNodes(WearPaths.MSG_FEEDBACK, json.encodeToString(event))

    suspend fun requestPhoneSync(): Boolean =
        sendMessageToNodes(WearPaths.MSG_REQUEST_SYNC, "{}")

    suspend fun openOnPhone(url: String, title: String = ""): Boolean {
        if (!url.startsWith("http")) return false

        // First try official Wear OS RemoteActivityHelper
        val remoteOpened = runCatching {
            val intent = Intent(Intent.ACTION_VIEW)
                .addCategory(Intent.CATEGORY_BROWSABLE)
                .setData(Uri.parse(url))
            remoteActivityHelper.startRemoteActivity(intent)
            true
        }.getOrDefault(false)

        // Also notify companion app so it can record the OPENED signal for training
        val msgSent = sendMessageToNodes(
            WearPaths.MSG_OPEN_URL,
            json.encodeToString(OpenUrlRequest(url = url, title = title))
        )

        return remoteOpened || msgSent
    }

    private suspend fun sendMessageToNodes(path: String, payload: String): Boolean {
        return runCatching {
            val nodes = nodeClient.connectedNodes.await()
            if (nodes.isEmpty()) return@runCatching false
            val bytes = payload.toByteArray(Charsets.UTF_8)
            nodes.forEach { node ->
                messageClient.sendMessage(node.id, path, bytes).await()
            }
            true
        }.getOrDefault(false)
    }
}
