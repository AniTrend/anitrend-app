package com.mxt.anitrend.util.date

import com.mxt.anitrend.domain.model.FuzzyDateRecord
import com.mxt.anitrend.util.KeyUtil
import java.util.GregorianCalendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class DateUtilSeasonYearTest {
    @Test
    fun `fresh seasonal defaults cross calendar boundaries together without changing the captured calendar`() {
        val boundaries = listOf(
            Boundary(2025, 11, 30, KeyUtil.FALL, 2025),
            Boundary(2025, 12, 1, KeyUtil.WINTER, 2026),
            Boundary(2025, 12, 31, KeyUtil.WINTER, 2026),
            Boundary(2026, 1, 1, KeyUtil.WINTER, 2026),
            Boundary(2026, 2, 28, KeyUtil.WINTER, 2026),
            Boundary(2026, 3, 1, KeyUtil.SPRING, 2026),
            Boundary(2026, 5, 31, KeyUtil.SPRING, 2026),
            Boundary(2026, 6, 1, KeyUtil.SUMMER, 2026),
            Boundary(2026, 8, 31, KeyUtil.SUMMER, 2026),
            Boundary(2026, 9, 1, KeyUtil.FALL, 2026),
        )
        for (boundary in boundaries) {
            val calendar = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
                clear()
                set(boundary.year, boundary.month - 1, boundary.day, 23, 59, 59)
            }
            val capturedTime = calendar.timeInMillis
            assertEquals(
                "${boundary.year}-${boundary.month}-${boundary.day}",
                DateUtil.SeasonYear(boundary.season, boundary.seasonYear),
                DateUtil.currentSeasonYear(calendar),
            )
            assertEquals(capturedTime, calendar.timeInMillis)
        }
    }

    @Test
    fun `release metadata keeps the actual release year for a December title`() {
        assertEquals(
            DateUtil.SeasonYear(KeyUtil.WINTER, 2025),
            DateUtil.mediaSeason(FuzzyDateRecord(year = 2025, month = 12, day = 1)),
        )
    }

    private data class Boundary(
        val year: Int,
        val month: Int,
        val day: Int,
        val season: String,
        val seasonYear: Int,
    )
}
