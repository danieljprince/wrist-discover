package com.wristdiscover.core.engine

import com.wristdiscover.core.model.InterestProfile
import com.wristdiscover.core.model.SignalSource
import com.wristdiscover.core.model.TopicWeight

object StarterProfile {
    fun default(): InterestProfile {
        val now = System.currentTimeMillis()
        return InterestProfile(
            topics = listOf(
                TopicWeight("Android", 5.0, setOf(SignalSource.MANUAL), now),
                TopicWeight("Wear OS", 4.5, setOf(SignalSource.MANUAL), now),
                TopicWeight("AI", 4.5, setOf(SignalSource.MANUAL), now),
                TopicWeight("Tech", 4.0, setOf(SignalSource.MANUAL), now),
                TopicWeight("Science", 3.5, setOf(SignalSource.MANUAL), now),
                TopicWeight("Space", 3.0, setOf(SignalSource.MANUAL), now)
            ),
            localeEditionId = "en-US",
            maxWatchItems = 25,
            refreshIntervalHours = 3,
            mirrorDiscoverCards = true,
            updatedAtMillis = now
        )
    }
}
