@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.widget

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.R
import com.mxt.anitrend.model.entity.anilist.MediaTag
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.media.TagGrid
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TagGridComposeTest {
    @Test
    @OptIn(ExperimentalTestApi::class)
    fun tagRowsExposeNameRankAndSpoilerStateSemantics() {
        runAndroidComposeUiTest<ProgressLayoutTestActivity> {
            val hostActivity = requireNotNull(activity)
            runOnUiThread {
                installTagGrid(
                    activity = hostActivity,
                    tags = sampleTags,
                    onTagClick = {},
                )
            }
            waitForIdle()

            onNodeWithText("High School").assertIsDisplayed()
            onNodeWithText("80%").assertIsDisplayed()
            onNodeWithText("Mystery Story").assertIsDisplayed()
            onNodeWithText("45%").assertIsDisplayed()
            onNodeWithText("Mystery Story", useUnmergedTree = true)
                .assert(
                    SemanticsMatcher.expectValue(
                        SemanticsProperties.StateDescription,
                        hostActivity.getString(R.string.title_bottom_sheet_spoiler),
                    ),
                )
            val tagNameBounds = onNodeWithText("Mystery Story", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val tagRankBounds = onNodeWithText("45%", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertTrue("tag name must not overlap rank", tagNameBounds.right < tagRankBounds.left)
        }
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun tagClickRoutesTheSelectedNameToOwner() {
        val openedTags = CopyOnWriteArrayList<String>()

        runAndroidComposeUiTest<ProgressLayoutTestActivity> {
            val hostActivity = requireNotNull(activity)
            runOnUiThread {
                installTagGrid(
                    activity = hostActivity,
                    tags = sampleTags,
                    onTagClick = { tag -> openedTags += tag.name.orEmpty() },
                )
            }
            waitForIdle()

            onNodeWithText("High School").performClick()

            runOnIdle { assertEquals(listOf("High School"), openedTags.toList()) }
        }
    }

    private fun installTagGrid(
        activity: ProgressLayoutTestActivity,
        tags: List<MediaTag>,
        onTagClick: (MediaTag) -> Unit,
    ) {
        activity.setContentView(
            ComposeView(activity).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    AniTrendTheme {
                        TagGrid(
                            tags = tags,
                            modifier = Modifier.fillMaxSize(),
                            onTagClick = onTagClick,
                        )
                    }
                }
            },
        )
    }

    private companion object {
        val sampleTags =
            listOf(
                MediaTag(name = "High School", rank = 80),
                MediaTag(name = "Mystery Story", rank = 45, isMediaSpoiler = true),
            )
    }
}
