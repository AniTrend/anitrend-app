@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.ui

import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.core.view.GravityCompat
import androidx.core.view.children
import androidx.drawerlayout.widget.DrawerLayout
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.filters.LargeTest
import com.google.android.material.appbar.AppBarLayout
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.view.container.CustomSwipeRefreshLayout
import com.mxt.anitrend.data.mapper.toReviewRecord
import com.mxt.anitrend.data.store.review.InMemoryReviewStore
import com.mxt.anitrend.data.store.review.ReviewQueryKey
import com.mxt.anitrend.data.store.review.ReviewStore
import com.mxt.anitrend.data.store.review.ReviewStoreChange
import com.mxt.anitrend.domain.mediadetail.model.MediaDetailRecord
import com.mxt.anitrend.domain.mediadetail.model.MediaOverviewRecord
import com.mxt.anitrend.domain.model.PageInfoRecord
import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.model.entity.anilist.Review
import com.mxt.anitrend.model.entity.anilist.meta.MediaTitle
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.model.entity.container.attribute.PageInfo
import com.mxt.anitrend.model.entity.container.body.PageContainer
import com.mxt.anitrend.navigation.extension.putScreenParam
import com.mxt.anitrend.navigation.extension.screenParam
import com.mxt.anitrend.navigation.model.MediaScreenParam
import com.mxt.anitrend.navigation.model.ReviewScreenParam
import com.mxt.anitrend.navigation.model.UserScreenParam
import com.mxt.anitrend.repository.BrowseRepository
import com.mxt.anitrend.repository.MediaRepository
import com.mxt.anitrend.repository.UserRepository
import com.mxt.anitrend.ui.navigation.MAIN_NAV_DRAWER_LIST_TAG
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.view.SINGLE_CHOICE_FILTER_CHIPS_TAG
import com.mxt.anitrend.view.fragment.detail.MediaSection
import com.mxt.anitrend.view.sheet.BottomReviewReader
import com.mxt.anitrend.view.activity.index.MainActivity
import io.mockk.coEvery
import io.mockk.mockk
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext

@RunWith(AndroidJUnit4::class)
@LargeTest
class MediaReviewRetentionTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val reviewScroller =
        hasScrollToIndexAction() and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and
            !hasTestTag(MAIN_NAV_DRAWER_LIST_TAG)

    @Before
    fun prepareAuthenticatedSession() {
        TestSessionUtil.setAuthenticated(ApplicationProvider.getApplicationContext(), authenticated = true)
    }

    @After
    fun resetUnauthenticatedSession() {
        TestSessionUtil.setAuthenticated(ApplicationProvider.getApplicationContext(), authenticated = false)
    }

    @Test
    fun readerAuthorReturnsToRetainedMediaReviewsAfterTwoProfileRecreations() {
        withReviewFixture(
            pageForRequest = { page, _ ->
                val firstId = ((page - 1) * REVIEWS_PER_PAGE + 1).toLong()
                reviewPage(
                    page = page,
                    reviews = (firstId until firstId + REVIEWS_PER_PAGE).map(::review),
                    hasNextPage = page < 3,
                )
            },
        ) { fixture ->
            val context = ApplicationProvider.getApplicationContext<Context>()
            val intent = mediaIntent(context)
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                composeRule.waitUntil("real Media destination is foreground", WAIT_TIMEOUT_MILLIS) {
                    currentDestination(scenario) == R.id.mediaFragment
                }
                scenario.onActivity { activity -> mediaAppBar(activity).setExpanded(false, false) }
                composeRule.waitForIdle()

                selectReviews(context)
                awaitCommittedPage(fixture, page = 1)
                composeRule.onNodeWithText(reviewAuthorName(1L)).assertIsDisplayed()

                composeRule.onNode(reviewScroller).performScrollToIndex(REVIEWS_PER_PAGE - 1)
                composeRule.waitUntil("canonical review page two is committed", WAIT_TIMEOUT_MILLIS) {
                    fixture.requests.count { it.page == 2 } == 1 &&
                        fixture.store.state.value.queries[MEDIA_QUERY]?.loadedPages?.contains(2) == true
                }
                composeRule.waitForIdle()
                composeRule.onNode(reviewScroller).performScrollToIndex(ANCHOR_REVIEW_INDEX)
                composeRule.waitForIdle()
                val anchorBefore = reviewAnchorBounds()
                composeRule.onAllNodesWithText(context.getString(R.string.text_read_more))[0].performClick()
                composeRule.waitUntil("the reader is open", WAIT_TIMEOUT_MILLIS) {
                    isReviewReaderShowing(scenario)
                }
                val (readerOwner, readerDecor) = readerWindow(scenario)
                val authorDescription = context.getString(R.string.description_review_open_profile, AUTHOR_NAME)
                val authorActions = composeRule.onAllNodes(readerAuthorMatcher(authorDescription, readerDecor))
                composeRule.waitUntil("reader author is exposed in Compose semantics", WAIT_TIMEOUT_MILLIS) {
                    authorActions.fetchSemanticsNodes().size == 1
                }
                authorActions[0].assertIsDisplayed().performClick()
                composeRule.waitUntil("reader-owned author action dismisses the reader into Profile", WAIT_TIMEOUT_MILLIS) {
                    currentDestination(scenario) == R.id.profileFragment && readerRemoved(scenario, readerOwner)
                }
                assertEquals(PROFILE_ID, currentProfileUserId(scenario))

                repeat(2) {
                    scenario.recreate()
                    composeRule.waitUntil("Profile survives background recreation", WAIT_TIMEOUT_MILLIS) {
                        currentDestination(scenario) == R.id.profileFragment
                    }
                    assertEquals(PROFILE_ID, currentProfileUserId(scenario))
                }
                Espresso.pressBack()

                composeRule.waitUntil("Back returns to the original Media destination", WAIT_TIMEOUT_MILLIS) {
                    currentDestination(scenario) == R.id.mediaFragment
                }
                composeRule.waitForIdle()
                assertEquals(MEDIA_ID, currentMediaId(scenario))
                assertFalse(isReviewReaderShowing(scenario))
                val reviewsLabel = context.getString(MediaSection.REVIEWS.titleRes)
                val reviewsChip = hasText(reviewsLabel, ignoreCase = true) and
                    hasAnyAncestor(hasTestTag(SINGLE_CHOICE_FILTER_CHIPS_TAG))
                composeRule.onNode(reviewsChip).assertIsSelected()
                composeRule.onNodeWithText(AUTHOR_NAME).assertIsDisplayed()
                val anchorAfter = reviewAnchorBounds()
                assertSameWindowAnchor(anchorBefore, anchorAfter)

                assertEquals(listOf(1, 2), fixture.requests.map { it.page })
                assertEquals(listOf(MEDIA_QUERY, MEDIA_QUERY), fixture.requests.map { it.query })
                assertEquals((1L..40L).toList(), fixture.store.state.value.queries.getValue(MEDIA_QUERY).orderedReviewIds)

                composeRule.onNode(reviewScroller).performScrollToIndex(REVIEWS_PER_PAGE * 2 - 1)
                composeRule.waitUntil("the restored Media list continues with exactly page three", WAIT_TIMEOUT_MILLIS) {
                    fixture.requests.count { it.page == 3 } == 1 &&
                        fixture.store.state.value.queries[MEDIA_QUERY]?.loadedPages?.contains(3) == true
                }
                assertEquals(listOf(1, 2, 3), fixture.requests.map { it.page })
                assertEquals(listOf(MEDIA_QUERY, MEDIA_QUERY, MEDIA_QUERY), fixture.requests.map { it.query })
                assertEquals((1L..60L).toList(), fixture.store.state.value.queries.getValue(MEDIA_QUERY).orderedReviewIds)
                assertEquals(
                    "all restored Media review rows remain unique",
                    60,
                    fixture.store.state.value.queries.getValue(MEDIA_QUERY).orderedReviewIds.distinct().size,
                )
            }
        }
    }

    @Test
    fun populatedMediaReaderSurvivesTwoActivityRecreationsAndReturnsToMedia() {
        withReviewFixture(
            pageForRequest = { page, _ ->
                val firstId = ((page - 1) * REVIEWS_PER_PAGE + 1).toLong()
                reviewPage(
                    page = page,
                    reviews = (firstId until firstId + REVIEWS_PER_PAGE).map(::review),
                    hasNextPage = page < 3,
                )
            },
        ) { fixture ->
            val context = ApplicationProvider.getApplicationContext<Context>()
            ActivityScenario.launch<MainActivity>(mediaIntent(context)).use { scenario ->
                composeRule.waitUntil("real Media destination is foreground", WAIT_TIMEOUT_MILLIS) {
                    currentDestination(scenario) == R.id.mediaFragment
                }
                scenario.onActivity { activity -> mediaAppBar(activity).setExpanded(false, false) }
                composeRule.waitForIdle()
                selectReviews(context)
                awaitCommittedPage(fixture, page = 1)

                composeRule.onNode(reviewScroller).performScrollToIndex(REVIEWS_PER_PAGE - 1)
                composeRule.waitUntil("canonical review page two is committed before reading", WAIT_TIMEOUT_MILLIS) {
                    fixture.requests.count { it.page == 2 } == 1 &&
                        fixture.store.state.value.queries[MEDIA_QUERY]?.loadedPages?.contains(2) == true
                }
                composeRule.waitForIdle()
                composeRule.onNode(reviewScroller).performScrollToIndex(ANCHOR_REVIEW_INDEX)
                composeRule.waitForIdle()
                composeRule.onAllNodesWithText(context.getString(R.string.text_read_more))[0].performClick()

                val expectedIdentity = expectedReaderIdentity()
                composeRule.waitUntil("the populated Media reader is open", WAIT_TIMEOUT_MILLIS) {
                    currentDestination(scenario) == R.id.mediaFragment && isReviewReaderShowing(scenario)
                }
                assertPopulatedReaderContent(context, scenario, expectedIdentity)

                repeat(2) { recreation ->
                    scenario.recreate()
                    composeRule.waitUntil(
                        "the populated Media reader is restored after recreation ${recreation + 1}",
                        WAIT_TIMEOUT_MILLIS,
                    ) {
                        currentDestination(scenario) == R.id.mediaFragment &&
                            isReviewReaderShowing(scenario) &&
                            currentReviewIdentity(scenario) == expectedIdentity
                    }
                    composeRule.waitForIdle()
                    assertPopulatedReaderContent(context, scenario, expectedIdentity)
                }

                val (readerOwner, readerDecor) = readerWindow(scenario)
                val authorDescription = context.getString(R.string.description_review_open_profile, AUTHOR_NAME)
                val authorActions = composeRule.onAllNodes(readerAuthorMatcher(authorDescription, readerDecor))
                composeRule.waitUntil("the restored Media reader author action is available", WAIT_TIMEOUT_MILLIS) {
                    authorActions.fetchSemanticsNodes().size == 1
                }
                authorActions[0].assertIsDisplayed().performClick()
                composeRule.waitUntil("the restored author opens Profile and dismisses the reader", WAIT_TIMEOUT_MILLIS) {
                    currentDestination(scenario) == R.id.profileFragment && readerRemoved(scenario, readerOwner)
                }
                assertEquals(PROFILE_ID, currentProfileUserId(scenario))

                Espresso.pressBack()
                composeRule.waitUntil("Back returns to the original Media host", WAIT_TIMEOUT_MILLIS) {
                    currentDestination(scenario) == R.id.mediaFragment
                }
                assertEquals(MEDIA_ID, currentMediaId(scenario))
                assertFalse(isReviewReaderShowing(scenario))
                composeRule.onNodeWithText(AUTHOR_NAME).assertIsDisplayed()
                assertEquals(listOf(1, 2), fixture.requests.map { it.page })
                assertEquals((1L..40L).toList(), fixture.store.state.value.queries.getValue(MEDIA_QUERY).orderedReviewIds)
            }
        }
    }

    @Test
    fun populatedBrowseReaderSurvivesTwoActivityRecreationsAndReturnsToReviews() {
        withReviewFixture(
            pageForRequest = { page, _ ->
                reviewPage(
                    page = page,
                    reviews = listOf(review(ANCHOR_REVIEW_ID)),
                    hasNextPage = false,
                )
            },
        ) { fixture ->
            val context = ApplicationProvider.getApplicationContext<Context>()
            ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use { scenario ->
                selectReviewBrowseDestination(scenario, context)
                composeRule.waitUntil("real Reviews destination contains the fixture review", WAIT_TIMEOUT_MILLIS) {
                    currentDestination(scenario) == R.id.reviewFragment &&
                        fixture.requests.any { it.page == 1 } &&
                        composeRule.onAllNodesWithText(AUTHOR_NAME).fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onAllNodesWithText(context.getString(R.string.text_read_more))[0].performClick()

                val expectedIdentity = expectedReaderIdentity()
                composeRule.waitUntil("the populated Browse reader is open", WAIT_TIMEOUT_MILLIS) {
                    currentDestination(scenario) == R.id.reviewFragment && isReviewReaderShowing(scenario)
                }
                assertPopulatedReaderContent(context, scenario, expectedIdentity)

                repeat(2) { recreation ->
                    scenario.recreate()
                    composeRule.waitUntil(
                        "the populated Browse reader is restored after recreation ${recreation + 1}",
                        WAIT_TIMEOUT_MILLIS,
                    ) {
                        currentDestination(scenario) == R.id.reviewFragment &&
                            isReviewReaderShowing(scenario) &&
                            currentReviewIdentity(scenario) == expectedIdentity
                    }
                    composeRule.waitForIdle()
                    assertPopulatedReaderContent(context, scenario, expectedIdentity)
                }

                val (readerOwner, readerDecor) = readerWindow(scenario)
                val authorDescription = context.getString(R.string.description_review_open_profile, AUTHOR_NAME)
                val authorActions = composeRule.onAllNodes(readerAuthorMatcher(authorDescription, readerDecor))
                composeRule.waitUntil("the restored Browse reader author action is available", WAIT_TIMEOUT_MILLIS) {
                    authorActions.fetchSemanticsNodes().size == 1
                }
                authorActions[0].assertIsDisplayed().performClick()
                composeRule.waitUntil("the restored Browse author opens Profile and dismisses the reader", WAIT_TIMEOUT_MILLIS) {
                    currentDestination(scenario) == R.id.profileFragment && readerRemoved(scenario, readerOwner)
                }
                assertEquals(PROFILE_ID, currentProfileUserId(scenario))

                Espresso.pressBack()
                composeRule.waitUntil("Back returns to the original Reviews host", WAIT_TIMEOUT_MILLIS) {
                    currentDestination(scenario) == R.id.reviewFragment
                }
                assertFalse(isReviewReaderShowing(scenario))
                composeRule.onNodeWithText(AUTHOR_NAME).assertIsDisplayed()
            }
        }
    }

    @Test
    fun terminalReviewBodyGestureExposesActionsWithoutASeparateBannerDrag() {
        withReviewFixture(
            pageForRequest = { page, _ ->
                val ids = if (page == 1) 1L..20L else 21L..25L
                ReviewPage(
                    reviews = ids.map(::review),
                    pageInfo = pageInfo(page, lastPage = 2, total = 25, hasNextPage = page < 2),
                )
            },
        ) { fixture ->
            val context = ApplicationProvider.getApplicationContext<Context>()
            ActivityScenario.launch<MainActivity>(mediaIntent(context)).use { scenario ->
                composeRule.waitUntil("real Media destination is foreground", WAIT_TIMEOUT_MILLIS) {
                    currentDestination(scenario) == R.id.mediaFragment
                }
                selectReviews(context)
                awaitCommittedPage(fixture, page = 1)
                composeRule.onNode(reviewScroller).performScrollToIndex(REVIEWS_PER_PAGE - 1)
                awaitCommittedPage(fixture, page = 2)
                composeRule.onNode(reviewScroller).performScrollToIndex(24)
                composeRule.waitForIdle()

                lateinit var activity: MainActivity
                lateinit var refresh: CustomSwipeRefreshLayout
                val visible = android.graphics.Rect()
                var headerBefore = 0
                scenario.onActivity {
                    activity = it
                    mediaAppBar(it).setExpanded(true, false)
                    refresh = it.findViewById<ViewGroup>(R.id.media_section_container)
                        .children.single { child -> child.isShown }
                        .findViewById(R.id.refreshLayout)
                }
                composeRule.waitForIdle()
                scenario.onActivity {
                    headerBefore = mediaAppBar(it).top
                    assertTrue("the review body has an actual visible viewport", refresh.getGlobalVisibleRect(visible))
                }
                val listTop = composeRule.onNode(reviewScroller).fetchSemanticsNode().boundsInWindow.top
                val visibleBodyHeight = visible.bottom - listTop
                var headerAfter = headerBefore
                var nativeLoading = false
                try {
                    composeRule.onNode(reviewScroller).performTouchInput {
                        swipe(
                            start = Offset(center.x, visibleBodyHeight * 0.9f),
                            end = Offset(center.x, visibleBodyHeight * 0.1f),
                            durationMillis = 600,
                        )
                    }
                    InstrumentationRegistry.getInstrumentation().runOnMainSync {
                        headerAfter = mediaAppBar(activity).top
                        nativeLoading = refresh.isLoading()
                    }
                    assertTrue(
                        "body scrolling must consume the expanded native header: before=$headerBefore after=$headerAfter viewport=$visible",
                        headerAfter < headerBefore,
                    )
                    assertFalse("a terminal review gesture must not start competing native loading", nativeLoading)
                    composeRule.waitForIdle()
                    scenario.onActivity {
                        assertTrue(refresh.getGlobalVisibleRect(visible))
                    }
                    val readMore = composeRule.onAllNodesWithText(context.getString(R.string.text_read_more))
                        .fetchSemanticsNodes().last().boundsInWindow
                    assertTrue(
                        "the terminal Read More target must be wholly within the actual native viewport: action=$readMore viewport=$visible",
                        readMore.top >= visible.top && readMore.bottom <= visible.bottom,
                    )
                    assertEquals("terminal scrolling must not request another page", listOf(1, 2), fixture.requests.map { it.page })
                } finally {
                    // Detach the owned fixture synchronously, including any failed native load animation.
                    InstrumentationRegistry.getInstrumentation().runOnMainSync {
                        (refresh.parent as? ViewGroup)?.removeView(refresh)
                    }
                }
            }
        }
    }

    @Test
    fun loadedEmptyReviewsDoNotReplayPageOneAfterMediaRecreation() {
        withReviewFixture(
            pageForRequest = { page, _ -> reviewPage(page = page, reviews = emptyList(), hasNextPage = false) },
        ) { fixture ->
            val context = ApplicationProvider.getApplicationContext<Context>()
            ActivityScenario.launch<MainActivity>(mediaIntent(context)).use { scenario ->
                composeRule.waitUntil("real Media destination is foreground", WAIT_TIMEOUT_MILLIS) {
                    currentDestination(scenario) == R.id.mediaFragment
                }
                selectReviews(context)
                awaitCommittedPage(fixture, page = 1)
                composeRule.onNodeWithText(context.getString(R.string.layout_empty_response)).assertIsDisplayed()

                scenario.recreate()
                composeRule.waitUntil("loaded-empty reviews replay after Media recreation", WAIT_TIMEOUT_MILLIS) {
                    currentDestination(scenario) == R.id.mediaFragment &&
                        composeRule.onAllNodesWithText(context.getString(R.string.layout_empty_response))
                            .fetchSemanticsNodes().isNotEmpty()
                }

                assertEquals("a committed empty query is not an implicit page-one refresh", listOf(1), fixture.requests.map { it.page })
                assertTrue(fixture.store.state.value.queries.getValue(MEDIA_QUERY).loadedPages.contains(1))
            }
        }
    }

    @Test
    fun recreatedFailedAppendKeepsItsRowsAndRetriesTheFailedPage() {
        withReviewFixture(
            pageForRequest = { page, attempt ->
                when {
                    page == 2 && attempt == 1 -> ReviewPage(
                        reviews = emptyList(),
                        pageInfo = pageInfo(page = 2, lastPage = 3, total = 30, hasNextPage = true),
                        failure = IllegalStateException("page two unavailable"),
                    )
                    page == 1 -> reviewPage(
                        page = 1,
                        reviews = (1L..REVIEWS_PER_PAGE.toLong()).map(::review),
                        hasNextPage = true,
                    )
                    else -> reviewPage(
                        page = page,
                        reviews = ((page - 1) * REVIEWS_PER_PAGE + 1L..page * REVIEWS_PER_PAGE.toLong()).map(::review),
                        hasNextPage = false,
                    )
                }
            },
        ) { fixture ->
            val context = ApplicationProvider.getApplicationContext<Context>()
            ActivityScenario.launch<MainActivity>(mediaIntent(context)).use { scenario ->
                composeRule.waitUntil("real Media destination is foreground", WAIT_TIMEOUT_MILLIS) {
                    currentDestination(scenario) == R.id.mediaFragment
                }
                scenario.onActivity { activity -> mediaAppBar(activity).setExpanded(false, false) }
                composeRule.waitForIdle()
                selectReviews(context)
                awaitCommittedPage(fixture, page = 1)
                composeRule.onNode(reviewScroller).performScrollToIndex(REVIEWS_PER_PAGE - 1)
                composeRule.waitUntil("page two fails after page one is committed", WAIT_TIMEOUT_MILLIS) {
                    fixture.requests.count { it.page == 2 } == 1 &&
                        visibleRetry(context) != null
                }

                scenario.recreate()
                composeRule.waitUntil("failed append state is restored with the original Media list", WAIT_TIMEOUT_MILLIS) {
                    currentDestination(scenario) == R.id.mediaFragment &&
                        composeRule.onAllNodesWithText(reviewAuthorName(REVIEWS_PER_PAGE.toLong())).fetchSemanticsNodes().isNotEmpty() &&
                        visibleRetry(context) != null
                }
                assertEquals(listOf(1, 2), fixture.requests.map { it.page })
                requireNotNull(visibleRetry(context)).performClick()
                composeRule.waitUntil("the explicit retry succeeds on failed page two", WAIT_TIMEOUT_MILLIS) {
                    fixture.requests.count { it.page == 2 } == 2 &&
                        fixture.store.state.value.queries[MEDIA_QUERY]?.loadedPages?.contains(2) == true
                }

                assertEquals(listOf(1, 2, 2), fixture.requests.map { it.page })
                assertEquals((1L..40L).toList(), fixture.store.state.value.queries.getValue(MEDIA_QUERY).orderedReviewIds)
            }
        }
    }

    private fun visibleRetry(context: Context): SemanticsNodeInteraction? {
        val candidates = composeRule.onAllNodesWithText(context.getString(R.string.try_again))
        return candidates.fetchSemanticsNodes().indices
            .map { candidates[it] }
            .firstOrNull { candidate -> runCatching { candidate.assertIsDisplayed() }.isSuccess }
    }

    private fun withReviewFixture(
        pageForRequest: (page: Int, attempt: Int) -> ReviewPage,
        block: (ReviewFixture) -> Unit,
    ) {
        val koin = GlobalContext.get()
        val originalMediaRepository = koin.get<MediaRepository>()
        val originalBrowseRepository = koin.get<BrowseRepository>()
        val originalUserRepository = koin.get<UserRepository>()
        val originalReviewStore = koin.get<ReviewStore>()
        val mediaRepository = mockk<MediaRepository>(relaxed = true)
        val browseRepository = mockk<BrowseRepository>(relaxed = true)
        val userRepository = mockk<UserRepository>(relaxed = true)
        val reviewStore: ReviewStore = InMemoryReviewStore()
        val requests = CopyOnWriteArrayList<ReviewRequest>()

        coEvery { mediaRepository.getMediaBaseRecord(any(), any(), any()) } returns Result.success(
            MediaDetailRecord(
                id = MEDIA_ID,
                idMal = null,
                titleUserPreferred = "Review retention media",
                type = KeyUtil.ANIME,
                bannerImage = null,
                isFavourite = false,
                siteUrl = null,
                mediaListEntry = null,
            ),
        )
        coEvery { mediaRepository.getMediaOverviewRecord(any(), any(), any(), any()) } returns
            Result.failure<MediaOverviewRecord>(IllegalStateException("Media overview is outside this review journey"))
        coEvery { userRepository.getUserBase(id = any(), userName = any()) } returns
            Result.failure(IllegalStateException("Profile transport is outside this caller-retention assertion"))
        coEvery {
            browseRepository.getReviewBrowse(
                page = any(),
                perPage = any(),
                mediaId = any(),
                type = any(),
                sort = any(),
                asHtml = any(),
                commitToStore = any(),
                queryKey = any(),
                readToken = any(),
            )
        } coAnswers {
            val page = firstArg<Int?>() ?: 1
            val query = arg<ReviewQueryKey?>(7) ?: error("Media review requests must carry their canonical query key")
            val token = arg<Long>(8)
            requests += ReviewRequest(page, query)
            val response = pageForRequest(page, requests.count { it.page == page })
            response.failure?.let { failure ->
                Result.failure<PageContainer<Review>>(failure)
            } ?: run {
                reviewStore.apply(
                    ReviewStoreChange.PageLoaded(
                        queryKey = query,
                        page = page,
                        token = token,
                        reviews = response.reviews.map { it.toReviewRecord(revision = token) },
                        pageInfo = response.pageInfo,
                    ),
                )
                Result.success(
                    PageContainer<Review>().apply {
                        pageData = response.reviews
                        pageInfo = PageInfo(
                            total = response.pageInfo.total ?: 0,
                            perPage = response.pageInfo.perPage ?: REVIEWS_PER_PAGE,
                            currentPage = response.pageInfo.currentPage ?: page,
                        ).apply { setHasNextPage(response.pageInfo.hasNextPage) }
                    },
                )
            }
        }

        koin.declare(mediaRepository)
        koin.declare(browseRepository)
        koin.declare(userRepository)
        koin.declare(reviewStore)
        try {
            block(ReviewFixture(reviewStore, requests))
        } finally {
            koin.declare(originalReviewStore)
            koin.declare(originalUserRepository)
            koin.declare(originalBrowseRepository)
            koin.declare(originalMediaRepository)
        }
    }

    private fun selectReviews(context: Context) {
        val label = context.getString(MediaSection.REVIEWS.titleRes)
        val chip = hasText(label, ignoreCase = true) and hasAnyAncestor(hasTestTag(SINGLE_CHOICE_FILTER_CHIPS_TAG))
        composeRule.onNodeWithTag(SINGLE_CHOICE_FILTER_CHIPS_TAG).performScrollToNode(hasText(label, ignoreCase = true))
        composeRule.onNode(chip).performClick()
    }

    private fun expectedReaderIdentity() = ReviewScreenParam(
        reviewId = ANCHOR_REVIEW_ID,
        mediaId = MEDIA_ID,
        mediaType = KeyUtil.ANIME,
        userId = PROFILE_ID,
    )

    private fun assertPopulatedReaderContent(
        context: Context,
        scenario: ActivityScenario<MainActivity>,
        expectedIdentity: ReviewScreenParam,
    ) {
        assertTrue("reader identity is present in the active host", isReviewReaderShowing(scenario))
        assertEquals(expectedIdentity, currentReviewIdentity(scenario))
        val (_, readerDecor) = readerWindow(scenario)
        val authorDescription = context.getString(R.string.description_review_open_profile, AUTHOR_NAME)
        val authors = composeRule.onAllNodes(readerAuthorMatcher(authorDescription, readerDecor))
        composeRule.waitUntil("the populated reader author is visible", WAIT_TIMEOUT_MILLIS) {
            authors.fetchSemanticsNodes().size == 1
        }
        authors[0].assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.error_unresolved_type)).assertDoesNotExist()
        Espresso.onView(withText("Full body for review ${expectedIdentity.reviewId}"))
            .inRoot(isDialog())
            .check(matches(isDisplayed()))
    }

    private fun selectReviewBrowseDestination(
        scenario: ActivityScenario<MainActivity>,
        context: Context,
    ) {
        scenario.onActivity { activity ->
            activity.findViewById<DrawerLayout>(R.id.drawer_layout)
                .openDrawer(GravityCompat.START, false)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.drawer_title_reviews))
            .assertIsDisplayed()
            .performClick()
        composeRule.waitUntil("the production drawer selects Reviews", WAIT_TIMEOUT_MILLIS) {
            currentDestination(scenario) == R.id.reviewFragment
        }
    }

    private fun currentReviewIdentity(scenario: ActivityScenario<MainActivity>): ReviewScreenParam? {
        var identity: ReviewScreenParam? = null
        scenario.onActivity { activity ->
            identity = BottomReviewReader.fromBundle(activeReviewReader(activity)?.arguments)
        }
        return identity
    }

    private fun awaitCommittedPage(fixture: ReviewFixture, page: Int) {
        composeRule.waitUntil("review page $page is committed for Media", WAIT_TIMEOUT_MILLIS) {
            fixture.requests.any { it.page == page } &&
                fixture.store.state.value.queries[MEDIA_QUERY]?.loadedPages?.contains(page) == true
        }
    }

    private fun reviewAnchorBounds(): Rect = composeRule.onNodeWithText(AUTHOR_NAME).fetchSemanticsNode().boundsInWindow

    private fun assertSameWindowAnchor(before: Rect, after: Rect) {
        assertTrue(
            "immediate Media Reviews anchor must retain its window position: before=$before after=$after",
            abs(after.top - before.top) <= 2f && abs(after.left - before.left) <= 2f,
        )
    }

    private fun mediaIntent(context: Context): Intent = Intent(context, MainActivity::class.java)
        .putExtra(MainActivity.EXTRA_ROUTE, MainActivity.ROUTE_MEDIA)
        .putScreenParam(MediaScreenParam(MEDIA_ID, KeyUtil.ANIME))

    private fun readerWindow(scenario: ActivityScenario<MainActivity>): Pair<FragmentManager, View> {
        lateinit var owner: FragmentManager
        lateinit var decor: View
        scenario.onActivity { activity ->
            val reader = requireNotNull(activeReviewReader(activity))
            owner = reader.parentFragmentManager
            decor = requireNotNull(reader.dialog?.window).decorView
        }
        return owner to decor
    }

    private fun readerRemoved(scenario: ActivityScenario<MainActivity>, owner: FragmentManager): Boolean {
        var removed = false
        scenario.onActivity { removed = owner.findFragmentByTag(REVIEW_READER_TAG) == null }
        return removed
    }

    private fun readerAuthorMatcher(description: String, decor: View): SemanticsMatcher = hasContentDescription(description) and SemanticsMatcher("in the review reader window") {
        (it.root as? ViewRootForTest)?.view?.rootView === decor
    }

    private fun activeReviewReader(activity: MainActivity): DialogFragment? {
        val navHost = activity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
        val currentHost = navHost.childFragmentManager.primaryNavigationFragment
        return currentHost?.childFragmentManager?.findFragmentByTag(REVIEW_READER_TAG) as? DialogFragment
    }

    private fun isReviewReaderShowing(scenario: ActivityScenario<MainActivity>): Boolean {
        var isShowing = false
        scenario.onActivity { activity ->
            isShowing = activeReviewReader(activity)?.dialog?.isShowing == true
        }
        return isShowing
    }

    private fun currentDestination(scenario: ActivityScenario<MainActivity>): Int? {
        var destination: Int? = null
        scenario.onActivity { activity ->
            destination = (activity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment)
                .navController.currentDestination?.id
        }
        return destination
    }

    private fun currentProfileUserId(scenario: ActivityScenario<MainActivity>): Long? {
        var userId: Long? = null
        scenario.onActivity { activity ->
            userId = (activity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment)
                .navController.currentBackStackEntry?.arguments?.screenParam<UserScreenParam>()?.userId
        }
        return userId
    }

    private fun currentMediaId(scenario: ActivityScenario<MainActivity>): Long? {
        var mediaId: Long? = null
        scenario.onActivity { activity ->
            mediaId = (activity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment)
                .navController.currentBackStackEntry?.arguments?.screenParam<MediaScreenParam>()?.mediaId
        }
        return mediaId
    }

    private fun mediaAppBar(activity: MainActivity): AppBarLayout = activity.findViewById<View>(R.id.media_banner).parent.parent as AppBarLayout

    private fun reviewPage(page: Int, reviews: List<Review>, hasNextPage: Boolean): ReviewPage {
        val total = when {
            reviews.isEmpty() -> 0
            hasNextPage -> REVIEWS_PER_PAGE * 3
            else -> page * REVIEWS_PER_PAGE
        }
        val lastPage = when {
            total == 0 -> 1
            hasNextPage -> 3
            else -> page
        }
        return ReviewPage(
            reviews = reviews,
            pageInfo = pageInfo(page, lastPage, total, hasNextPage),
        )
    }

    private fun pageInfo(
        page: Int,
        lastPage: Int,
        total: Int,
        hasNextPage: Boolean,
    ) = PageInfoRecord(
        currentPage = page,
        lastPage = lastPage,
        perPage = REVIEWS_PER_PAGE,
        total = total,
        hasNextPage = hasNextPage,
        hasPreviousPage = page > 1,
    )

    private fun review(id: Long) = Review().apply {
        this.id = id
        summary = reviewSummary(id)
        mediaType = KeyUtil.ANIME
        body = "Full body for review $id"
        rating = 80
        ratingAmount = 100
        score = 80
        createdAt = 1_600_000_000L
        user.id = if (id == ANCHOR_REVIEW_ID) PROFILE_ID else PROFILE_ID + id
        user.name = reviewAuthorName(id)
        media = MediaBase().apply {
            this.id = MEDIA_ID
            type = KeyUtil.ANIME
            title = MediaTitle(null, null, null, "Review retention media")
        }
    }

    private fun reviewAuthorName(id: Long) = if (id == ANCHOR_REVIEW_ID) AUTHOR_NAME else "Review author $id"
    private fun reviewSummary(id: Long) = "Review summary $id"

    private data class ReviewPage(
        val reviews: List<Review>,
        val pageInfo: PageInfoRecord,
        val failure: Throwable? = null,
    )

    private data class ReviewRequest(val page: Int, val query: ReviewQueryKey)

    private data class ReviewFixture(
        val store: ReviewStore,
        val requests: CopyOnWriteArrayList<ReviewRequest>,
    )

    private companion object {
        const val MEDIA_ID = 91001L
        const val PROFILE_ID = 91002L

        // Leave room beyond the retained anchor so continuation is triggered after return.
        const val REVIEWS_PER_PAGE = 20
        const val ANCHOR_REVIEW_INDEX = 21
        const val ANCHOR_REVIEW_ID = 22L
        const val AUTHOR_NAME = "review-retention-author"
        const val WAIT_TIMEOUT_MILLIS = 20_000L
        val MEDIA_QUERY = ReviewQueryKey(mediaId = MEDIA_ID, mediaType = MediaType.ANIME, sort = null)
        const val REVIEW_READER_TAG = "review_reader"
    }
}
