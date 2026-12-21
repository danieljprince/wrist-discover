package com.wristdiscover.core.engine

import java.util.Locale

data class ExtractedKeyword(
    val term: String,
    val weight: Double
)

object KeywordExtractor {

    private val englishStopwords = setOf(
        "the", "and", "for", "that", "this", "with", "you", "your", "are", "was", "were",
        "have", "has", "had", "not", "but", "what", "all", "can", "when", "who", "how",
        "why", "will", "just", "from", "they", "been", "more", "some", "into", "about",
        "over", "after", "before", "between", "under", "again", "then", "than", "also",
        "very", "much", "many", "most", "such", "only", "new", "now", "out", "our", "its",
        "his", "her", "their", "them", "these", "those", "here", "there", "where", "which",
        "while", "could", "would", "should", "might", "may", "must", "does", "did", "done",
        "get", "gets", "got", "going", "make", "makes", "made", "take", "takes", "took",
        "says", "said", "say", "report", "reports", "news", "update", "updates", "latest",
        "today", "week", "month", "year", "years", "day", "days", "time", "first", "last",
        "next", "back", "down", "still", "even", "even", "need", "needs", "want", "wants",
        "look", "looks", "know", "like", "good", "best", "top", "big", "full", "live",
        "watch", "read", "video", "photo", "photos", "review", "guide", "heres", "here",
        "things", "ways", "every", "one", "two", "three", "four", "five", "six", "seven",
        "eight", "nine", "ten", "million", "billion", "percent", "right", "left", "high",
        "low", "set", "off", "via", "per", "amp", "com", "www", "http", "https", "youtube",
        "google", "search", "visited", "watched", "discovered"
    )

    private val hebrewStopwords = setOf(
        "של", "על", "את", "עם", "לא", "כי", "הוא", "היא", "הם", "הן", "אני", "אנחנו",
        "אתה", "אתם", "זה", "זו", "זאת", "אלה", "אלו", "גם", "רק", "עוד", "כבר", "כל",
        "אבל", "או", "אם", "עד", "מן", "אל", "בין", "אחרי", "לפני", "כדי", "כמו", "יותר",
        "פחות", "אחד", "אחת", "שני", "שתי", "איך", "מה", "מי", "למה", "מתי", "איפה",
        "היה", "היו", "יהיה", "יש", "אין", "כך", "כך", "בלי", "דרך", "תוך", "לפי", "דיווח",
        "חדשות", "היום", "שנה", "שנים", "יום", "ימים", "שבוע", "חודש", "צפו", "קראו"
    )

    private val noisePatterns = listOf(
        Regex("\\s+[-–—|]\\s+[^-–—|]{2,36}$"), // trailing " - Publisher"
        Regex("https?://\\S+")
    )

    private val tokenRegex = Regex("[\\p{L}\\p{N}][\\p{L}\\p{N}+#.'’-]*")

    fun cleanTitle(raw: String): String {
        var cleaned = raw.trim().replace(Regex("\\s+"), " ")
        for (pattern in noisePatterns) {
            cleaned = pattern.replace(cleaned, "")
        }
        return cleaned.trim()
    }

    fun extract(text: String, maxKeywords: Int = 8): List<ExtractedKeyword> {
        val cleaned = cleanTitle(text)
        if (cleaned.length < 4) return emptyList()

        val rawTokens = tokenRegex.findAll(cleaned).map { it.value }.toList()
        val scores = LinkedHashMap<String, Double>()
        val keptTokens = mutableListOf<Pair<String, Boolean>>()

        for (raw in rawTokens) {
            val stripped = raw.trim('\'', '’', '.', ',', ':', ';', '!', '?')
            val lower = stripped.lowercase(Locale.ROOT)
            val isHebrew = stripped.any { it in '\u0590'..'\u05FF' }
            val minLen = if (isHebrew) 2 else 3

            val isStop = lower.length < minLen ||
                lower.all { it.isDigit() } ||
                lower in englishStopwords ||
                lower in hebrewStopwords

            if (!isStop) {
                val isProper = stripped.first().isUpperCase() || stripped.any { it.isDigit() }
                val baseWeight = when {
                    stripped.length >= 2 && stripped.all { it.isUpperCase() && it.isLetter() } -> 1.45 // Acronyms like AI, NASA, NBA
                    isProper -> 1.25
                    else -> 1.0
                }
                val display = normalizeDisplay(stripped)
                scores[display] = (scores[display] ?: 0.0) + baseWeight
                keptTokens.add(display to isProper)
            } else {
                keptTokens.add("" to false)
            }
        }

        // Add strong adjacent proper-noun / topic bigrams (e.g. "Pixel Watch", "Wear OS", "Open Source")
        for (i in 0 until keptTokens.size - 1) {
            val (a, aProper) = keptTokens[i]
            val (b, bProper) = keptTokens[i + 1]
            if (a.isNotEmpty() && b.isNotEmpty() && (aProper || bProper)) {
                val phrase = "$a $b"
                if (phrase.length in 5..36) {
                    scores[phrase] = (scores[phrase] ?: 0.0) + 1.6
                }
            }
        }

        // Case-insensitive dedup keeping highest score & best casing
        val dedup = mutableMapOf<String, ExtractedKeyword>()
        for ((term, weight) in scores) {
            val key = term.lowercase(Locale.ROOT)
            val existing = dedup[key]
            if (existing == null || weight > existing.weight) {
                dedup[key] = ExtractedKeyword(term, weight)
            }
        }

        return dedup.values
            .sortedByDescending { it.weight }
            .take(maxKeywords)
    }

    private fun normalizeDisplay(token: String): String {
        val cleaned = token.removeSuffix("'s").removeSuffix("’s")
        return when {
            cleaned.length in 2..5 && cleaned.all { it.isUpperCase() && it.isLetter() } -> cleaned
            cleaned.any { it in '\u0590'..'\u05FF' } -> cleaned
            else -> cleaned.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
        }
    }
}
