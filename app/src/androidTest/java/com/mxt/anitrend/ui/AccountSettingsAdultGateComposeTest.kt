@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.ui

import android.content.Context

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.settings.AccountSettingsChoiceOptions
import com.mxt.anitrend.ui.settings.AccountSettingsScreen
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.viewmodel.AccountSettingsUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccountSettingsAdultGateComposeTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun playFlavorOmitsAdultAccountSettingFromTheSemanticsTree() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        composeTestRule.setContent {
            AniTrendTheme(theme = KeyUtil.THEME_LIGHT) {
                AccountSettingsScreen(
                    state = AccountSettingsUiState(displayAdultContent = true),
                    adultContentAllowed = false,
                    choices = accountChoices(),
                    saveSuccessVersion = 0,
                    showDiscardConfirmation = false,
                    onAboutChange = {},
                    onProfileColorSelected = {},
                    onScoreFormatSelected = {},
                    onTitleLanguageSelected = {},
                    onRowOrderSelected = {},
                    onAiringNotificationsChanged = {},
                    onAdultContentChanged = {},
                    onSave = {},
                    onRetry = {},
                    onRequestClose = {},
                    onDismissDiscard = {},
                    onDiscardAndClose = {},
                )
            }
        }

        composeTestRule.onNodeWithText(context.getString(R.string.account_title_display_adult_content))
            .assertDoesNotExist()
        composeTestRule.onNodeWithText(context.getString(R.string.account_summary_display_adult_content))
            .assertDoesNotExist()
    }

    @Test
    fun githubFlavorShowsTheAccountAdultSetting() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        composeTestRule.setContent {
            AniTrendTheme(theme = KeyUtil.THEME_LIGHT) {
                AccountSettingsScreen(
                    state = AccountSettingsUiState(displayAdultContent = true),
                    adultContentAllowed = true,
                    choices = accountChoices(),
                    saveSuccessVersion = 0,
                    showDiscardConfirmation = false,
                    onAboutChange = {},
                    onProfileColorSelected = {},
                    onScoreFormatSelected = {},
                    onTitleLanguageSelected = {},
                    onRowOrderSelected = {},
                    onAiringNotificationsChanged = {},
                    onAdultContentChanged = {},
                    onSave = {},
                    onRetry = {},
                    onRequestClose = {},
                    onDismissDiscard = {},
                    onDiscardAndClose = {},
                )
            }
        }

        composeTestRule.onNodeWithText(context.getString(R.string.account_title_display_adult_content))
            .performScrollTo()
            .assertIsDisplayed()
    }

    private fun accountChoices() = AccountSettingsChoiceOptions(
        profileColorLabels = listOf("Blue"),
        profileColorValues = listOf("blue"),
        scoreFormatLabels = listOf("10 point"),
        scoreFormatValues = listOf("POINT_10"),
        titleLanguageLabels = listOf("Romaji"),
        titleLanguageValues = listOf("ROMAJI"),
        rowOrderLabels = listOf("Custom"),
        rowOrderValues = listOf("CUSTOM"),
        rowOrderFallbackLabel = "Default",
    )
}
