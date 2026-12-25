@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.sheet

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.mxt.anitrend.R
import com.mxt.anitrend.model.entity.base.UserBase
import com.mxt.anitrend.model.entity.container.attribute.PageInfo
import com.mxt.anitrend.model.entity.container.body.PageContainer
import com.mxt.anitrend.repository.UserRepository
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.view.sheet.BottomSheetListUsers
import com.mxt.anitrend.widget.ProgressLayoutTestActivity
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext

/**
 * Dialog-level regression seam for [BottomSheetListUsers] state delivery.
 *
 * The sheet attaches its content via `onCreateDialog` + `dialog.setContentView` and
 * never creates a fragment view, so state collection must run on the fragment
 * lifecycle, not `viewLifecycleOwner`. These tests launch the real dialog against the
 * real Koin graph with a stubbed [UserRepository] and assert that the terminal
 * ViewModel states actually leave the loading state and render into the dialog:
 * success renders rows, failure shows the error/retry view, and retry re-dispatches.
 *
 * Without the lifecycle fix, the dialog stays on its loading surface and the
 * terminal-state assertions below fail.
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class BottomSheetListUsersDialogStateTest {

    @get:Rule
    val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private var originalRepository: UserRepository? = null

    @After
    fun tearDown() {
        originalRepository?.let { GlobalContext.get().declare(it) }
        originalRepository = null
    }

    @Test
    fun loadingSurfaceShownWhileRequestPending_thenSuccessRendersRows() {
        val gate = CompletableDeferred<Unit>()
        var followersResult: Result<PageContainer<UserBase>> =
            Result.success(containerOf(user(2L, "user-2"), user(7L, "user-7")))
        var followerCalls = 0
        val repository = mockk<UserRepository>()
        coEvery {
            repository.getFollowers(1L, any(), any(), any())
        } coAnswers {
            followerCalls++
            gate.await()
            followersResult
        }
        coEvery {
            repository.getFollowing(any(), any(), any(), any())
        } returns Result.success(PageContainer())
        install(repository)

        ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
            scenario.onActivity { host -> showFollowersSheet(host) }

            compose.waitUntil(TIMEOUT_MS) {
                compose.onAllNodesWithContentDescription(
                    instrumentation.targetContext.getString(R.string.label_screen_loading),
                ).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription(
                instrumentation.targetContext.getString(R.string.label_screen_loading),
            ).assertIsDisplayed()

            gate.complete(Unit)

            waitForUsersToRender("user-2", "user-7")
            compose.waitForIdle()
            compose.onNodeWithText("user-2").assertIsDisplayed()
            compose.onNodeWithText("user-7").assertIsDisplayed()
            compose.onNodeWithContentDescription(
                instrumentation.targetContext.getString(R.string.label_screen_loading),
            ).assertDoesNotExist()
            assertEquals(1, followerCalls)
            coVerify(exactly = 1) { repository.getFollowers(1L, any(), any(), any()) }
        }
    }

    @Test
    fun failureLeavesLoading_showsErrorAndRetry() {
        var followersResult: Result<PageContainer<UserBase>> =
            Result.failure(RuntimeException("network down"))
        val repository = mockk<UserRepository>()
        coEvery {
            repository.getFollowers(1L, any(), any(), any())
        } coAnswers {
            followersResult
        }
        coEvery {
            repository.getFollowing(any(), any(), any(), any())
        } returns Result.success(PageContainer())
        install(repository)

        ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
            scenario.onActivity { host -> showFollowersSheet(host) }

            compose.waitUntil(TIMEOUT_MS) {
                compose.onAllNodesWithText("network down").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("network down").assertIsDisplayed()
            val retryLabel = instrumentation.targetContext.getString(R.string.try_again)
            compose.onNodeWithText(retryLabel).assertIsDisplayed()

            // Backend recovers: retry must re-dispatch the request and render rows.
            followersResult = Result.success(containerOf(user(2L, "user-2")))
            compose.onNodeWithText(retryLabel).performClick()
            waitForUsersToRender("user-2")
            compose.onNodeWithText("network down").assertDoesNotExist()
            compose.waitForIdle()
            compose.onNodeWithText("user-2").assertIsDisplayed()
            coVerify(exactly = 2) { repository.getFollowers(1L, any(), any(), any()) }
        }
    }

    @Test
    fun stopThenStartDoesNotDuplicateTheReplayedPage() {
        val repository = mockk<UserRepository>()
        coEvery {
            repository.getFollowers(1L, any(), any(), any())
        } returns Result.success(containerOf(user(2L, "user-2"), user(7L, "user-7")))
        coEvery {
            repository.getFollowing(any(), any(), any(), any())
        } returns Result.success(PageContainer())
        install(repository)

        ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
            scenario.onActivity { host -> showFollowersSheet(host) }

            waitForUsersToRender("user-2", "user-7")

            // Stopping re-subscribes the StateFlow collector on the way back to
            // STARTED; the replayed Success must not append its page again.
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            compose.waitForIdle()
            assertEquals(1, compose.onAllNodesWithText("user-2").fetchSemanticsNodes().size)
            assertEquals(1, compose.onAllNodesWithText("user-7").fetchSemanticsNodes().size)
            coVerify(exactly = 1) { repository.getFollowers(1L, any(), any(), any()) }
        }
    }

    @Test
    fun nextPageFailureThenRetryRequestsSamePageAndDeduplicatesRows() {
        var followerCalls = 0
        val pageTwoRequested = CompletableDeferred<Unit>()
        val pageTwoFailure = CompletableDeferred<Unit>()
        val repository = mockk<UserRepository>()
        coEvery {
            repository.getFollowers(1L, any(), any(), any())
        } coAnswers {
            val page = invocation.args[1] as Int
            followerCalls++
            when {
                followerCalls == 1 -> Result.success(
                    containerOf(user(2L, "user-2"), user(7L, "user-7"), hasNextPage = true),
                )
                page > 1 && followerCalls == 2 -> {
                    pageTwoRequested.complete(Unit)
                    pageTwoFailure.await()
                    Result.failure(RuntimeException("next page down"))
                }
                page > 1 -> Result.success(
                    containerOf(user(7L, "user-7"), user(9L, "user-9")),
                )
                else -> Result.success(containerOf(user(2L, "user-2"), user(7L, "user-7")))
            }
        }
        coEvery {
            repository.getFollowing(any(), any(), any(), any())
        } returns Result.success(PageContainer())
        install(repository)

        ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
            scenario.onActivity { host -> showFollowersSheet(host) }

            waitForUsersToRender("user-2", "user-7")
            compose.waitUntil(TIMEOUT_MS) { pageTwoRequested.isCompleted }
            pageTwoFailure.complete(Unit)

            compose.waitUntil(TIMEOUT_MS) {
                compose.onAllNodesWithText("next page down").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("user-2").assertIsDisplayed()
            compose.onNodeWithText("user-7").assertIsDisplayed()
            val retryLabel = instrumentation.targetContext.getString(R.string.try_again)
            compose.onNodeWithText(retryLabel).assertIsDisplayed().performClick()

            // Retry re-requests the failed page and appends only its unseen user ID.
            waitForUsersToRender("user-2", "user-7", "user-9")
            compose.onNodeWithText("user-2").assertIsDisplayed()
            compose.onNodeWithText("user-7").assertIsDisplayed()
            compose.onNodeWithText("user-9").assertIsDisplayed()
            assertEquals(1, compose.onAllNodesWithText("user-7").fetchSemanticsNodes().size)
            compose.onNodeWithText("next page down").assertDoesNotExist()
            coVerify(exactly = 1) { repository.getFollowers(1L, 1, any(), any()) }
            coVerify(exactly = 2) { repository.getFollowers(1L, 2, any(), any()) }
        }
    }

    @Test
    fun nonemptyThenEmptyRefreshClearsRowsAndShowsEmptySurface() {
        var followerCalls = 0
        val repository = mockk<UserRepository>()
        coEvery {
            repository.getFollowers(1L, any(), any(), any())
        } coAnswers {
            followerCalls++
            if (followerCalls == 1) {
                Result.success(containerOf(user(2L, "user-2"), user(7L, "user-7")))
            } else {
                Result.success(PageContainer())
            }
        }
        coEvery {
            repository.getFollowing(any(), any(), any(), any())
        } returns Result.success(PageContainer())
        install(repository)

        ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
            var activity: FragmentActivity? = null
            scenario.onActivity { host ->
                activity = host
                showFollowersSheet(host)
            }
            waitForUsersToRender("user-2", "user-7")

            // A successful but now-empty page 1 must replace the rows and reach
            // the empty surface instead of leaving stale rows behind.
            instrumentation.runOnMainSync {
                sheetFragment(activity!!)?.makeRequest()
            }
            val emptyMessage = instrumentation.targetContext.getString(R.string.layout_empty_response)
            compose.waitUntil(TIMEOUT_MS) {
                compose.onAllNodesWithText(emptyMessage).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText(emptyMessage).assertIsDisplayed()
            compose.onNodeWithText("user-2").assertDoesNotExist()
            compose.onNodeWithText("user-7").assertDoesNotExist()
        }
    }

    private fun showFollowersSheet(activity: FragmentActivity) {
        BottomSheetListUsers
            .Builder()
            .setUserId(1L)
            .setRequestType(KeyUtil.USER_FOLLOWERS_REQ)
            .setModelCount(2)
            .setTitle(R.string.title_bottom_sheet_likes)
            .build()
            .let { it as BottomSheetListUsers }
            .show(activity.supportFragmentManager, SHEET_TAG)
    }

    private fun install(repository: UserRepository) {
        val koin = GlobalContext.get()
        if (originalRepository == null) {
            originalRepository = koin.get()
        }
        koin.declare(repository)
    }

    private fun sheetFragment(activity: FragmentActivity): BottomSheetListUsers? = activity.supportFragmentManager.findFragmentByTag(SHEET_TAG) as? BottomSheetListUsers

    private fun waitForUsersToRender(vararg names: String) {
        compose.waitUntil(TIMEOUT_MS) {
            names.all { name ->
                compose.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty()
            }
        }
    }

    private fun user(
        id: Long,
        name: String,
    ): UserBase = UserBase(name = name).apply {
        this.id = id
    }

    private fun containerOf(
        vararg users: UserBase,
        hasNextPage: Boolean = false,
    ): PageContainer<UserBase> = PageContainer<UserBase>().apply {
        pageData = users.toList()
        pageInfo = PageInfo().apply { setHasNextPage(hasNextPage) }
    }

    private companion object {
        const val SHEET_TAG = "users-list-sheet-state-test"
        const val TIMEOUT_MS = 8_000L
    }
}
