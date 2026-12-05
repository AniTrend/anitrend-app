@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.widget

import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.profile.AboutPanelStats
import com.mxt.anitrend.ui.profile.AboutPanelStatsRow
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AboutPanelWidgetComposeTest {
    @Test
    @OptIn(ExperimentalTestApi::class)
    fun aboutStatsExposeFormattedValuesAndRouteEachAction() {
        val clickedStats = CopyOnWriteArrayList<String>()
        val stats = AboutPanelStats(
            followingCount = "1.2 K",
            followersCount = "36",
            favouritesCount = "0",
        )

        runAndroidComposeUiTest<ProgressLayoutTestActivity> {
            val hostActivity = requireNotNull(activity)
            runOnUiThread {
                hostActivity.setContentView(
                    ComposeView(hostActivity).apply {
                        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                        setContent {
                            AniTrendTheme {
                                AboutPanelStatsRow(
                                    stats = stats,
                                    onFollowingClick = { clickedStats += "following" },
                                    onFollowersClick = { clickedStats += "followers" },
                                    onFavouritesClick = { clickedStats += "favourites" },
                                )
                            }
                        }
                    },
                )
            }
            waitForIdle()

            val renderedStats = listOf(
                R.string.following to "1.2 K",
                R.string.followers to "36",
                R.string.favourites to "0",
            )
            renderedStats.forEach { (labelResource, count) ->
                val label = hostActivity.getString(labelResource)
                val stat = onNodeWithContentDescription(label)
                    .assertIsDisplayed()
                    .assertHasClickAction()
                assertEquals(count, stat.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
                onNodeWithText(count, useUnmergedTree = true).assertIsDisplayed()
            }

            onNodeWithContentDescription(hostActivity.getString(R.string.following)).performClick()
            onNodeWithContentDescription(hostActivity.getString(R.string.followers)).performClick()
            onNodeWithContentDescription(hostActivity.getString(R.string.favourites)).performClick()
            runOnIdle {
                assertEquals(listOf("following", "followers", "favourites"), clickedStats.toList())
            }
        }
    }
}
