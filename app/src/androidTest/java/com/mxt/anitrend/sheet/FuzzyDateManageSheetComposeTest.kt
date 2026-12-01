@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.sheet

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.model.entity.anilist.meta.FuzzyDate
import com.mxt.anitrend.view.sheet.fuzzyDatePickerSeedMillis
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Calendar
import java.util.TimeZone

@RunWith(AndroidJUnit4::class)
class FuzzyDateManageSheetComposeTest {

    @Test
    fun yearOnlyDateUsesCurrentMonthAndDayAsPickerSeed() {
        val current = currentDate(year = 2026, month = Calendar.FEBRUARY, day = 19)
        val seed = dateAt(fuzzyDatePickerSeedMillis(FuzzyDate(day = 0, month = 0, year = 2024), current))

        assertEquals(2024, seed.get(Calendar.YEAR))
        assertEquals(Calendar.FEBRUARY, seed.get(Calendar.MONTH))
        assertEquals(19, seed.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun monthOnlyDateUsesCurrentDayAsPickerSeed() {
        val current = currentDate(year = 2026, month = Calendar.FEBRUARY, day = 19)
        val seed = dateAt(fuzzyDatePickerSeedMillis(FuzzyDate(day = 0, month = 6, year = 2024), current))

        assertEquals(2024, seed.get(Calendar.YEAR))
        assertEquals(Calendar.JUNE, seed.get(Calendar.MONTH))
        assertEquals(19, seed.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun unsetOrInvalidDatesUseCurrentDateAndClampTheChosenDay() {
        val current = currentDate(year = 2024, month = Calendar.FEBRUARY, day = 19)
        val cleared = dateAt(fuzzyDatePickerSeedMillis(FuzzyDate(day = 0, month = 0, year = 0), current))
        val clamped = dateAt(fuzzyDatePickerSeedMillis(FuzzyDate(day = 31, month = 2, year = 2024), current))

        assertEquals(2024, cleared.get(Calendar.YEAR))
        assertEquals(Calendar.FEBRUARY, cleared.get(Calendar.MONTH))
        assertEquals(19, cleared.get(Calendar.DAY_OF_MONTH))
        assertEquals(29, clamped.get(Calendar.DAY_OF_MONTH))
    }

    private fun currentDate(year: Int, month: Int, day: Int): Calendar = Calendar.getInstance(UTC).apply {
        clear()
        set(year, month, day, 12, 0, 0)
    }

    private fun dateAt(millis: Long): Calendar = Calendar.getInstance(UTC).apply { timeInMillis = millis }

    private companion object {
        val UTC: TimeZone = TimeZone.getTimeZone("UTC")
    }
}
