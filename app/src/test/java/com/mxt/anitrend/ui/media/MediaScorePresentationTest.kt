package com.mxt.anitrend.ui.media

import com.mxt.anitrend.util.KeyUtil
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaScorePresentationTest {
    @Test
    fun `list scores retain their account scale instead of rescaling an already normalized value`() {
        assertEquals("7.5", MediaScorePresentation.forListScore(7.5, KeyUtil.POINT_10_DECIMAL, Locale.US).valueText)
        assertEquals("4", MediaScorePresentation.forListScore(4.8, KeyUtil.POINT_5, Locale.US).valueText)
        val neutral = MediaScorePresentation.forListScore(2.0, KeyUtil.POINT_3, Locale.US)
        assertNull(neutral.valueText)
        assertEquals(ScoreSentiment.NEUTRAL, neutral.sentiment)
        assertEquals("2", neutral.accessibilityLabel)
    }

    @Test
    fun `average percentage scores convert to each numeric account scale`() {
        assertEquals("88", MediaScorePresentation.forAverageScore(88, KeyUtil.POINT_100, Locale.US).valueText)
        assertEquals("8", MediaScorePresentation.forAverageScore(88, KeyUtil.POINT_10, Locale.US).valueText)
        assertEquals("4", MediaScorePresentation.forAverageScore(90, KeyUtil.POINT_5, Locale.US).valueText)
        assertEquals("8.8", MediaScorePresentation.forAverageScore(88, KeyUtil.POINT_10_DECIMAL, Locale.US).valueText)
    }

    @Test
    fun `point three distinguishes unrated and both sentiment transition boundaries`() {
        val boundaries = listOf(
            0 to ScoreSentiment.UNRATED,
            33 to ScoreSentiment.DISLIKED,
            34 to ScoreSentiment.NEUTRAL,
            66 to ScoreSentiment.NEUTRAL,
            67 to ScoreSentiment.LIKED,
            100 to ScoreSentiment.LIKED,
        )
        for ((score, expected) in boundaries) {
            val presentation = MediaScorePresentation.forAverageScore(score, KeyUtil.POINT_3, Locale.US)
            assertNull(presentation.valueText)
            assertEquals("Score $score", expected, presentation.sentiment)
        }
        assertEquals("2", MediaScorePresentation.forAverageScore(50, KeyUtil.POINT_3, Locale.US).accessibilityLabel)
    }

    @Test
    fun `score text follows decimal separators and integer digits of the active locale`() {
        assertEquals("7,5", MediaScorePresentation.forListScore(7.5, KeyUtil.POINT_10_DECIMAL, Locale.GERMANY).valueText)
        assertEquals("8,8", MediaScorePresentation.forAverageScore(88, KeyUtil.POINT_10_DECIMAL, Locale.GERMANY).valueText)
        assertEquals("٨٨", MediaScorePresentation.forAverageScore(88, KeyUtil.POINT_100, Locale.forLanguageTag("ar")).valueText)
    }

    @Test
    fun `guest averages stay on the raw percentage scale`() {
        val presentation = MediaScorePresentation.forAverageScore(85, null, Locale.US)
        assertEquals("85", presentation.valueText)
        assertNull(presentation.sentiment)
    }
}
