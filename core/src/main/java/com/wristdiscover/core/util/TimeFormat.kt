package com.wristdiscover.core.util

object TimeFormat {
    fun relative(timestampMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        if (timestampMillis <= 0L) return ""
        val diffSec = ((nowMillis - timestampMillis) / 1000L).coerceAtLeast(0L)
        return when {
            diffSec < 60 -> "now"
            diffSec < 3600 -> "${diffSec / 60}m"
            diffSec < 86_400 -> "${diffSec / 3600}h"
            diffSec < 604_800 -> "${diffSec / 86_400}d"
            else -> "${diffSec / 604_800}w"
        }
    }
}
