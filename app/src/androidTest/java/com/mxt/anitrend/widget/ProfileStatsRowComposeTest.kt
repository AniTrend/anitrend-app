@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.widget

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.R
import com.mxt.anitrend.domain.user.model.UserStatisticsRecord
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.profile.AboutPanelStats
import com.mxt.anitrend.ui.profile.AboutPanelStatsRow
import com.mxt.anitrend.ui.profile.ProfileStatsRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(AndroidJUnit4::class)
class ProfileStatsRowComposeTest {

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun profileStatsExposeAccessibleActionsAndFormattedValues() {
        val mediaTypeRequests = CopyOnWriteArrayList<String>()
        val snackbarValues = CopyOnWriteArrayList<String>()
        val stats = mutableStateOf<UserStatisticsRecord?>(null)

        runAndroidComposeUiTest<ProgressLayoutTestActivity> {
            val hostActivity = requireNotNull(activity)
            runOnUiThread {
                hostActivity.setContentView(
                    ComposeView(hostActivity).apply {
                        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                        setContent {
                            AniTrendTheme {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    ProfileStatsRow(
                                        stats = stats.value,
                                        onAnimeTotalClick = { mediaTypeRequests.add(KeyUtil.ANIME) },
                                        onAnimeTimeClick = { snackbarValues.add(it) },
                                        onMangaTotalClick = { mediaTypeRequests.add(KeyUtil.MANGA) },
                                        onMangaChaptersClick = { snackbarValues.add(it) },
                                    )
                                }
                            }
                        }
                    },
                )
            }
            waitForIdle()

            val animeLabel = hostActivity.getString(R.string.anime)
            val animeTimeLabel = hostActivity.getString(R.string.anime_time)
            val mangaLabel = hostActivity.getString(R.string.manga)
            val chaptersLabel = hostActivity.getString(R.string.chapters)
            onNodeWithContentDescription(animeLabel).assertIsDisplayed().assertHasClickAction()
            onNodeWithContentDescription(animeTimeLabel).assertIsDisplayed().assertHasClickAction()
            onNodeWithContentDescription(mangaLabel).assertIsDisplayed().assertHasClickAction()
            onNodeWithContentDescription(chaptersLabel).assertIsDisplayed().assertHasClickAction()
            onAllNodesWithText("..").assertCountEquals(4)
            onNodeWithContentDescription(animeTimeLabel).performClick()
            runOnIdle { assertEquals(emptyList<String>(), snackbarValues.toList()) }
            onNodeWithText("1.2 K").assertDoesNotExist()

            runOnUiThread {
                stats.value =
                    UserStatisticsRecord(
                        anime = UserStatisticsRecord.Anime(count = 1_234, minutesWatched = 1_234),
                        manga = UserStatisticsRecord.Manga(count = 50, chaptersRead = 1_001),
                    )
            }
            waitForIdle()

            onNodeWithText("1.2 K").assertIsDisplayed()
            onNodeWithText("20.6 Hours").assertIsDisplayed()
            onNodeWithText("50").assertIsDisplayed()
            onNodeWithText("1.0 K").assertIsDisplayed()
            onNodeWithContentDescription(animeLabel).performClick()
            onNodeWithContentDescription(animeTimeLabel).performClick()
            onNodeWithContentDescription(mangaLabel).performClick()
            onNodeWithContentDescription(chaptersLabel).performClick()
            runOnIdle {
                assertEquals(listOf(KeyUtil.ANIME, KeyUtil.MANGA), mediaTypeRequests.toList())
                assertEquals(listOf("20.6 Hours", "1.0 K"), snackbarValues.toList())
            }

            runOnUiThread {
                stats.value =
                    UserStatisticsRecord(
                        anime = UserStatisticsRecord.Anime(count = 1_000, minutesWatched = 60),
                        manga = UserStatisticsRecord.Manga(count = 999, chaptersRead = 1_000),
                    )
            }
            waitForIdle()
            onNodeWithText("1.0 K").assertIsDisplayed()
            onNodeWithText("1.0 Hours").assertIsDisplayed()
            onNodeWithText("999").assertIsDisplayed()
            onNodeWithText("1000").assertIsDisplayed()
            runOnUiThread {
                stats.value =
                    UserStatisticsRecord(
                        anime = UserStatisticsRecord.Anime(minutesWatched = 3_660),
                        manga = UserStatisticsRecord.Manga(),
                    )
            }
            waitForIdle()
            onNodeWithText("2.5 Days").assertIsDisplayed()

            runOnUiThread {
                stats.value =
                    UserStatisticsRecord(
                        anime = UserStatisticsRecord.Anime(minutesWatched = 527_040),
                        manga = UserStatisticsRecord.Manga(),
                    )
            }
            waitForIdle()
            onNodeWithText("1.0 Years").assertIsDisplayed()
        }
    }

    @Test
    fun largeTextStatisticWordsAndTargetsRemainSeparateInLtr() {
        assertLargeStatisticWordsAndTargets(LayoutDirection.Ltr)
    }

    @Test
    fun largeTextStatisticWordsAndTargetsRemainSeparateInRtl() {
        assertLargeStatisticWordsAndTargets(LayoutDirection.Rtl)
    }

    @Test
    fun largeTextOverviewStatisticWordsAndTargetsRemainSeparateInLtr() {
        assertLargeStatisticWordsAndTargets(LayoutDirection.Ltr, overview = true)
    }

    @Test
    fun largeTextOverviewStatisticWordsAndTargetsRemainSeparateInRtl() {
        assertLargeStatisticWordsAndTargets(LayoutDirection.Rtl, overview = true)
    }

    @OptIn(ExperimentalTestApi::class)
    private fun assertLargeStatisticWordsAndTargets(direction: LayoutDirection, overview: Boolean = false) {
        runAndroidComposeUiTest<ProgressLayoutTestActivity> {
            val host = requireNotNull(activity)
            runOnUiThread {
                host.setContentView(
                    ComposeView(host).apply {
                        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                        setContent {
                            CompositionLocalProvider(
                                LocalDensity provides Density(LocalDensity.current.density, 2f),
                                LocalLayoutDirection provides direction,
                            ) {
                                AniTrendTheme {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        if (overview) {
                                            AboutPanelStatsRow(
                                                stats = AboutPanelStats("28", "219", "1.2 K"),
                                                onFollowingClick = {},
                                                onFollowersClick = {},
                                                onFavouritesClick = {},
                                                // Actual 360dp host minus outer/card insets and the 56dp avatar.
                                                modifier = Modifier.width(240.dp),
                                            )
                                        } else {
                                            ProfileStatsRow(
                                                stats = UserStatisticsRecord(
                                                    anime = UserStatisticsRecord.Anime(count = 462, minutesWatched = 103_511),
                                                    manga = UserStatisticsRecord.Manga(count = 508, chaptersRead = 11_900),
                                                ),
                                                onAnimeTotalClick = {},
                                                onAnimeTimeClick = {},
                                                onMangaTotalClick = {},
                                                onMangaChaptersClick = {},
                                                modifier = Modifier.width(304.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    },
                )
            }
            val labels = if (overview) {
                listOf(R.string.following, R.string.followers, R.string.favourites)
            } else {
                listOf(R.string.anime, R.string.anime_time, R.string.manga, R.string.chapters)
            }.map(host::getString)
            val targets = labels.map { label ->
                val layouts = mutableListOf<TextLayoutResult>()
                onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action -> action(layouts) }
                val layout = layouts.single()
                assertEquals(direction, layout.layoutInput.layoutDirection)
                assertEquals(label.length, layout.getLineEnd(layout.lineCount - 1))
                repeat(layout.lineCount) { line ->
                    val end = layout.getLineEnd(line, visibleEnd = true)
                    assertTrue(
                        "$label must wrap between words, not inside a word",
                        end == label.length || label[end].isWhitespace(),
                    )
                    assertFalse("$label must not be ellipsized", layout.isLineEllipsized(line))
                    assertTrue(
                        "$label glyphs fit their measured width",
                        layout.getLineRight(line) - layout.getLineLeft(line) <= layout.size.width + 1f,
                    )
                }
                onNodeWithContentDescription(label).assertIsDisplayed().fetchSemanticsNode().touchBoundsInRoot
            }
            val minimumTarget = 48f * host.resources.displayMetrics.density
            targets.forEachIndexed { index, target ->
                assertTrue("statistic retains touch width", target.width >= minimumTarget)
                assertTrue("statistic retains touch height", target.height >= minimumTarget)
                targets.drop(index + 1).forEach { other ->
                    assertFalse("statistic targets remain separate", target.overlaps(other))
                }
            }
        }
    }
}
