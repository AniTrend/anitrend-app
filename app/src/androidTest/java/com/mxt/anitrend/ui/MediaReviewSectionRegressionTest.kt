@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.ui

import android.content.Context
import android.content.Intent
import android.view.View
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.mxt.anitrend.R
import com.mxt.anitrend.data.mapper.toReviewRecord
import com.mxt.anitrend.data.store.review.InMemoryReviewStore
import com.mxt.anitrend.data.store.review.ReviewQueryKey
import com.mxt.anitrend.data.store.review.ReviewStore
import com.mxt.anitrend.data.store.review.ReviewStoreChange
import com.mxt.anitrend.domain.mediadetail.model.MediaDetailRecord
import com.mxt.anitrend.domain.mediadetail.model.MediaOverviewRecord
import com.mxt.anitrend.domain.model.PageInfoRecord
import com.mxt.anitrend.model.entity.anilist.Review
import com.mxt.anitrend.model.entity.anilist.meta.MediaTitle
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.model.entity.container.attribute.PageInfo
import com.mxt.anitrend.model.entity.container.body.PageContainer
import com.mxt.anitrend.navigation.extension.screenParam
import com.mxt.anitrend.navigation.model.UserScreenParam
import com.mxt.anitrend.repository.BrowseRepository
import com.mxt.anitrend.repository.MediaRepository
import com.mxt.anitrend.repository.UserRepository
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.view.SINGLE_CHOICE_FILTER_CHIPS_TAG
import com.mxt.anitrend.view.activity.index.MainActivity
import com.mxt.anitrend.view.fragment.detail.MediaFragment
import com.mxt.anitrend.view.fragment.detail.MediaSection
import com.mxt.anitrend.viewmodel.MediaViewModel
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

@RunWith(AndroidJUnit4::class)
@LargeTest
class MediaReviewSectionRegressionTest {
    @get:Rule
    val composeRule = androidx.compose.ui.test.junit4.createEmptyComposeRule()

    @Before
    fun prepareAuthenticatedSession() {
        TestSessionUtil.setAuthenticated(ApplicationProvider.getApplicationContext(), authenticated = true)
    }

    @After
    fun resetUnauthenticatedSession() {
        TestSessionUtil.setAuthenticated(ApplicationProvider.getApplicationContext(), authenticated = false)
    }

    @Test
    fun idOnlyMediaIngressUsesTheCapturedNullableReviewTypeForReaderNavigation() {
        withTypelessReviewFixture { fixture ->
            val context = ApplicationProvider.getApplicationContext<Context>()
            ActivityScenario.launch<MainActivity>(typelessMediaIntent(context)).use { scenario ->
                composeRule.waitUntil("real Media destination is foreground", WAIT_TIMEOUT_MILLIS) {
                    currentDestination(scenario) == R.id.mediaFragment
                }
                composeRule.waitUntil("the actual Media record resolves to Anime before Reviews opens", WAIT_TIMEOUT_MILLIS) {
                    resolvedMediaType(scenario) == KeyUtil.ANIME
                }
                composeRule.waitForIdle()
                selectReviews(context)
                composeRule.waitUntil("the nullable-type review query commits its page", WAIT_TIMEOUT_MILLIS) {
                    fixture.requests.any { it.page == 1 } &&
                        fixture.store.state.value.queries[TYPELESS_QUERY]?.loadedPages?.contains(1) == true
                }
                assertEquals(listOf(ReviewRequest(1, TYPELESS_QUERY)), fixture.requests.toList())
                composeRule.onNodeWithText(AUTHOR_NAME).assertIsDisplayed()
                composeRule.onAllNodesWithText(context.getString(R.string.text_read_more))[0].performClick()

                composeRule.waitUntil("Read More opens the actual reader for type-less Media", WAIT_TIMEOUT_MILLIS) {
                    isReviewReaderShowing(scenario)
                }
                lateinit var readerOwner: FragmentManager
                lateinit var readerDecor: View
                scenario.onActivity { activity ->
                    val navHost = activity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
                    val host = requireNotNull(navHost.childFragmentManager.primaryNavigationFragment)
                    val reader = requireNotNull(host.childFragmentManager.findFragmentByTag(REVIEW_READER_TAG) as? DialogFragment)
                    readerOwner = reader.parentFragmentManager
                    readerDecor = requireNotNull(reader.dialog?.window).decorView
                }
                val authorDescription = context.getString(R.string.description_review_open_profile, AUTHOR_NAME)
                val readerAuthor = hasContentDescription(authorDescription) and SemanticsMatcher("in the review reader window") {
                    (it.root as? ViewRootForTest)?.view?.rootView === readerDecor
                }
                val authorActions = composeRule.onAllNodes(readerAuthor)
                composeRule.waitUntil("the actual reader exposes its author action", WAIT_TIMEOUT_MILLIS) {
                    authorActions.fetchSemanticsNodes().size == 1
                }
                authorActions[0].assertIsDisplayed().performClick()
                composeRule.waitUntil("the reader author reaches the actual Profile destination", WAIT_TIMEOUT_MILLIS) {
                    var readerRemoved = false
                    scenario.onActivity { readerRemoved = readerOwner.findFragmentByTag(REVIEW_READER_TAG) == null }
                    currentDestination(scenario) == R.id.profileFragment && readerRemoved
                }

                assertEquals(PROFILE_ID, currentProfileUserId(scenario))
                Espresso.pressBack()
                composeRule.waitUntil("Back returns to the original Media destination", WAIT_TIMEOUT_MILLIS) {
                    currentDestination(scenario) == R.id.mediaFragment
                }
                org.junit.Assert.assertFalse(isReviewReaderShowing(scenario))
            }
        }
    }

    private fun withTypelessReviewFixture(block: (TypelessReviewFixture) -> Unit) {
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
            Result.failure<MediaOverviewRecord>(IllegalStateException("Media overview is outside this reader navigation assertion"))
        coEvery { userRepository.getUserBase(id = any(), userName = any()) } returns
            Result.failure(IllegalStateException("Profile transport is outside this navigation assertion"))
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
            val query = arg<ReviewQueryKey?>(7) ?: error("Review requests must carry their canonical query key")
            val token = arg<Long>(8)
            requests += ReviewRequest(page, query)
            val pageReviews = if (page == 1) listOf(reviewEntity(ANCHOR_REVIEW_ID)) else emptyList()
            val pageInfoRecord = PageInfoRecord(
                currentPage = page,
                lastPage = 1,
                perPage = PAGE_SIZE,
                total = 1,
                hasNextPage = false,
                hasPreviousPage = false,
            )
            reviewStore.apply(
                ReviewStoreChange.PageLoaded(
                    queryKey = query,
                    page = page,
                    token = token,
                    reviews = pageReviews.map { it.toReviewRecord(revision = token) },
                    pageInfo = pageInfoRecord,
                ),
            )
            Result.success(
                PageContainer<Review>().apply {
                    pageData = pageReviews
                    pageInfo = PageInfo(total = 1, perPage = PAGE_SIZE, currentPage = page)
                        .apply { setHasNextPage(false) }
                },
            )
        }

        koin.declare(mediaRepository)
        koin.declare(browseRepository)
        koin.declare(userRepository)
        koin.declare(reviewStore)
        try {
            block(TypelessReviewFixture(reviewStore, requests))
        } finally {
            koin.declare(originalReviewStore)
            koin.declare(originalUserRepository)
            koin.declare(originalBrowseRepository)
            koin.declare(originalMediaRepository)
        }
    }

    private fun selectReviews(context: Context) {
        val label = context.getString(MediaSection.REVIEWS.titleRes)
        val chip = hasText(label, ignoreCase = true) and
            hasAnyAncestor(hasTestTag(SINGLE_CHOICE_FILTER_CHIPS_TAG))
        composeRule.onNodeWithTag(SINGLE_CHOICE_FILTER_CHIPS_TAG)
            .performScrollToNode(hasText(label, ignoreCase = true))
        composeRule.onNode(chip).performClick()
    }

    private fun typelessMediaIntent(context: Context): Intent = Intent(context, MainActivity::class.java)
        .putExtra(MainActivity.EXTRA_ROUTE, MainActivity.ROUTE_MEDIA)
        .putExtra(KeyUtil.arg_id, MEDIA_ID)

    private fun resolvedMediaType(scenario: ActivityScenario<MainActivity>): String? {
        var type: String? = null
        scenario.onActivity { activity ->
            val navHost = activity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
            val fragment = navHost.childFragmentManager.fragments.filterIsInstance<MediaFragment>().firstOrNull()
            if (fragment != null) {
                type = (ViewModelProvider(fragment)[MediaViewModel::class.java].state.value as? MediaViewModel.UiState.Success)
                    ?.media
                    ?.type
            }
        }
        return type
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

    private fun isReviewReaderShowing(scenario: ActivityScenario<MainActivity>): Boolean {
        var isShowing = false
        scenario.onActivity { activity ->
            val navHost = activity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
            val currentHost = navHost.childFragmentManager.primaryNavigationFragment
            val reader = currentHost?.childFragmentManager?.findFragmentByTag(REVIEW_READER_TAG)
                as? androidx.fragment.app.DialogFragment
            isShowing = reader?.dialog?.isShowing == true
        }
        return isShowing
    }

    private fun reviewEntity(id: Long) = Review().apply {
        this.id = id
        summary = "Review summary $id"
        mediaType = KeyUtil.ANIME
        body = "Review body $id"
        rating = 80
        ratingAmount = 100
        score = 80
        createdAt = 1_600_000_000L
        user.id = if (id == ANCHOR_REVIEW_ID) PROFILE_ID else PROFILE_ID + id
        user.name = AUTHOR_NAME
        media = MediaBase().apply {
            this.id = MEDIA_ID
            type = KeyUtil.ANIME
            title = MediaTitle(null, null, null, "Review retention media")
        }
    }

    private data class ReviewRequest(val page: Int, val query: ReviewQueryKey)

    private data class TypelessReviewFixture(
        val store: ReviewStore,
        val requests: CopyOnWriteArrayList<ReviewRequest>,
    )

    private companion object {
        const val MEDIA_ID = 91_001L
        const val PAGE_SIZE = 10
        const val ANCHOR_REVIEW_ID = 12L
        const val PROFILE_ID = 91_002L
        const val AUTHOR_NAME = "review-retention-author"
        const val REVIEW_READER_TAG = "review_reader"
        const val WAIT_TIMEOUT_MILLIS = 20_000L
        val TYPELESS_QUERY = ReviewQueryKey(mediaId = MEDIA_ID, mediaType = null, sort = null)
    }
}
