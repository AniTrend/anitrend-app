@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.ui

import android.view.LayoutInflater
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.view.container.CustomSwipeRefreshLayout
import com.mxt.anitrend.data.DatabaseHelper
import com.mxt.anitrend.data.mapper.toReviewRecord
import com.mxt.anitrend.data.store.review.ReviewQueryKey
import com.mxt.anitrend.domain.model.ReviewRecord
import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.model.entity.anilist.Review
import com.mxt.anitrend.model.entity.anilist.meta.MediaTitle
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.model.entity.container.attribute.PageInfo
import com.mxt.anitrend.model.entity.container.body.PageContainer
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.markdown.createRouteMarkwon
import com.mxt.anitrend.view.fragment.detail.MediaReviewSection
import com.mxt.anitrend.viewmodel.ReviewSectionState
import com.mxt.anitrend.viewmodel.ReviewVotePendingState
import com.mxt.anitrend.viewmodel.ReviewViewModel
import com.mxt.anitrend.widget.ProgressLayoutTestActivity
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@LargeTest
class MediaReviewSectionAppendGateTest {
    @Test
    fun cachedLoadingReplayAfterSynchronousBindStillAllowsTheNextPageRequest() {
        val query = ReviewQueryKey(mediaId = MEDIA_ID, mediaType = MediaType.ANIME, sort = null)
        val rows = (1L..20L).map(::reviewRecord)
        val pageInfo = PageInfo(total = 30, perPage = PAGE_SIZE, currentPage = 2).apply {
            setHasNextPage(true)
        }
        val completed = ReviewSectionState(
            query = query,
            requestToken = 5L,
            requestId = COMPLETED_REQUEST_ID,
            lastCompletedRequestId = COMPLETED_REQUEST_ID,
            content = PageContainer<ReviewRecord>().apply {
                pageData = rows
                this.pageInfo = pageInfo
            },
            pageInfo = pageInfo,
            currentPage = 2,
            hasLoaded = true,
            isLoading = false,
            errorMessage = null,
            isStale = false,
            lastPageAddedReviewCount = PAGE_SIZE,
            canRequestNextPage = true,
        )
        val cachedLoading = completed.copy(
            lastCompletedRequestId = COMPLETED_REQUEST_ID - 1L,
            isLoading = true,
            lastPageAddedReviewCount = 0,
            canRequestNextPage = false,
        )
        val states = MutableStateFlow<ReviewSectionState?>(completed)
        val viewModel = mockk<ReviewViewModel>(relaxed = true)
        every { viewModel.state } returns states
        every { viewModel.reviewVoteState } returns MutableStateFlow<Map<Long, ReviewVotePendingState>>(emptyMap())
        every { viewModel.rateReviewEvents } returns emptyFlow()
        every { viewModel.bindSectionState(MEDIA_ID, MediaType.ANIME) } returns completed
        val owner = TestLifecycleOwner()
        var section: MediaReviewSection? = null
        var replayLoadingWasDisplayed = false
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        var hostActivity: ProgressLayoutTestActivity? = null

        ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
            try {
                scenario.onActivity { activity ->
                    hostActivity = activity
                    val reviewSection = MediaReviewSection(
                        context = activity,
                        markwon = createRouteMarkwon(activity),
                        databaseHelper = mockk<DatabaseHelper>(relaxed = true),
                        viewModel = viewModel,
                        mediaId = MEDIA_ID,
                        mediaType = KeyUtil.ANIME,
                        onReviewImageAction = { _, _ -> },
                        onReviewClick = {},
                    )
                    section = reviewSection
                    activity.setContentView(reviewSection.createView(LayoutInflater.from(activity), null))
                    owner.moveTo(Lifecycle.State.CREATED)
                    reviewSection.start(owner)
                    reviewSection.select()
                    assertFalse(activity.findViewById<CustomSwipeRefreshLayout>(R.id.refreshLayout).isLoading())
                }

                // No review-state collector is active yet, so this becomes the replayed cached value.
                states.value = cachedLoading
                scenario.onActivity { owner.moveTo(Lifecycle.State.STARTED) }
                instrumentation.runOnMainSync {
                    val activity = requireNotNull(hostActivity)
                    replayLoadingWasDisplayed =
                        activity.findViewById<CustomSwipeRefreshLayout>(R.id.refreshLayout).isLoading()
                    states.value = completed
                }
                instrumentation.runOnMainSync { section?.onLoad() }

                verify(exactly = 1) {
                    viewModel.load(mediaId = MEDIA_ID, type = MediaType.ANIME, page = 3)
                }
                assertFalse("the restored completed request must not remain in cached-loading UI", replayLoadingWasDisplayed)
            } finally {
                instrumentation.runOnMainSync {
                    val activity = requireNotNull(hostActivity)
                    activity.findViewById<CustomSwipeRefreshLayout>(R.id.refreshLayout).apply {
                        setLoading(false)
                        setRefreshing(false)
                    }
                    owner.moveTo(Lifecycle.State.DESTROYED)
                    section?.destroyView()
                }
            }
        }
    }

    private fun reviewRecord(id: Long): ReviewRecord = Review().apply {
        this.id = id
        summary = "Review summary $id"
        mediaType = KeyUtil.ANIME
        body = "Review body $id"
        rating = 80
        ratingAmount = 100
        score = 80
        createdAt = 1_600_000_000L
        user.id = 50_000L + id
        user.name = "Review author $id"
        media = MediaBase().apply {
            this.id = MEDIA_ID
            type = KeyUtil.ANIME
            title = MediaTitle(null, null, null, "Review gate media")
        }
    }.toReviewRecord(revision = 1L)

    private class TestLifecycleOwner : LifecycleOwner {
        private val registry = LifecycleRegistry(this)

        override val lifecycle: Lifecycle
            get() = registry

        fun moveTo(state: Lifecycle.State) {
            registry.currentState = state
        }
    }

    private companion object {
        const val MEDIA_ID = 91_001L
        const val PAGE_SIZE = 10
        const val COMPLETED_REQUEST_ID = 5L
    }
}
