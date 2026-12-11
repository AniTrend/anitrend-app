@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.ui

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.settings.AccountSettingsChoiceOptions
import com.mxt.anitrend.ui.settings.AccountSettingsScreen
import com.mxt.anitrend.viewmodel.AccountSettingsUiState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccountSettingsDiscardFocusTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun keyboardConfirmationKeepsTheAccountDraft() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var showConfirmation by mutableStateOf(false)
        var kept = false
        var discarded = false

        compose.setContent {
            AniTrendTheme {
                Column {
                    TextButton(onClick = { showConfirmation = true }) { Text("Open account confirmation") }
                    AccountSettingsScreen(
                        state = AccountSettingsUiState(about = "Unsent account draft", aboutDirty = true),
                        adultContentAllowed = true,
                        choices = AccountSettingsChoiceOptions(
                            profileColorLabels = listOf("Blue"),
                            profileColorValues = listOf("blue"),
                            scoreFormatLabels = listOf("10 point"),
                            scoreFormatValues = listOf("POINT_10"),
                            titleLanguageLabels = listOf("Romaji"),
                            titleLanguageValues = listOf("ROMAJI"),
                            rowOrderLabels = listOf("Custom"),
                            rowOrderValues = listOf("CUSTOM"),
                            rowOrderFallbackLabel = "Default",
                        ),
                        saveSuccessVersion = 0,
                        showDiscardConfirmation = showConfirmation,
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
                        onDismissDiscard = {
                            kept = true
                            showConfirmation = false
                        },
                        onDiscardAndClose = {
                            discarded = true
                            showConfirmation = false
                        },
                    )
                }
            }
        }

        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("input keyevent KEYCODE_TAB").use { descriptor ->
                ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
            }
        compose.onNodeWithText("Open account confirmation")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.Enter) }
        compose.onNodeWithText(context.getString(R.string.account_action_keep_editing))
            .assertIsFocused()
            .performKeyInput { pressKey(Key.Enter) }
        compose.onNodeWithText(context.getString(R.string.account_dialog_discard_title)).assertDoesNotExist()
        compose.onNodeWithText("Unsent account draft").assertIsDisplayed()
        compose.runOnIdle {
            assertTrue("Enter must keep the account draft", kept)
            assertFalse("Enter must not discard the account draft", discarded)
        }
    }
}
