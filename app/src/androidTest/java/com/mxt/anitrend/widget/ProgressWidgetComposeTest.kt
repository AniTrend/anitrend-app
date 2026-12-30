@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.widget

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.medialist.MediaListNumericControl
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProgressWidgetComposeTest {
    @Test
    @OptIn(ExperimentalTestApi::class)
    fun numericControlAcceptsInputShowsBoundsAndRoutesAccessibleSteppers() {
        val value = mutableStateOf(TextFieldValue("1"))
        val maximum = mutableStateOf<String?>("/ 12")
        val stepActions = CopyOnWriteArrayList<String>()

        runAndroidComposeUiTest<ProgressLayoutTestActivity> {
            val hostActivity = requireNotNull(activity)
            runOnUiThread {
                hostActivity.setContentView(
                    ComposeView(hostActivity).apply {
                        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                        setContent {
                            AniTrendTheme {
                                MediaListNumericControl(
                                    value = value.value,
                                    maximumLabel = maximum.value,
                                    keyboardType = KeyboardType.Number,
                                    onValueChange = { value.value = it },
                                    onDecrement = { stepActions += "decrement" },
                                    onIncrement = { stepActions += "increment" },
                                )
                            }
                        }
                    },
                )
            }
            waitForIdle()

            val input = onNodeWithText("1", useUnmergedTree = true).assertIsDisplayed()
            onNodeWithText("/ 12", useUnmergedTree = true).assertIsDisplayed()
            input.performTextReplacement("2")
            runOnIdle { assertEquals("2", value.value.text) }

            onNodeWithContentDescription(hostActivity.getString(R.string.action_decrement))
                .assertIsDisplayed()
                .assertHasClickAction()
                .performClick()
            onNodeWithContentDescription(hostActivity.getString(R.string.action_increment))
                .assertIsDisplayed()
                .assertHasClickAction()
                .performClick()
            runOnIdle { assertEquals(listOf("decrement", "increment"), stepActions.toList()) }

            runOnUiThread { maximum.value = null }
            waitForIdle()
            onNodeWithText("/ 12", useUnmergedTree = true).assertDoesNotExist()
        }
    }
}
