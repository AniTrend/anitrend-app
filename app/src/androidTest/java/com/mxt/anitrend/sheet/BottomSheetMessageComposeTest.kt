@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.sheet

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.view.text.RichMarkdownTextView
import com.mxt.anitrend.base.interfaces.event.BottomSheetChoice
import com.mxt.anitrend.view.sheet.BottomSheetMessage
import com.mxt.anitrend.widget.ProgressLayoutTestActivity
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.containsString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BottomSheetMessageComposeTest {
    @get:Rule
    val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun positiveActionRendersProductionMessageAndDismissesAfterCallback() {
        assertActionRendersMessageAndDismisses(positive = true)
    }

    @Test
    fun negativeActionRendersProductionMessageAndDismissesAfterCallback() {
        assertActionRendersMessageAndDismisses(positive = false)
    }

    private fun assertActionRendersMessageAndDismisses(positive: Boolean) {
        var positiveCalls = 0
        var negativeCalls = 0
        var callbackSawVisibleSheet = false
        var sheet: BottomSheetMessage? = null
        val choice = object : BottomSheetChoice {
            override fun onPositiveButton() {
                positiveCalls++
                callbackSawVisibleSheet = sheet?.dialog?.isShowing == true
            }

            override fun onNegativeButton() {
                negativeCalls++
                callbackSawVisibleSheet = sheet?.dialog?.isShowing == true
            }
        }

        ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
            scenario.onActivity { host ->
                sheet = showMessageSheet(host, choice)
            }

            val context = instrumentation.targetContext
            val title = context.getString(R.string.drawer_signout_title)
            compose.waitUntil(TIMEOUT_MS) {
                compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText(title).assertIsDisplayed()
            onView(isAssignableFrom(RichMarkdownTextView::class.java))
                .inRoot(isDialog())
                .check(
                    matches(
                        allOf(
                            isDisplayed(),
                            withText(containsString(context.getString(R.string.drawer_signout_text))),
                        ),
                    ),
                )

            val positiveLabel = context.getString(R.string.Yes)
            val negativeLabel = context.getString(R.string.No)
            compose.onNodeWithText(positiveLabel).assertIsDisplayed()
            compose.onNodeWithText(negativeLabel).assertIsDisplayed()
            compose.onNodeWithText(if (positive) positiveLabel else negativeLabel).performClick()
            compose.waitForIdle()

            assertEquals(if (positive) 1 else 0, positiveCalls)
            assertEquals(if (positive) 0 else 1, negativeCalls)
            assertTrue(callbackSawVisibleSheet)
            compose.waitUntil(TIMEOUT_MS) {
                var isAdded = true
                scenario.onActivity { isAdded = requireNotNull(sheet).isAdded }
                !isAdded
            }
        }
    }

    private fun showMessageSheet(
        activity: FragmentActivity,
        choice: BottomSheetChoice,
    ): BottomSheetMessage {
        val message = BottomSheetMessage.Builder()
            .setText(R.string.drawer_signout_text)
            .setTitle(R.string.drawer_signout_title)
            .setPositiveText(R.string.Yes)
            .setNegativeText(R.string.No)
            .buildWithCallback(choice) as BottomSheetMessage
        message.show(activity.supportFragmentManager, SHEET_TAG)
        return message
    }

    private companion object {
        const val SHEET_TAG = "message-sheet-regression-test"
        const val TIMEOUT_MS = 8_000L
    }
}
