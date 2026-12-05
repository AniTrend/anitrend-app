@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.ui

import android.content.Context
import android.content.Intent
import android.view.View
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import co.anitrend.retrofit.graphql.model.GraphQLData
import co.anitrend.retrofit.graphql.model.GraphQLResponse
import co.anitrend.retrofit.graphql.model.request.GraphQLOperationRequest
import com.google.android.material.appbar.AppBarLayout
import com.mxt.anitrend.R
import com.mxt.anitrend.domain.mediadetail.model.MediaDetailRecord
import com.mxt.anitrend.domain.mediadetail.model.MediaOverviewRecord
import com.mxt.anitrend.graphql.generated.MediaBrowseData
import com.mxt.anitrend.graphql.generated.MediaBrowseVariables
import com.mxt.anitrend.graphql.generated.MediaFormat
import com.mxt.anitrend.graphql.generated.MediaSeason
import com.mxt.anitrend.graphql.generated.MediaSort
import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.model.api.retro.anilist.BrowseService
import com.mxt.anitrend.model.entity.anilist.Media
import com.mxt.anitrend.model.entity.anilist.MediaRank
import com.mxt.anitrend.navigation.extension.putScreenParam
import com.mxt.anitrend.navigation.model.MediaScreenParam
import com.mxt.anitrend.repository.BrowseRepository
import com.mxt.anitrend.repository.MediaRepository
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.view.SINGLE_CHOICE_FILTER_CHIPS_TAG
import com.mxt.anitrend.view.activity.index.MainActivity
import com.mxt.anitrend.view.fragment.detail.MediaSection
import io.mockk.coEvery
import io.mockk.mockk
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import retrofit2.Response

@RunWith(AndroidJUnit4::class)
class MediaRankingBrowseRouteTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Before
    fun prepareGuestSession() {
        TestSessionUtil.setAuthenticated(ApplicationProvider.getApplicationContext(), authenticated = false)
    }

    @After
    fun clearGuestSession() {
        TestSessionUtil.setAuthenticated(ApplicationProvider.getApplicationContext(), authenticated = false)
    }

    @Test
    fun allTimeRatedRankingIgnoresStaleYearAndSeason() {
        assertRankedBrowse(
            rank = MediaRank(rank = 299, context = "highest rated all time", type = KeyUtil.RATED, format = KeyUtil.TV, year = 2002, season = KeyUtil.FALL, isAllTime = true),
            loadedType = MediaType.ANIME,
            expectedSort = MediaSort.SCORE_DESC,
        )
    }

    @Test
    fun annualPopularAnimeRankingRetainsItsYearWithoutAddingASeason() {
        assertRankedBrowse(
            rank = MediaRank(rank = 1, context = "most popular", type = KeyUtil.POPULAR, format = KeyUtil.TV, year = 2002),
            loadedType = MediaType.ANIME,
            expectedSort = MediaSort.POPULARITY_DESC,
            expectedYear = 2002,
        )
    }

    @Test
    fun seasonalRatedAnimeRankingRetainsBothSeasonAndYear() {
        assertRankedBrowse(
            rank = MediaRank(rank = 2, context = "highest rated", type = KeyUtil.RATED, format = KeyUtil.TV, year = 2002, season = KeyUtil.FALL),
            loadedType = MediaType.ANIME,
            expectedSort = MediaSort.SCORE_DESC,
            expectedYear = 2002,
            expectedSeason = MediaSeason.FALL,
        )
    }

    @Test
    fun typeLessMangaRankingUsesLoadedTypeAndPublicationYearInsteadOfAnimeFilters() {
        assertRankedBrowse(
            rank = MediaRank(rank = 1, context = "most popular", type = KeyUtil.POPULAR, format = KeyUtil.MANGA, year = 1999),
            loadedType = MediaType.MANGA,
            expectedSort = MediaSort.POPULARITY_DESC,
            expectedStartDateLike = "1999%",
        )
    }

    @Test
    fun rankCaptionTapActivatesThePopularAllTimeCatalog() {
        assertRankedBrowse(
            rank = MediaRank(rank = 12, context = "most popular all time", type = KeyUtil.POPULAR, format = KeyUtil.TV, isAllTime = true),
            loadedType = MediaType.ANIME,
            expectedSort = MediaSort.POPULARITY_DESC,
            tapCaption = true,
        )
    }

    private fun assertRankedBrowse(
        rank: MediaRank,
        loadedType: MediaType,
        expectedSort: MediaSort,
        expectedYear: Int? = null,
        expectedSeason: MediaSeason? = null,
        expectedStartDateLike: String? = null,
        tapCaption: Boolean = false,
    ) {
        val koin = GlobalContext.get()
        val originalMediaRepository = koin.get<MediaRepository>()
        val originalBrowseRepository = koin.get<BrowseRepository>()
        val mediaRepository = mockk<MediaRepository>(relaxed = true)
        coEvery { mediaRepository.getMediaBaseRecord(any(), any(), any()) } returns Result.success(
            MediaDetailRecord(
                id = 21L,
                idMal = null,
                titleUserPreferred = "Ranking source media",
                type = loadedType.name,
                bannerImage = null,
                isFavourite = false,
                siteUrl = null,
                mediaListEntry = null,
            ),
        )
        coEvery { mediaRepository.getMediaOverviewRecord(any(), any(), any(), any()) } returns
            Result.failure<MediaOverviewRecord>(IllegalStateException("Overview transport is outside this ranking route"))
        coEvery { mediaRepository.getMediaStats(any(), any(), any()) } returns Result.success(
            Media().apply {
                id = 21L
                type = loadedType.name
                rankings = listOf(rank)
            },
        )
        val requests = CopyOnWriteArrayList<MediaBrowseVariables>()
        val browseService = mockk<BrowseService>()
        coEvery { browseService.getMediaBrowse(any()) } coAnswers {
            val variables = firstArg<GraphQLOperationRequest<MediaBrowseVariables>>().variables
                ?: error("Browse must supply typed variables")
            requests += variables
            Response.success(
                GraphQLResponse(
                    data = GraphQLData.Present(
                        MediaBrowseData(
                            page = MediaBrowseData.Page(
                                media = listOf(catalogMedia(loadedType)),
                                pageInfo = MediaBrowseData.PagePageInfo(
                                    currentPage = 1,
                                    hasNextPage = false,
                                    lastPage = 1,
                                    perPage = KeyUtil.PAGING_LIMIT,
                                    total = 1,
                                ),
                            ),
                        ),
                    ),
                    errors = emptyList(),
                ),
            )
        }
        koin.declare(mediaRepository)
        koin.declare(BrowseRepository(browseService = browseService))
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val intent = Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_ROUTE, MainActivity.ROUTE_MEDIA)
                .putScreenParam(MediaScreenParam(21L))
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                compose.waitUntil(10_000L) {
                    compose.onAllNodesWithText("Ranking source media").fetchSemanticsNodes().isNotEmpty()
                }
                scenario.onActivity { activity ->
                    (activity.findViewById<View>(R.id.media_banner).parent.parent as AppBarLayout).setExpanded(false, false)
                }
                val stats = context.getString(MediaSection.STATS.titleRes)
                compose.onNodeWithTag(SINGLE_CHOICE_FILTER_CHIPS_TAG)
                    .performScrollToNode(hasText(stats, ignoreCase = true))
                compose.onNode(hasText(stats, ignoreCase = true) and hasAnyAncestor(hasTestTag(SINGLE_CHOICE_FILTER_CHIPS_TAG)))
                    .performClick()
                compose.waitUntil(10_000L) {
                    compose.onAllNodesWithTag("rank-row-card").fetchSemanticsNodes().isNotEmpty()
                }
                if (tapCaption) {
                    compose.onNodeWithTag(R.id.sub_container.toString(), useUnmergedTree = true).performClick()
                } else {
                    compose.onNodeWithTag("rank-row-card").performTouchInput {
                        click(Offset(x = 12.dp.toPx(), y = center.y))
                    }
                }
                compose.waitUntil(10_000L) {
                    compose.onAllNodesWithText("Ranked catalog result").fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText("Ranked catalog result").assertIsDisplayed()
                val request = requests.last { it.format?.name == rank.format }
                assertEquals("Ranking uses the resolved media identity, not a missing route hint", loadedType, request.type)
                assertEquals("Ranking sort must reach the generated service request", listOf(expectedSort), request.sort)
                assertEquals("Anime ranking year scope", expectedYear, request.seasonYear)
                assertEquals("Anime ranking season scope", expectedSeason, request.season)
                assertEquals("Manga ranking publication-year scope", expectedStartDateLike, request.startDateLike)
            }
        } finally {
            koin.declare(originalBrowseRepository)
            koin.declare(originalMediaRepository)
        }
    }

    private fun catalogMedia(type: MediaType): MediaBrowseData.PageMedia = MediaBrowseData.PageMedia(
        averageScore = 91,
        bannerImage = null,
        chapters = null,
        coverImage = null,
        endDate = null,
        episodes = null,
        format = if (type == MediaType.MANGA) MediaFormat.MANGA else MediaFormat.TV,
        id = 501,
        isAdult = false,
        isFavourite = false,
        meanScore = 91,
        mediaListEntry = null,
        nextAiringEpisode = null,
        season = null,
        siteUrl = null,
        startDate = null,
        status = null,
        title = MediaBrowseData.PageMediaTitle(english = null, native = null, romaji = null, userPreferred = "Ranked catalog result"),
        type = type,
        updatedAt = null,
        volumes = null,
    )
}
