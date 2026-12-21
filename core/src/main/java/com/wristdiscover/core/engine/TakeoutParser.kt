package com.wristdiscover.core.engine

import com.wristdiscover.core.model.InterestProfile
import com.wristdiscover.core.model.SignalSource
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.jsoup.Jsoup

data class TakeoutImportResult(
    val updatedProfile: InterestProfile,
    val itemsProcessed: Int,
    val summary: String
)

/**
 * Parses Google Takeout exports 100% locally on device:
 * - MyActivity.json (Discover, Search, Chrome, YouTube watch-history.json)
 * - MyActivity.html
 * - YouTube subscriptions.csv
 */
object TakeoutParser {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun importFile(
        profile: InterestProfile,
        fileName: String,
        content: String
    ): TakeoutImportResult {
        val lowerName = fileName.lowercase()
        val trimmed = content.trimStart()
        return when {
            lowerName.endsWith(".json") || trimmed.startsWith("[") -> importJson(profile, content, fileName)
            lowerName.endsWith(".csv") -> importCsv(profile, content, fileName)
            lowerName.endsWith(".html") || lowerName.endsWith(".htm") || trimmed.startsWith("<") ->
                importHtml(profile, content, fileName)
            else -> importPlainLines(profile, content, fileName)
        }
    }

    private fun importJson(
        profile: InterestProfile,
        content: String,
        fileName: String
    ): TakeoutImportResult {
        val root = runCatching { json.parseToJsonElement(content) }.getOrNull()
        val array = root as? JsonArray
            ?: return TakeoutImportResult(profile, 0, "Could not read JSON array from $fileName")

        var current = profile
        var count = 0
        val sampleLimit = 350

        for (elem in array.take(sampleLimit)) {
            val obj = elem as? JsonObject ?: continue
            val rawTitle = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val cleaned = rawTitle
                .removePrefix("Searched for ")
                .removePrefix("Watched ")
                .removePrefix("Visited ")
                .removePrefix("Viewed ")
                .removePrefix("Read ")
                .trim()

            if (cleaned.length < 4 || cleaned.equals("a video that has been removed", ignoreCase = true)) continue

            val header = obj["header"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val strength = when {
                header.contains("Discover", ignoreCase = true) -> 0.55
                header.contains("YouTube", ignoreCase = true) -> 0.40
                header.contains("Chrome", ignoreCase = true) -> 0.35
                else -> 0.30
            }

            current = InterestEngine.reinforceFromText(
                profile = current,
                text = cleaned,
                source = SignalSource.TAKEOUT,
                strength = strength
            )
            count++
        }

        val updated = current.copy(
            takeoutItemsImportedCount = current.takeoutItemsImportedCount + count
        )
        return TakeoutImportResult(
            updatedProfile = updated,
            itemsProcessed = count,
            summary = "Trained from $count entries in $fileName"
        )
    }

    private fun importCsv(
        profile: InterestProfile,
        content: String,
        fileName: String
    ): TakeoutImportResult {
        var current = profile
        var count = 0
        val lines = content.lineSequence().drop(1).take(300)
        for (line in lines) {
            val cols = line.split(',')
            // YouTube subscriptions.csv typically: Channel Id,Channel Url,Channel Title
            val title = cols.lastOrNull()?.trim()?.trim('"').orEmpty()
            if (title.length >= 2) {
                current = InterestEngine.addOrBoostTopic(
                    profile = current,
                    topic = title,
                    delta = 2.2,
                    source = SignalSource.TAKEOUT
                )
                count++
            }
        }
        val updated = current.copy(
            takeoutItemsImportedCount = current.takeoutItemsImportedCount + count
        )
        return TakeoutImportResult(
            updatedProfile = updated,
            itemsProcessed = count,
            summary = "Imported $count channels/items from $fileName"
        )
    }

    private fun importHtml(
        profile: InterestProfile,
        content: String,
        fileName: String
    ): TakeoutImportResult {
        val doc = Jsoup.parse(content)
        val links = doc.select("a").take(300)
        var current = profile
        var count = 0
        for (link in links) {
            val text = link.text().trim()
            if (text.length in 5..120 && !text.startsWith("http")) {
                current = InterestEngine.reinforceFromText(
                    profile = current,
                    text = text,
                    source = SignalSource.TAKEOUT,
                    strength = 0.35
                )
                count++
            }
        }
        val updated = current.copy(
            takeoutItemsImportedCount = current.takeoutItemsImportedCount + count
        )
        return TakeoutImportResult(
            updatedProfile = updated,
            itemsProcessed = count,
            summary = "Parsed $count activity links from $fileName"
        )
    }

    private fun importPlainLines(
        profile: InterestProfile,
        content: String,
        fileName: String
    ): TakeoutImportResult {
        var current = profile
        var count = 0
        for (line in content.lineSequence().take(150)) {
            val clean = line.trim()
            if (clean.length in 2..80) {
                current = InterestEngine.addOrBoostTopic(current, clean, delta = 2.5, source = SignalSource.TAKEOUT)
                count++
            }
        }
        return TakeoutImportResult(
            updatedProfile = current.copy(takeoutItemsImportedCount = current.takeoutItemsImportedCount + count),
            itemsProcessed = count,
            summary = "Added $count topics from $fileName"
        )
    }
}
