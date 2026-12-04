package com.mxt.anitrend.ui

import androidx.compose.runtime.remember
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mxt.anitrend.R
import com.mxt.anitrend.domain.model.FuzzyDateRecord
import com.mxt.anitrend.domain.model.MediaSearchItemUiModel
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.mediasearch.MEDIA_SERIES_CARD_TAG
import com.mxt.anitrend.ui.mediasearch.MEDIA_SERIES_COVER_TAG
import com.mxt.anitrend.ui.mediasearch.MediaSearchPagingList
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.widget.ProgressLayoutTestActivity
import java.util.Locale
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** User-visible search-card identity, date metadata, and callback routing. */
@RunWith(AndroidJUnit4::class)
class MediaSearchListComposeTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun searchCardsRenderTitleAndCurrentDateMetadata() {
        runAndroidComposeUiTest<ProgressLayoutTestActivity> {
            val hostActivity = requireNotNull(activity)
            runOnUiThread {
                installCards(
                    activity = hostActivity,
                    items = listOf(item(id = 1L, title = "Series One", episodes = 12)),
                )
            }
            waitForIdle()

            onNodeWithText("Series One").assertIsDisplayed()
            onNodeWithText(caption("2024", context.getString(R.string.text_anime_episodes, 12))).assertIsDisplayed()
        }
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun searchCardsRenderAllTitlesAndAccessibleAverageScore() {
        runAndroidComposeUiTest<ProgressLayoutTestActivity> {
            val hostActivity = requireNotNull(activity)
            runOnUiThread {
                installCards(
                    activity = hostActivity,
                    items = listOf(
                        item(id = 1L, title = "Search result 1"),
                        item(id = 2L, title = "Search result 2"),
                        item(id = 3L, title = "Search result 3"),
                        item(id = 4L, title = "Search result 4"),
                    ),
                )
            }
            waitForIdle()

            onAllNodesWithText("Search result", substring = true).assertCountEquals(4)
            val score = "${context.getString(R.string.title_score)} 85"
            for (id in 1..4) {
                onNode(hasText("Search result $id") and hasContentDescription(score, substring = true))
                    .assertIsDisplayed()
            }
        }
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun coverlessSearchCardKeepsPortraitArtworkSpace() {
        runAndroidComposeUiTest<ProgressLayoutTestActivity> {
            val hostActivity = requireNotNull(activity)
            runOnUiThread {
                installCards(
                    activity = hostActivity,
                    items = listOf(item(id = 1L)),
                )
            }
            waitForIdle()

            val coverBounds = onNodeWithTag(MEDIA_SERIES_COVER_TAG, useUnmergedTree = true)
                .assertIsDisplayed()
                .fetchSemanticsNode()
                .boundsInRoot
            assertEquals(
                "A card without artwork retains portrait cover proportions",
                1.37f,
                coverBounds.height / coverBounds.width,
                0.02f,
            )
        }
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun cardClickAndLongClickRouteToConsumers() {
        runAndroidComposeUiTest<ProgressLayoutTestActivity> {
            val hostActivity = requireNotNull(activity)
            var clicked = -1L
            var longClicked = -1L
            runOnUiThread {
                installCards(
                    activity = hostActivity,
                    items = listOf(item(id = 9L)),
                    onMediaClick = { clicked = it.id },
                    onMediaLongClick = { longClicked = it.id },
                )
            }
            waitForIdle()

            onNodeWithTag(MEDIA_SERIES_CARD_TAG).performClick()
            assertEquals(9L, clicked)
            assertEquals(-1L, longClicked)

            onNodeWithTag(MEDIA_SERIES_CARD_TAG).performTouchInput { longClick() }
            assertEquals(9L, longClicked)
        }
    }

    private fun caption(year: String, typeText: String): String = String.format(Locale.getDefault(), "%s - %s", year, typeText)

    private fun installCards(
        activity: ProgressLayoutTestActivity,
        items: List<MediaSearchItemUiModel>,
        onMediaClick: (MediaSearchItemUiModel) -> Unit = {},
        onMediaLongClick: (MediaSearchItemUiModel) -> Unit = {},
    ) {
        activity.setContentView(
            ComposeView(activity).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    AniTrendTheme {
                        val lazyPagingItems = remember { flowOf(PagingData.from(items)) }
                            .collectAsLazyPagingItems()
                        MediaSearchPagingList(
                            lazyPagingItems = lazyPagingItems,
                            scoreFormat = null,
                            onMediaClick = onMediaClick,
                            onMediaLongClick = onMediaLongClick,
                        )
                    }
                }
            },
        )
    }

    private fun item(
        id: Long,
        title: String = "Series One",
        episodes: Int = 0,
    ): MediaSearchItemUiModel = MediaSearchItemUiModel(
        id = id,
        title = title,
        titleEnglish = null,
        titleOriginal = null,
        coverImage = null,
        mediaType = KeyUtil.ANIME,
        mediaFormat = KeyUtil.TV,
        mediaStatus = KeyUtil.RELEASING,
        mediaEpisodes = episodes,
        mediaChapters = 0,
        mediaVolumes = 0,
        mediaStartDate = FuzzyDateRecord(day = 1, month = 1, year = 2024),
        averageScore = 85,
        isFavourite = true,
    )
}
