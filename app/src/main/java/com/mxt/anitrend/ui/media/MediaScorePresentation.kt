package com.mxt.anitrend.ui.media

import com.mxt.anitrend.util.KeyUtil
import java.util.Locale

internal enum class ScoreSentiment {
    UNRATED,
    DISLIKED,
    NEUTRAL,
    LIKED,
}

internal data class MediaScorePresentation(
    val valueText: String?,
    val sentiment: ScoreSentiment?,
    val accessibilityLabel: String,
) {
    companion object {
        fun forListScore(
            score: Double,
            scoreFormat: String?,
            locale: Locale = Locale.getDefault(),
        ): MediaScorePresentation {
            if (scoreFormat == KeyUtil.POINT_3) return forSentimentScore(score.toInt(), locale)
            val value = if (scoreFormat == KeyUtil.POINT_10_DECIMAL) {
                String.format(locale, "%.1f", score)
            } else {
                String.format(locale, "%d", score.toInt())
            }
            return MediaScorePresentation(value, null, value)
        }

        fun forAverageScore(
            score: Int?,
            scoreFormat: String?,
            locale: Locale = Locale.getDefault(),
        ): MediaScorePresentation {
            val averageScore = score ?: 0
            if (scoreFormat == KeyUtil.POINT_3) {
                val normalized = when (averageScore) {
                    0 -> 0
                    in 1..33 -> 1
                    in 34..66 -> 2
                    in 67..100 -> 3
                    else -> averageScore
                }
                return forSentimentScore(normalized, locale)
            }
            val value = if (scoreFormat == KeyUtil.POINT_10_DECIMAL) {
                String.format(locale, "%.1f", averageScore / 10.0)
            } else {
                val scaled = when (scoreFormat) {
                    KeyUtil.POINT_10 -> averageScore / 10
                    KeyUtil.POINT_5 -> averageScore / 20
                    else -> averageScore
                }
                String.format(locale, "%d", scaled)
            }
            return MediaScorePresentation(value, null, value)
        }

        private fun forSentimentScore(value: Int, locale: Locale): MediaScorePresentation = MediaScorePresentation(
            valueText = null,
            sentiment = when (value) {
                0 -> ScoreSentiment.UNRATED
                1 -> ScoreSentiment.DISLIKED
                2 -> ScoreSentiment.NEUTRAL
                3 -> ScoreSentiment.LIKED
                else -> null
            },
            accessibilityLabel = String.format(locale, "%d", value),
        )
    }
}
