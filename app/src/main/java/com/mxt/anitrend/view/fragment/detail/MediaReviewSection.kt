package com.mxt.anitrend.view.fragment.detail

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection

import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.view.container.CustomSwipeRefreshLayout
import com.mxt.anitrend.data.DatabaseHelper
import com.mxt.anitrend.data.store.mutation.MutationResult
import com.mxt.anitrend.databinding.FragmentListBinding
import com.mxt.anitrend.domain.model.ReviewRecord
import com.mxt.anitrend.data.store.review.ReviewQueryKey
import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.graphql.generated.ReviewRating
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.media.ManualGridAppendGate
import com.mxt.anitrend.ui.review.ReviewImageAction
import com.mxt.anitrend.ui.review.ReviewList
import com.mxt.anitrend.ui.review.distinctReviewRows
import com.mxt.anitrend.ui.state.EmptyState
import com.mxt.anitrend.ui.state.ErrorState
import com.mxt.anitrend.ui.state.LoadingState
import com.mxt.anitrend.util.KeyUtil

import com.mxt.anitrend.viewmodel.ReviewVoteActionResult
import com.mxt.anitrend.viewmodel.ReviewViewModel
import com.mxt.anitrend.viewmodel.ReviewSectionState
import io.noties.markwon.Markwon
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job

/**
 * View-only paged reviews section used by the media destination.
 *
 * The constructor callbacks and grouped state helpers intentionally preserve
 * the destination's existing review actions and lifecycle.
 */
@Suppress("LongParameterList", "TooManyFunctions")
class MediaReviewSection(
    context: Context,
    private val markwon: Markwon,
    private val databaseHelper: DatabaseHelper,
    private val viewModel: ReviewViewModel,
    private val mediaId: Long,
    @KeyUtil.MediaType private val mediaType: String?,
    private val onReviewImageAction: (ReviewImageAction, ReviewRecord) -> Unit,
    private val onReviewClick: (ReviewRecord) -> Unit,
) : CustomSwipeRefreshLayout.OnRefreshAndLoadListener {
    private val appContext = context
    private val reviewType = mediaType?.let { runCatching { MediaType.valueOf(it) }.getOrNull() }
    private val reviewQueryKey = ReviewQueryKey(mediaId = mediaId, mediaType = reviewType, sort = null)
    private val reviewItems = mutableStateOf<List<ReviewRecord>>(emptyList())
    private var reviewListState = LazyListState()
    private val loadMoreRevision = mutableStateOf(0)
    private val appendGate = ManualGridAppendGate()
    private var currentPage = 1
    private var pageHasNext: Boolean? = null
    private var requestInFlight = false

    private var lastCompletedRequestId = Long.MIN_VALUE
    private var binding: FragmentListBinding? = null
    private var collectionJob: Job? = null
    private data class InlineFeedback(
        val message: String,
        val actionLabel: Int,
        val onAction: () -> Unit,
    )
    private val inlineFeedback = mutableStateOf<InlineFeedback?>(null)
    private sealed interface SurfaceState {
        data object Loading : SurfaceState
        data object Content : SurfaceState
        data object Empty : SurfaceState
        data class Error(val message: String) : SurfaceState
    }
    private val surfaceState = mutableStateOf<SurfaceState>(SurfaceState.Loading)
    private val currentBinding: FragmentListBinding
        get() = checkNotNull(binding)

    /** Inflates and initializes the reviews view. */
    fun createView(inflater: LayoutInflater, container: ViewGroup?): View {
        val sectionBinding = FragmentListBinding.inflate(inflater, container, false)
        binding = sectionBinding
        sectionBinding.refreshLayout.setOnRefreshAndLoadListener(this)
        sectionBinding.refreshLayout.setPermitLoad(false)
        sectionBinding.refreshLayout.scrollBoundary = { direction ->
            when (direction) {
                -1 -> reviewListState.canScrollBackward
                1 -> reviewListState.canScrollForward
                else -> false
            }
        }
        sectionBinding.container.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        sectionBinding.container.setContent {
            val voteStates = viewModel.reviewVoteState.collectAsState().value
            AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                Box(Modifier.fillMaxSize()) {
                    when (val state = surfaceState.value) {
                        SurfaceState.Loading -> LoadingState(Modifier.fillMaxSize())
                        SurfaceState.Content -> {
                            Column(Modifier.fillMaxSize()) {
                                Box(Modifier.weight(1f)) {
                                    ReviewList(
                                        reviews = reviewItems.value,
                                        markwon = markwon,
                                        isBanner = false,
                                        voteStates = voteStates,
                                        listState = reviewListState,
                                        onVote = ::handleReviewVote,
                                        onImageAction = onReviewImageAction,
                                        onReviewClick = onReviewClick,
                                        loadMoreRevision = loadMoreRevision.value,
                                        onLoadMore = ::loadNextPage,
                                        modifier = Modifier.nestedScroll(rememberNestedScrollInteropConnection()),
                                    )
                                }
                                inlineFeedback.value?.let { feedback ->
                                    Snackbar(
                                        action = {
                                            TextButton(onClick = feedback.onAction) {
                                                Text(stringResource(feedback.actionLabel))
                                            }
                                        },
                                    ) {
                                        Text(feedback.message)
                                    }
                                }
                            }
                        }
                        SurfaceState.Empty ->
                            EmptyState(
                                title = stringResource(R.string.layout_empty_response),
                                actionLabel = stringResource(R.string.try_again),
                                onAction = ::onRefresh,
                                modifier = Modifier.fillMaxSize(),
                            )
                        is SurfaceState.Error ->
                            ErrorState(
                                message = state.message,
                                onRetry = ::retryFailedPage,
                                modifier = Modifier.fillMaxSize(),
                            )
                    }
                }
            }
        }
        return sectionBinding.root
    }

    /** Starts collecting query-qualified review state and rate events for [owner]. */
    fun start(owner: LifecycleOwner) {
        collectionJob?.cancel()
        bindState(viewModel.bindSectionState(mediaId, reviewType))
        collectionJob = owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.state.collect { state ->
                        state?.takeIf { it.query == reviewQueryKey }?.let(::render)
                    }
                }
                launch {
                    viewModel.rateReviewEvents.collect { outcome ->
                        val failure = outcome.result as? MutationResult.Failure ?: return@collect
                        Toast.makeText(appContext, failure.message, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    /** Activates the section after synchronously rebinding its complete query snapshot. */
    fun select() {
        val state = viewModel.bindSectionState(mediaId, reviewType)
        bindState(state)
        if (!state.hasLoaded && !state.isLoading && state.errorMessage == null) onRefresh()
    }

    private fun bindState(state: ReviewSectionState) {
        lastCompletedRequestId = state.lastCompletedRequestId
        render(state)
        if (!state.isLoading && state.errorMessage == null) {
            appendGate.onRequestSucceeded(state.lastPageAddedReviewCount)
        }
    }

    /** Refreshes the review list from its first page. */
    fun refresh() = onRefresh()

    fun destroyView() {
        collectionJob?.cancel()
        collectionJob = null
        binding?.apply {
            refreshLayout.setOnRefreshAndLoadListener(null)
            refreshLayout.scrollBoundary = null
            container.disposeComposition()
        }
        binding = null
    }

    /** Saves the visible review row and pixel offset under [key]. */
    fun saveState(outState: Bundle, key: String) {
        outState.putInt("$key.firstVisibleItemIndex", reviewListState.firstVisibleItemIndex)
        outState.putInt("$key.firstVisibleItemScrollOffset", reviewListState.firstVisibleItemScrollOffset)
    }

    /** Restores the review viewport before the list's first meaningful layout. */
    fun restoreState(savedState: Bundle?, key: String) {
        savedState ?: return
        reviewListState = LazyListState(
            firstVisibleItemIndex = savedState.getInt("$key.firstVisibleItemIndex", 0),
            firstVisibleItemScrollOffset = savedState.getInt("$key.firstVisibleItemScrollOffset", 0),
        )
    }

    /** Resets pagination and requests the first review page. */
    override fun onRefresh() {
        requestInFlight = false
        appendGate.onRequestFailed()
        currentPage = 1
        pageHasNext = null
        inlineFeedback.value = null
        load(currentPage)
    }

    /** Requests the next review page. */
    override fun onLoad() = loadNextPage()

    private fun loadNextPage() {
        if (requestInFlight || !appendGate.canRequestNextPage) return
        if (pageHasNext == false) {
            stopRefreshIndicators()
            return
        }
        currentPage++
        currentBinding.refreshLayout.setLoading(true)
        load(currentPage)
    }

    private fun load(page: Int) {
        if (mediaId == 0L || requestInFlight) return
        requestInFlight = true
        if (reviewItems.value.isEmpty()) surfaceState.value = SurfaceState.Loading
        appendGate.onRequestStarted()
        viewModel.load(mediaId = mediaId, type = reviewType, page = page)
    }

    private fun handleReviewVote(review: ReviewRecord, target: ReviewRating) {
        when (viewModel.voteReview(review, target, databaseHelper.currentUser != null)) {
            ReviewVoteActionResult.LOGIN_REQUIRED ->
                Toast.makeText(appContext, R.string.info_login_req, Toast.LENGTH_SHORT).show()
            ReviewVoteActionResult.BUSY ->
                Toast.makeText(appContext, R.string.busy_please_wait, Toast.LENGTH_SHORT).show()
            ReviewVoteActionResult.SUBMITTED -> Unit
        }
    }

    private fun render(state: ReviewSectionState) {
        // WhileSubscribed can replay an emission older than the synchronous binding.
        if (state.lastCompletedRequestId < lastCompletedRequestId) return
        reviewItems.value = distinctReviewRows(state.content.pageData)
        currentPage = state.currentPage
        pageHasNext = state.pageInfo?.hasNextPage()
        requestInFlight = state.isLoading
        renderStaleState(state.isStale)

        val errorMessage = state.errorMessage
        if (errorMessage != null) {
            showError(errorMessage)
            return
        }
        if (state.isLoading) {
            appendGate.onRequestStarted()
            if (reviewItems.value.isEmpty()) {
                showLoading()
                if (currentPage <= 1) {
                    currentBinding.refreshLayout.setRefreshing(true)
                } else {
                    currentBinding.refreshLayout.setLoading(true)
                }
            } else {
                showContent()
                if (currentPage <= 1) {
                    currentBinding.refreshLayout.setRefreshing(true)
                } else {
                    currentBinding.refreshLayout.setLoading(true)
                }
            }
            return
        }

        requestInFlight = false
        if (state.lastCompletedRequestId != lastCompletedRequestId) {
            lastCompletedRequestId = state.lastCompletedRequestId
            appendGate.onRequestSucceeded(state.lastPageAddedReviewCount)
            loadMoreRevision.value++
        }
        if (state.hasLoaded && reviewItems.value.isEmpty()) {
            showEmpty()
        } else if (reviewItems.value.isEmpty()) {
            showLoading()
        } else {
            showContent()
        }
    }
    private fun renderStaleState(isStale: Boolean) {
        if (isStale) {
            if (inlineFeedback.value?.actionLabel == R.string.review_stale_refresh) return
            inlineFeedback.value = InlineFeedback(
                message = appContext.getString(R.string.review_stale_message),
                actionLabel = R.string.review_stale_refresh,
                onAction = {
                    inlineFeedback.value = null
                    onRefresh()
                },
            )
        } else if (inlineFeedback.value?.actionLabel == R.string.review_stale_refresh) {
            inlineFeedback.value = null
        }
    }

    private fun showLoading() {
        if (reviewItems.value.isEmpty()) surfaceState.value = SurfaceState.Loading
    }

    private fun showContent() {
        stopRefreshIndicators()
        surfaceState.value = SurfaceState.Content
    }

    private fun showEmpty() {
        stopRefreshIndicators()
        inlineFeedback.value = null
        surfaceState.value = SurfaceState.Empty
    }
    private fun showError(message: String) {
        val failedPage = currentPage
        requestInFlight = false
        appendGate.onRequestFailed()
        stopRefreshIndicators()
        if (reviewItems.value.isEmpty()) {
            surfaceState.value = SurfaceState.Error(message)
        } else {
            surfaceState.value = SurfaceState.Content
            inlineFeedback.value = InlineFeedback(
                message = message,
                actionLabel = R.string.try_again,
                onAction = {
                    inlineFeedback.value = null
                    if (failedPage > 1) load(failedPage) else onRefresh()
                },
            )
        }
    }

    private fun retryFailedPage() {
        inlineFeedback.value = null
        if (currentPage > 1) load(currentPage) else onRefresh()
    }

    private fun stopRefreshIndicators() {
        currentBinding.refreshLayout.setRefreshing(false)
        currentBinding.refreshLayout.setLoading(false)
    }
}
