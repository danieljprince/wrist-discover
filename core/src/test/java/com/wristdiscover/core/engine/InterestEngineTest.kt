package com.wristdiscover.core.engine

import com.wristdiscover.core.model.FeedItem
import com.wristdiscover.core.model.FeedOrigin
import com.wristdiscover.core.model.FeedbackAction
import com.wristdiscover.core.model.SignalSource
import com.wristdiscover.core.model.UserFeedbackEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InterestEngineTest {

    @Test
    fun keywordExtractorExtractsEnglishAndHebrew() {
        val en = KeywordExtractor.extract("Google launches Pixel Watch with Wear OS 6 updates - The Verge")
        assertTrue(en.any { it.term.contains("Pixel", ignoreCase = true) })
        assertFalse(en.any { it.term.equals("Verge", ignoreCase = true) })

        val he = KeywordExtractor.extract("גוגל משיקה שעון חכם חדש עם אנדרואיד")
        assertTrue(he.isNotEmpty())
    }

    @Test
    fun discoverTrainerBoostsMatchingStoriesAndBlocksMuted() {
        var profile = StarterProfile.default()
        profile = InterestEngine.reinforceFromText(
            profile = profile,
            text = "SpaceX Starship completes orbital flight test",
            source = SignalSource.DISCOVER_TRAINER,
            publisher = "Ars Technica",
            strength = 3.0
        )

        val candidates = listOf(
            FeedItem("1", "Celebrity gossip roundup", source = "Tabloid"),
            FeedItem("2", "SpaceX Starship prepares next launch window", source = "Ars Technica"),
            FeedItem("3", "Spammy article", source = "BlockedSite")
        )

        profile = InterestEngine.setPublisherBlocked(profile, "BlockedSite", true)

        val ranked = InterestEngine.rankAndFilter(candidates, profile)
        assertEquals("2", ranked.first().id)
        assertFalse(ranked.any { it.source == "BlockedSite" })
    }

    @Test
    fun feedbackLessFiltersAndLowersTopic() {
        val profile = StarterProfile.default()
        val updated = InterestEngine.applyFeedback(
            profile,
            UserFeedbackEvent("99", "Crypto crash alert", "CoinDesk", action = FeedbackAction.LESS)
        )
        assertTrue(updated.topics.any { it.topic.equals("Crypto", ignoreCase = true) && it.weight < 0 })
    }

    @Test
    fun takeoutJsonParserImportsEntries() {
        val sampleJson = """
            [
              {"header":"Discover","title":"Viewed Quantum computing breakthrough at MIT"},
              {"header":"YouTube","title":"Watched Kotlin Jetpack Compose Wear OS tutorial"}
            ]
        """.trimIndent()
        val result = TakeoutParser.importFile(StarterProfile.default(), "MyActivity.json", sampleJson)
        assertEquals(2, result.itemsProcessed)
        assertTrue(result.updatedProfile.topics.any { it.topic.contains("Quantum", ignoreCase = true) })
        assertTrue(result.updatedProfile.topics.any { it.topic.contains("Kotlin", ignoreCase = true) })
    }
}
