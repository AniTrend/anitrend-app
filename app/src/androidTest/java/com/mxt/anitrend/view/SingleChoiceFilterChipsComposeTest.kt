package com.mxt.anitrend.view

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class SingleChoiceFilterChipsComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun selectingAnotherChipMovesSelectedSemanticsAndDispatchesItsValue() {
        var callbackValue: String? = null
        composeRule.setContent {
            AniTrendTheme {
                var selected by remember { mutableStateOf("Anime") }
                SingleChoiceFilterChips(
                    options = listOf("All", "Anime", "Manga"),
                    selected = selected,
                    label = { it },
                    onSelected = {
                        callbackValue = it
                        selected = it
                    },
                )
            }
        }

        composeRule.onNodeWithText("Anime").assertIsSelected()
        composeRule.onNodeWithText("Manga").assertIsNotSelected().performClick()
        composeRule.onNodeWithText("Anime").assertIsNotSelected()
        composeRule.onNodeWithText("Manga").assertIsSelected()
        composeRule.runOnIdle { assertEquals("Manga", callbackValue) }
    }

    @Test
    fun allChipEmitsNullForTheUnfilteredSelection() {
        var callbackStatus: String? = "CURRENT"
        composeRule.setContent {
            AniTrendTheme {
                var selectedStatus by remember { mutableStateOf<String?>("CURRENT") }
                SingleChoiceFilterChips(
                    options = listOf<String?>(null, "CURRENT"),
                    selected = selectedStatus,
                    label = { it ?: "All" },
                    onSelected = {
                        callbackStatus = it
                        selectedStatus = it
                    },
                )
            }
        }

        composeRule.onNodeWithText("All").performClick()
        composeRule.onNodeWithText("All").assertIsSelected()
        composeRule.runOnIdle { assertNull(callbackStatus) }
    }
}
