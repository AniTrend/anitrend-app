package com.mxt.anitrend.view.activity.base

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.material3.R as Media3Material3R
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VideoPlayerControlsComposeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @OptIn(UnstableApi::class)
    @Test
    fun seekControlsExposeLocalizedDescriptionsWithTheirActualIncrements() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val player = ExoPlayer.Builder(context).build()

        try {
            composeRule.setContent {
                MaterialTheme {
                    VideoPlayerContent(player)
                }
            }

            lateinit var seekBackDescription: String
            lateinit var seekForwardDescription: String
            composeRule.runOnIdle {
                val seekBackSeconds = (player.seekBackIncrement / 1_000).toInt()
                val seekForwardSeconds = (player.seekForwardIncrement / 1_000).toInt()
                seekBackDescription = context.resources.getQuantityString(
                    Media3Material3R.plurals.seek_back_by_amount_button,
                    seekBackSeconds,
                    seekBackSeconds,
                )
                seekForwardDescription = context.resources.getQuantityString(
                    Media3Material3R.plurals.seek_forward_by_amount_button,
                    seekForwardSeconds,
                    seekForwardSeconds,
                )
            }

            composeRule.onNodeWithContentDescription(seekBackDescription).assertIsDisplayed()
            composeRule.onNodeWithContentDescription(seekForwardDescription).assertIsDisplayed()
        } finally {
            composeRule.runOnIdle { player.release() }
        }
    }
}
