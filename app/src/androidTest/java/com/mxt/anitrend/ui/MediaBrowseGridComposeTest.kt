@file:Suppress("UnstableApiUsage")

package com.mxt.anitrend.ui

import android.content.res.Configuration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.R
import com.mxt.anitrend.model.entity.anilist.MediaList
import com.mxt.anitrend.model.entity.anilist.meta.AiringSchedule
import com.mxt.anitrend.model.entity.anilist.meta.FuzzyDate
import com.mxt.anitrend.model.entity.anilist.meta.MediaTitle
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.mediabrowse.MEDIA_BROWSE_AIRING_TAG
import com.mxt.anitrend.ui.mediabrowse.MEDIA_BROWSE_CARD_TAG
import com.mxt.anitrend.ui.mediabrowse.MediaBrowseGrid
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.widget.ProgressLayoutTestActivity
import kotlin.time.Duration.Companion.minutes
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MediaBrowseGridComposeTest {

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun browseCardsRenderIdentityMetadataAndRouteActions() {
        runAndroidComposeUiTest<ProgressLayoutTestActivity>(testTimeout = 3.minutes) {
            val hostActivity = requireNotNull(activity)
            val items = mutableStateOf(listOf(mediaFixture(KeyUtil.ANIME)), referentialEqualityPolicy())
            var clickedId: Long? = null
            var longClickedId: Long? = null

            runOnUiThread {
                hostActivity.setContentView(
                    ComposeView(hostActivity).apply {
                        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                        setContent {
                            AniTrendTheme {
                                MediaBrowseGrid(
                                    items = items.value,
                                    isCompatType = false,
                                    style = KeyUtil.LIST_VIEW_STYLE_DEFAULT,
                                    scoreFormat = null,
                                    columnsResource = R.integer.single_list_x1,
                                    onMediaClick = { clickedId = it.id },
                                    onMediaLongClick = { longClickedId = it.id },
                                    onLoadMore = {},
                                )
                            }
                        }
                    },
                )
            }
            waitForIdle()

            onNodeWithTag(MEDIA_BROWSE_CARD_TAG, useUnmergedTree = true).assertIsDisplayed()
            onNodeWithText("Browse Series").assertIsDisplayed()
            onNodeWithText(hostActivity.getString(R.string.media_status_releasing)).assertIsDisplayed()
            onNodeWithText("2024", substring = true).assertIsDisplayed()
            onNodeWithTag(MEDIA_BROWSE_CARD_TAG, useUnmergedTree = true).performClick()
            assertEquals(501L, clickedId)
            onNodeWithTag(MEDIA_BROWSE_CARD_TAG, useUnmergedTree = true).performTouchInput { longClick() }
            assertEquals(501L, longClickedId)

            runOnUiThread { items.value = listOf(mediaFixture(KeyUtil.MANGA, id = 502L)) }
            waitForIdle()
            onNodeWithText("Browse Manga").assertIsDisplayed()
            onNodeWithText("Browse Series").assertDoesNotExist()
            onNodeWithText("40", substring = true).assertIsDisplayed()
            onNodeWithTag(MEDIA_BROWSE_CARD_TAG, useUnmergedTree = true).performClick()
            assertEquals(502L, clickedId)
        }
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun compactRatingKeepsPublicationMetadataUnobscuredAcrossTextScalesAndDirections() {
        for ((fontScale, direction) in listOf(
            1f to LayoutDirection.Ltr,
            2f to LayoutDirection.Ltr,
            1f to LayoutDirection.Rtl,
            2f to LayoutDirection.Rtl,
        )) {
            runAndroidComposeUiTest<ProgressLayoutTestActivity>(testTimeout = 3.minutes) {
                val hostActivity = requireNotNull(activity)
                val locale = if (direction == LayoutDirection.Rtl) Locale.forLanguageTag("ar") else Locale.ENGLISH
                val configuration = Configuration(hostActivity.resources.configuration).apply {
                    setLocale(locale)
                    setLayoutDirection(locale)
                    this.fontScale = fontScale
                }
                val localizedContext = hostActivity.createConfigurationContext(configuration)
                val media = mediaFixture(KeyUtil.ANIME).apply {
                    mediaListEntry = MediaList().apply { status = KeyUtil.PLANNING }
                    nextAiringEpisode = AiringSchedule(timeUntilAiring = 4L * 24 * 60 * 60, episode = 8)
                }
                runOnUiThread {
                    hostActivity.setContentView(
                        ComposeView(hostActivity).apply {
                            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                            setContent {
                                val density = LocalDensity.current
                                CompositionLocalProvider(
                                    LocalContext provides localizedContext,
                                    LocalDensity provides Density(density.density, fontScale),
                                    LocalLayoutDirection provides direction,
                                ) {
                                    AniTrendTheme {
                                        MediaBrowseGrid(
                                            items = listOf(media),
                                            isCompatType = false,
                                            style = KeyUtil.LIST_VIEW_STYLE_COMPACT_X1,
                                            scoreFormat = KeyUtil.POINT_10_DECIMAL,
                                            columnsResource = R.integer.single_list_x1,
                                            onMediaClick = {},
                                            onMediaLongClick = {},
                                            onLoadMore = {},
                                        )
                                    }
                                }
                            }
                        },
                    )
                }
                waitForIdle()
                val metadata = onNodeWithText("2024", substring = true, useUnmergedTree = true)
                    .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                val airing = onNodeWithTag(MEDIA_BROWSE_AIRING_TAG, useUnmergedTree = true)
                    .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                val rating = onNodeWithContentDescription(
                    localizedContext.getString(R.string.title_score),
                    substring = true,
                    useUnmergedTree = true,
                )
                    .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                assertFalse(
                    "The rating and list-state badge must not obscure publication metadata at $fontScale $direction",
                    metadata.overlaps(rating),
                )
                assertFalse(
                    "The rating and list-state badge must not obscure airing metadata at $fontScale $direction",
                    airing.overlaps(rating),
                )
            }
        }
    }

    private fun mediaFixture(type: String, id: Long = 501L): MediaBase = MediaBase().apply {
        this.id = id
        this.type = type
        title = MediaTitle(null, null, null, if (type == KeyUtil.MANGA) "Browse Manga" else "Browse Series")
        status = KeyUtil.RELEASING
        format = if (type == KeyUtil.ANIME) KeyUtil.TV else KeyUtil.MANGA
        startDate = FuzzyDate(day = 1, month = 4, year = 2024)
        episodes = 12
        mediaListEntry = MediaList().apply { status = KeyUtil.CURRENT }
        chapters = 40
        averageScore = 85
    }
}
