package com.mxt.anitrend.view.fragment.list

import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.date.DateUtil
import com.mxt.anitrend.view.sheet.MediaFilterSheetResult
import java.util.GregorianCalendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class AnimeBrowseSelectionTest {
    @Test
    fun `fresh anime entry uses current season and December associated year`() {
        val calendar = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(2025, GregorianCalendar.DECEMBER, 1)
        }

        assertEquals(
            AnimeBrowseSelection(KeyUtil.WINTER, 2026),
            resolveAnimeBrowseSelection(
                restoredSeason = null,
                restoredSeasonYear = null,
                incomingSeason = null,
                incomingSeasonYear = null,
                current = DateUtil.currentSeasonYear(calendar),
            ),
        )
    }

    @Test
    fun `explicit incoming season and year override fresh calendar defaults`() {
        assertEquals(
            AnimeBrowseSelection(KeyUtil.FALL, 2023),
            resolveAnimeBrowseSelection(
                restoredSeason = null,
                restoredSeasonYear = null,
                incomingSeason = KeyUtil.FALL,
                incomingSeasonYear = 2023,
                current = DateUtil.SeasonYear(KeyUtil.SPRING, 2026),
            ),
        )
    }

    @Test
    fun `restored active screen filters override incoming filters`() {
        assertEquals(
            AnimeBrowseSelection(KeyUtil.SUMMER, 2024),
            resolveAnimeBrowseSelection(
                restoredSeason = KeyUtil.SUMMER,
                restoredSeasonYear = 2024,
                incomingSeason = KeyUtil.WINTER,
                incomingSeasonYear = 2027,
                current = DateUtil.SeasonYear(KeyUtil.SPRING, 2026),
            ),
        )
    }

    @Test
    fun `invalid saved values fall back to explicit input before fresh defaults`() {
        assertEquals(
            AnimeBrowseSelection(KeyUtil.FALL, 2023),
            resolveAnimeBrowseSelection(
                restoredSeason = "NOT_A_SEASON",
                restoredSeasonYear = 0,
                incomingSeason = KeyUtil.FALL,
                incomingSeasonYear = 2023,
                current = DateUtil.SeasonYear(KeyUtil.SPRING, 2026),
            ),
        )
    }

    @Test
    fun `year filter reset restores the captured anime season year`() {
        assertEquals(
            true to 2026,
            resolveSingleFilterYear(
                action = MediaFilterSheetResult.ACTION_RESET,
                selectedIndex = -1,
                years = listOf(2024, 2025, 2026),
                defaultYear = 2026,
            ),
        )
    }
}
