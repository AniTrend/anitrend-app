package com.mxt.anitrend.sheet

import android.os.Bundle
import android.view.View
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.fragment.app.DialogFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.GeneralLocation
import androidx.test.espresso.action.GeneralSwipeAction
import androidx.test.espresso.action.Press
import androidx.test.espresso.action.Swipe
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.mxt.anitrend.R
import com.mxt.anitrend.data.store.review.InMemoryReviewStore
import com.mxt.anitrend.data.store.review.ReviewStore
import com.mxt.anitrend.data.store.review.ReviewStoreChange
import com.mxt.anitrend.domain.model.ReviewRecord
import androidx.test.platform.app.InstrumentationRegistry
import com.mxt.anitrend.domain.model.UserSummaryRecord
import com.mxt.anitrend.model.api.retro.base.GiphyService
import com.mxt.anitrend.model.entity.base.UserBase
import com.mxt.anitrend.model.entity.giphy.Giphy
import com.mxt.anitrend.model.entity.giphy.GiphyContainer
import com.mxt.anitrend.model.entity.giphy.Pagination
import com.mxt.anitrend.model.entity.container.attribute.PageInfo
import com.mxt.anitrend.model.entity.container.body.PageContainer
import com.mxt.anitrend.repository.UserRepository
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.view.sheet.BottomSheetGiphy
import com.mxt.anitrend.view.sheet.BottomReviewReader
import com.mxt.anitrend.view.sheet.BottomSheetListUsers
import com.mxt.anitrend.view.sheet.BottomSheetUsers
import com.mxt.anitrend.widget.ProgressLayoutTestActivity
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import retrofit2.Response

@RunWith(AndroidJUnit4::class)
class CollectionSheetTouchScrollTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun downwardDragWithinUserResultsScrollsWithoutDismissingTheSheet() {
        ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
            val sheet = BottomSheetUsers.Builder()
                .setModel((1L..60L).map { id -> UserBase(name = "User $id").apply { this.id = id } })
                .setTitle(R.string.title_bottom_sheet_likes)
                .build()
            scenario.onActivity { sheet.showNow(it.supportFragmentManager, "users-touch") }
            assertMidListDrag(scenario, sheet, R.id.userListComposeView)
        }
    }

    @Test
    fun downwardDragWithinGifResultsScrollsWithoutDismissingTheSheet() {
        val koin = GlobalContext.get()
        val originalService = koin.get<GiphyService>()
        val service = mockk<GiphyService>()
        val gifs = (1..90).map { Giphy(id = "$it", title = "GIF $it") }
        coEvery { service.getTrending(any(), any(), any(), any()) } returns
            Response.success(GiphyContainer(gifs, Pagination(total_count = gifs.size, count = gifs.size)))
        koin.declare(service)
        try {
            ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
                val sheet = BottomSheetGiphy().apply {
                    arguments = Bundle().apply { putInt(KeyUtil.arg_title, R.string.title_giphy_preview) }
                }
                scenario.onActivity { sheet.showNow(it.supportFragmentManager, "giphy-touch") }
                compose.waitUntil(timeoutMillis = 10_000L) { scrollOffsets().isNotEmpty() }
                val context = InstrumentationRegistry.getInstrumentation().targetContext
                if (compose.onAllNodesWithText(context.getString(R.string.title_new_feature)).fetchSemanticsNodes().isNotEmpty()) {
                    compose.onNodeWithText(context.getString(R.string.Close)).performClick()
                    compose.waitForIdle()
                }
                assertMidListDrag(scenario, sheet, R.id.giphy_grid_compose_view)
            }
        } finally {
            koin.declare(originalService)
        }
    }

    @Test
    fun downwardDragWithinFollowerResultsScrollsWithoutDismissingTheSheet() {
        val koin = GlobalContext.get()
        val originalRepository = koin.get<UserRepository>()
        val repository = mockk<UserRepository>()
        val users = (1L..60L).map { id ->
            UserBase(name = "User $id").apply { this.id = id }
        }
        val page = PageContainer<UserBase>().apply {
            pageData = users
            pageInfo = PageInfo().apply { setHasNextPage(false) }
        }
        coEvery { repository.getFollowers(1L, any(), any(), any()) } returns Result.success(page)
        coEvery { repository.getFollowing(any(), any(), any(), any()) } returns Result.success(PageContainer())
        koin.declare(repository)
        try {
            ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
                val sheet = BottomSheetListUsers.Builder()
                    .setUserId(1L)
                    .setRequestType(KeyUtil.USER_FOLLOWERS_REQ)
                    .setModelCount(users.size)
                    .setTitle(R.string.title_bottom_sheet_likes)
                    .build() as BottomSheetListUsers
                scenario.onActivity { sheet.showNow(it.supportFragmentManager, "followers-touch") }
                compose.waitUntil(timeoutMillis = 10_000L) { sheet.userItems.value.size == users.size }
                assertMidListDrag(scenario, sheet, R.id.userListComposeView)
            }
        } finally {
            koin.declare(originalRepository)
        }
    }

    @Test
    fun selectingReviewAuthorRevealsTheDestinationInsteadOfLeavingTheReaderAboveIt() {
        val koin = GlobalContext.get()
        val originalStore = koin.get<ReviewStore>()
        val store: ReviewStore = InMemoryReviewStore()
        val review = ReviewRecord(
            id = 51L,
            summary = "A review",
            mediaType = "ANIME",
            body = "Review body",
            rating = 1,
            ratingAmount = 1,
            userRating = null,
            score = 80,
            isPrivate = false,
            createdAt = 1_600_000_000L,
            user = UserSummaryRecord(id = 7L, name = "Ada", avatar = null, siteUrl = null),
            media = null,
            revision = 1L,
        )
        runBlocking { store.apply(ReviewStoreChange.ReviewSaved(review, revision = 1L, isCreate = false)) }
        koin.declare(store)
        try {
            ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
                var selectedUserId: Long? = null
                val sheet = BottomReviewReader.Builder()
                    .setReview(review)
                    .build() as BottomReviewReader
                lateinit var profileDescription: String
                scenario.onActivity { activity ->
                    profileDescription = activity.getString(R.string.description_review_open_profile, "Ada")
                    activity.supportFragmentManager.setFragmentResultListener(
                        BottomReviewReader.AUTHOR_RESULT_KEY,
                        activity,
                    ) { _, result ->
                        selectedUserId = result.getLong(BottomReviewReader.AUTHOR_ID_KEY)
                    }
                    sheet.showNow(activity.supportFragmentManager, "review-author")
                }
                compose.waitForIdle()
                compose.onNodeWithContentDescription(profileDescription).performClick()
                compose.waitUntil(timeoutMillis = 3_000L) { sheet.dialog?.isShowing != true }
                assertEquals(7L, selectedUserId)
            }
        } finally {
            koin.declare(originalStore)
        }
    }

    @Test
    fun selectingALikerDismissesTheOwningSheet() {
        ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
            var selectedUserId: Long? = null
            val sheet = BottomSheetUsers.Builder()
                .setModel(listOf(UserBase(name = "Ada").apply { id = 7L }))
                .setOnUserClick { selectedUserId = it.userId }
                .setTitle(R.string.title_bottom_sheet_likes)
                .build()
            scenario.onActivity { sheet.showNow(it.supportFragmentManager, "liker-profile") }
            compose.onNodeWithText("Ada").performClick()
            compose.waitUntil(timeoutMillis = 3_000L) { sheet.dialog?.isShowing != true }
            assertEquals(7L, selectedUserId)
        }
    }

    @Test
    fun selectingAFollowedUserDismissesTheOwningSheet() {
        val koin = GlobalContext.get()
        val originalRepository = koin.get<UserRepository>()
        val repository = mockk<UserRepository>()
        val page = PageContainer<UserBase>().apply {
            pageData = listOf(UserBase(name = "Ada").apply { id = 7L })
            pageInfo = PageInfo().apply { setHasNextPage(false) }
        }
        coEvery { repository.getFollowing(1L, any(), any(), any()) } returns Result.success(page)
        koin.declare(repository)
        try {
            ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
                var selectedUserId: Long? = null
                val sheet = BottomSheetListUsers.Builder()
                    .setUserId(1L)
                    .setRequestType(KeyUtil.USER_FOLLOWING_REQ)
                    .setModelCount(1)
                    .setOnUserClick { selectedUserId = it.userId }
                    .setTitle(R.string.title_bottom_sheet_following)
                    .build()
                scenario.onActivity { sheet.showNow(it.supportFragmentManager, "following-profile") }
                compose.waitUntil(timeoutMillis = 10_000L) {
                    compose.onAllNodesWithText("Ada").fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText("Ada").performClick()
                compose.waitUntil(timeoutMillis = 3_000L) { sheet.dialog?.isShowing != true }
                assertEquals(7L, selectedUserId)
            }
        } finally {
            koin.declare(originalRepository)
        }
    }

    private fun assertMidListDrag(
        scenario: ActivityScenario<ProgressLayoutTestActivity>,
        sheet: DialogFragment,
        hostId: Int,
    ) {
        compose.waitUntil(timeoutMillis = 10_000L) { scrollOffsets().isNotEmpty() }
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(30)
        compose.waitForIdle()
        val before = scrollOffsets()
        assertTrue("results must be scrolled before the downward drag", before.any { it > 0f })
        var topBefore = 0
        scenario.onActivity {
            topBefore = requireNotNull(sheet.dialog)
                .findViewById<View>(com.google.android.material.R.id.design_bottom_sheet).top
        }
        onView(withId(hostId)).perform(
            GeneralSwipeAction(
                Swipe.SLOW,
                GeneralLocation.translate(GeneralLocation.TOP_CENTER, 0f, 0.25f),
                GeneralLocation.translate(GeneralLocation.BOTTOM_CENTER, 0f, -0.25f),
                Press.FINGER,
            ),
        )
        compose.waitForIdle()
        val after = scrollOffsets()
        assertTrue("downward touch must return toward earlier rows: before=$before after=$after", before.zip(after).any { (a, b) -> b < a })
        scenario.onActivity {
            assertTrue("mid-list dragging must not dismiss the dialog", sheet.dialog?.isShowing == true)
            val surface = requireNotNull(sheet.dialog)
                .findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            assertEquals(topBefore, surface.top)
            assertEquals(BottomSheetBehavior.STATE_EXPANDED, BottomSheetBehavior.from(surface).state)
        }
    }

    private fun scrollOffsets(): List<Float> = compose.onAllNodes(
        SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange),
        useUnmergedTree = true,
    ).fetchSemanticsNodes().map { it.config[SemanticsProperties.VerticalScrollAxisRange].value() }
}
