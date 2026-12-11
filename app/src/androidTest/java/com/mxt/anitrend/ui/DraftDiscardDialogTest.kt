@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.ui

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.composer.DraftDiscardDialog
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DraftDiscardDialogTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun enterOnNewConfirmationKeepsTheDraftInsteadOfDiscarding() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var showDialog by mutableStateOf(false)
        var kept = false
        var discarded = false

        compose.setContent {
            AniTrendTheme {
                TextButton(onClick = { showDialog = true }) { Text("Open confirmation") }
                if (showDialog) {
                    DraftDiscardDialog(
                        onKeepEditing = {
                            kept = true
                            showDialog = false
                        },
                        onDiscard = {
                            discarded = true
                            showDialog = false
                        },
                    )
                }
            }
        }

        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("input keyevent KEYCODE_TAB").use { descriptor ->
                ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
            }
        compose.onNodeWithText("Open confirmation")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.Enter) }
        compose.onNodeWithText(context.getString(R.string.action_composer_keep_editing))
            .assertIsFocused()
            .performKeyInput { pressKey(Key.Enter) }
        compose.onNodeWithText(context.getString(R.string.title_composer_discard)).assertDoesNotExist()
        compose.runOnIdle {
            assertTrue("Enter must keep the draft", kept)
            assertFalse("Enter must not discard the draft", discarded)
        }
    }
}
