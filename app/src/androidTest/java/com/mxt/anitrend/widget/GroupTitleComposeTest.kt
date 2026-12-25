@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.widget

import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.media.GroupTitleRow
import kotlin.time.Duration.Companion.minutes
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GroupTitleComposeTest {

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun groupHeadersExposeTitlesAndOnlyPositiveCounts() {
        runAndroidComposeUiTest<ProgressLayoutTestActivity>(testTimeout = 3.minutes) {
            val hostActivity = requireNotNull(activity)
            runOnUiThread {
                hostActivity.setContentView(
                    ComposeView(hostActivity).apply {
                        id = View.generateViewId()
                        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                        setContent {
                            AniTrendTheme {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    GroupTitleRow(title = "Adaptations", count = 20)
                                    GroupTitleRow(title = "1984", count = 0)
                                }
                            }
                        }
                    },
                )
            }
            waitForIdle()

            onNodeWithText("Adaptations", substring = true).assertIsDisplayed()
            onNodeWithText("20").assertIsDisplayed()
            onNodeWithText("1984").assertIsDisplayed()
            onNodeWithText("0").assertDoesNotExist()
        }
    }

    @Test
    fun longRoleAndCountRemainReadableAtLargeTextInLtr() {
        assertLargeRoleLayout(LayoutDirection.Ltr)
    }

    @Test
    fun longRoleAndCountRemainReadableAtLargeTextInRtl() {
        assertLargeRoleLayout(LayoutDirection.Rtl)
    }

    @OptIn(ExperimentalTestApi::class)
    private fun assertLargeRoleLayout(direction: LayoutDirection) {
        val role = "Theme Song Performance (Brazilian Portuguese; ED6, ED9)"
        runAndroidComposeUiTest<ProgressLayoutTestActivity>(testTimeout = 3.minutes) {
            val hostActivity = requireNotNull(activity)
            runOnUiThread {
                hostActivity.setContentView(
                    ComposeView(hostActivity).apply {
                        id = View.generateViewId()
                        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                        setContent {
                            val density = LocalDensity.current
                            CompositionLocalProvider(
                                LocalDensity provides Density(density.density, fontScale = 2f),
                                LocalLayoutDirection provides direction,
                            ) {
                                AniTrendTheme {
                                    GroupTitleRow(
                                        title = role,
                                        count = 12,
                                        modifier = Modifier.width(360.dp).padding(horizontal = 16.dp),
                                    )
                                }
                            }
                        }
                    },
                )
            }
            waitForIdle()

            val layouts = mutableListOf<TextLayoutResult>()
            val title = onNodeWithText(role)
            title.assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertFalse("the complete role must be visible", layouts.single().hasVisualOverflow)
            assertTrue("the long role must wrap at 200% text", layouts.single().lineCount > 1)

            val titleBounds = title.fetchSemanticsNode().boundsInRoot
            val countBounds = onNodeWithText("12").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val separated = if (direction == LayoutDirection.Ltr) {
                titleBounds.right <= countBounds.left
            } else {
                countBounds.right <= titleBounds.left
            }
            assertTrue("the role and count must not overlap in $direction", separated)
        }
    }
}
