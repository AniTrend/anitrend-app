package com.mxt.anitrend.ui

import android.content.Intent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.mxt.anitrend.R
import com.mxt.anitrend.view.activity.index.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The shared empty/error states are Compose content, so settlement is asserted
 * through their accessible text alongside the episode rows.
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class WatchListComposeTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun watchListFeedRendersRowsOrSharedSettledState() {
        val intent = Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_ROUTE, MainActivity.ROUTE_AIRING)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            // The latest-episodes chip navigates to the WatchListFragment.
            val latestEpisodes = InstrumentationRegistry.getInstrumentation().targetContext
                .getString(R.string.airing_title_latest_episodes)
            composeRule.onNodeWithText(latestEpisodes).performClick()
            composeRule.waitForIdle()
            composeRule.waitUntil(30_000L) {
                val rows = composeRule.onAllNodesWithTag(EPISODE_IMAGE_TAG, useUnmergedTree = true)
                    .fetchSemanticsNodes()
                rows.isNotEmpty() || sharedStateVisible()
            }
        }
    }

    private fun sharedStateVisible(): Boolean {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        return composeRule.onAllNodesWithText(context.getString(R.string.layout_empty_response))
            .fetchSemanticsNodes().isNotEmpty() ||
            composeRule.onAllNodesWithText(context.getString(R.string.try_again))
                .fetchSemanticsNodes().isNotEmpty()
    }

    private companion object {
        const val EPISODE_IMAGE_TAG = "episode-row-image"
    }
}
