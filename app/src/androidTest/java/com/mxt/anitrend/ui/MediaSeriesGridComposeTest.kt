@file:Suppress("UnstableApiUsage")

package com.mxt.anitrend.ui

import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.R
import com.mxt.anitrend.model.entity.anilist.MediaList
import com.mxt.anitrend.model.entity.anilist.meta.FuzzyDate
import com.mxt.anitrend.model.entity.anilist.meta.ImageBase
import com.mxt.anitrend.model.entity.anilist.meta.MediaTitle
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.ui.character.CharacterRowUiState
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.favourite.FavouriteGridHost
import com.mxt.anitrend.ui.favourite.FavouriteGridSection
import com.mxt.anitrend.ui.media.MediaSeriesGrid
import com.mxt.anitrend.ui.media.StudioRowUiState
import com.mxt.anitrend.ui.mediasearch.MEDIA_SERIES_CARD_TAG
import com.mxt.anitrend.ui.format.EnumLabels
import com.mxt.anitrend.ui.mediasearch.MEDIA_SERIES_COVER_TAG
import com.mxt.anitrend.ui.mediasearch.MEDIA_SERIES_STATUS_TAG
import com.mxt.anitrend.ui.mediasearch.MediaSeriesCardUiState
import com.mxt.anitrend.ui.staff.StaffRowUiState
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.widget.ProgressLayoutTestActivity
import kotlin.time.Duration.Companion.minutes
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MediaSeriesGridComposeTest {
    @Test
    @OptIn(ExperimentalTestApi::class)
    fun mediaSeriesCardRendersIdentityAndRoutesRowClicks() {
        runAndroidComposeUiTest<ProgressLayoutTestActivity>(testTimeout = 3.minutes) {
            val hostActivity = requireNotNull(activity)
            val media = mediaFixture().apply {
                coverImage = ImageBase(
                    extraLarge = "android.resource://${hostActivity.packageName}/${R.drawable.reg_bg}",
                    large = "file:///covers/large.png",
                    medium = null,
                )
            }
            var clicked: MediaSeriesCardUiState? = null
            val releaseStatusColor = AtomicInteger()

            runOnUiThread {
                installMediaGrid(
                    activity = hostActivity,
                    media = media,
                    onMediaClick = { clicked = it },
                    onStatusColor = releaseStatusColor::set,
                )
            }
            waitForIdle()

            onNodeWithTag(MEDIA_SERIES_COVER_TAG, useUnmergedTree = true).assertIsDisplayed()
            onNodeWithContentDescription(
                hostActivity.getString(R.string.media_status_releasing),
                useUnmergedTree = true,
            ).assertIsDisplayed()
            val ratingDescription = listOf(
                "${hostActivity.getString(R.string.title_score)} 85",
                hostActivity.getString(R.string.text_item_not_in_favourites),
                hostActivity.getString(EnumLabels.mediaListStatus(KeyUtil.CURRENT) ?: EnumLabels.unknown),
            ).joinToString(", ")
            onNodeWithContentDescription(ratingDescription, useUnmergedTree = true).assertIsDisplayed()
            val statusStrip = onNodeWithTag(MEDIA_SERIES_STATUS_TAG, useUnmergedTree = true)
                .assertIsDisplayed()
                .captureToImage()
                .asAndroidBitmap()
            val renderedStatusColor = statusStrip.getPixel(statusStrip.width / 2, statusStrip.height / 2)
            statusStrip.recycle()
            assertEquals(releaseStatusColor.get(), renderedStatusColor)
            onNodeWithText("Series Title").assertIsDisplayed()
            onNodeWithText("2024", substring = true).assertIsDisplayed()
            onNodeWithText("12 Episodes", substring = true).assertIsDisplayed()
            onNodeWithTag(MEDIA_SERIES_CARD_TAG, useUnmergedTree = true).performClick()
            assertEquals(501L, clicked?.id)
            assertEquals(KeyUtil.ANIME, clicked?.renderModel?.mediaType)
        }
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun favouriteSectionSwitchReplacesMediaAndComposeGridSurfaces() {
        runAndroidComposeUiTest<ProgressLayoutTestActivity>(testTimeout = 3.minutes) {
            val hostActivity = requireNotNull(activity)
            val selectedSection = mutableStateOf(FavouriteGridSection.ANIME)
            val media = MediaSeriesCardUiState.from(hostActivity, mediaFixture(), null)
            var clicked: MediaSeriesCardUiState? = null
            runOnUiThread {
                installFavouriteGrid(hostActivity, selectedSection, media) { clicked = it }
            }
            waitForIdle()

            onNodeWithTag(MEDIA_SERIES_CARD_TAG, useUnmergedTree = true).assertIsDisplayed()
            onNodeWithTag(MEDIA_SERIES_CARD_TAG, useUnmergedTree = true).performClick()
            assertEquals(501L, clicked?.id)
            assertEquals(KeyUtil.ANIME, clicked?.renderModel?.mediaType)
            onNodeWithText("Series Title").assertIsDisplayed()

            runOnUiThread { selectedSection.value = FavouriteGridSection.CHARACTERS }
            waitForIdle()
            onAllNodesWithTag(MEDIA_SERIES_CARD_TAG, useUnmergedTree = true).assertCountEquals(0)
            onNodeWithText("Favourite Character").assertIsDisplayed()

            runOnUiThread { selectedSection.value = FavouriteGridSection.STAFF }
            waitForIdle()
            onNodeWithText("Favourite Staff").assertIsDisplayed()

            runOnUiThread { selectedSection.value = FavouriteGridSection.STUDIOS }
            waitForIdle()
            onNodeWithText("Favourite Studio").assertIsDisplayed()

            runOnUiThread { selectedSection.value = FavouriteGridSection.MANGA }
            waitForIdle()
            onNodeWithTag(MEDIA_SERIES_CARD_TAG, useUnmergedTree = true).assertIsDisplayed()
            onNodeWithText("Series Title").assertIsDisplayed()
        }
    }

    private fun installMediaGrid(
        activity: ProgressLayoutTestActivity,
        media: MediaBase,
        onMediaClick: (MediaSeriesCardUiState) -> Unit,
        onStatusColor: (Int) -> Unit = {},
    ) {
        activity.setContentView(
            ComposeView(activity).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    AniTrendTheme {
                        val statusColor = MaterialTheme.colorScheme.primary.toArgb()
                        SideEffect { onStatusColor(statusColor) }
                        MediaSeriesGrid(
                            items = listOf(MediaSeriesCardUiState.from(activity, media, null)),
                            listState = rememberLazyGridState(),
                            onMediaClick = onMediaClick,
                            onMediaLongClick = {},
                            onLoadMore = {},
                        )
                    }
                }
            },
        )
    }

    private fun installFavouriteGrid(
        activity: ProgressLayoutTestActivity,
        selectedSection: MutableState<FavouriteGridSection>,
        media: MediaSeriesCardUiState,
        onMediaClick: (MediaSeriesCardUiState) -> Unit,
    ) {
        activity.setContentView(
            ComposeView(activity).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    AniTrendTheme {
                        FavouriteGridHost(
                            section = selectedSection.value,
                            mediaItems = listOf(media),
                            characterItems = listOf(
                                CharacterRowUiState(
                                    id = 2L,
                                    name = "Favourite Character",
                                    imageUrl = null,
                                    isFavourite = false,
                                ),
                            ),
                            staffItems = listOf(
                                StaffRowUiState(
                                    id = 3L,
                                    name = "Favourite Staff",
                                    image = null,
                                    language = null,
                                    isFavourite = false,
                                ),
                            ),
                            studioItems = listOf(
                                StudioRowUiState(id = 4L, name = "Favourite Studio", isFavourite = false),
                            ),
                            gridState = rememberLazyGridState(),
                            mediaColumnsResource = R.integer.grid_giphy_x3,
                            onMediaClick = onMediaClick,
                            onMediaLongClick = {},
                            onCharacterClick = {},
                            onStaffClick = {},
                            onStudioClick = {},
                            onLoadMore = {},
                        )
                    }
                }
            },
        )
    }

    private fun mediaFixture(): MediaBase = MediaBase().apply {
        id = 501L
        type = KeyUtil.ANIME
        title = MediaTitle(null, null, null, "Series Title")
        status = KeyUtil.RELEASING
        format = KeyUtil.TV
        startDate = FuzzyDate(day = 1, month = 4, year = 2024)
        episodes = 12
        mediaListEntry = MediaList().apply { status = KeyUtil.CURRENT }
        averageScore = 85
    }
}
