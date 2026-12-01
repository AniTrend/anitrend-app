package com.mxt.anitrend.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mxt.anitrend.data.mapper.toPageInfo
import com.mxt.anitrend.data.store.review.ReviewQueryKey
import com.mxt.anitrend.data.store.review.ReviewStore
import com.mxt.anitrend.data.store.review.ReviewQuerySnapshot
import com.mxt.anitrend.data.store.review.ReviewQueryResult
import com.mxt.anitrend.data.store.review.projectQuery
import com.mxt.anitrend.data.store.mutation.RequestSequence
import com.mxt.anitrend.domain.model.ReviewRecord
import com.mxt.anitrend.domain.review.interactor.RateReviewInteractor
import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.graphql.generated.ReviewRating
import com.mxt.anitrend.model.entity.container.body.PageContainer
import com.mxt.anitrend.repository.BrowseRepository
import com.mxt.anitrend.util.KeyUtil
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber

class ReviewViewModel(
    private val browseRepository: BrowseRepository,
    private val reviewStore: ReviewStore,
    private val requestSequence: RequestSequence,
    private val rateReviewInteractor: RateReviewInteractor,
) : ViewModel() {

    private data class ScreenState(
        val queryKey: ReviewQueryKey? = null,
        val requestToken: Long = 0L,
        val requestId: Long = 0L,
        val lastRequestedPage: Int = 1,
        val isLoading: Boolean = false,
        val errorMessage: String? = null,
        val lastCompletedRequestId: Long = 0L,
        val lastPageAddedReviewCount: Int = 0,
    )

    private val screenState = MutableStateFlow(ScreenState())
    private val reviewVoteStateOwner = ReviewVoteStateOwner(viewModelScope)
    internal val reviewVoteState: StateFlow<Map<Long, ReviewVotePendingState>> = reviewVoteStateOwner.state

    private val _rateReviewEvents = Channel<ReviewRateOutcome>(Channel.BUFFERED)

    /**
     * One-shot mutation outcomes. Vote loading state is owned by [reviewVoteStateOwner]
     * and completes by review id; these events surface mutation failures.
     *
     * The buffered channel retains outcomes emitted while the fragment collector is
     * inactive, delivering them when the view becomes started again.
     */
    val rateReviewEvents: Flow<ReviewRateOutcome> = _rateReviewEvents.receiveAsFlow()

    internal val state: StateFlow<ReviewSectionState?> =
        screenState
            .flatMapLatest { request ->
                val queryKey = request.queryKey ?: return@flatMapLatest flowOf(null)
                reviewStore.observeQuery(queryKey).map { query ->
                    sectionState(
                        queryKey = queryKey,
                        request = request,
                        query = query,
                        querySnapshot = reviewStore.state.value.queries[queryKey],
                    )
                }
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = null,
            )

    /** Binds a section to its exact canonical query before its view is activated. */
    internal fun bindSectionState(mediaId: Long, type: MediaType?): ReviewSectionState {
        val queryKey = queryKey(mediaId, type)
        val storeState = reviewStore.state.value
        val query = storeState.projectQuery(queryKey)
        val snapshot = storeState.queries[queryKey]
        screenState.update { current ->
            if (current.queryKey == queryKey) {
                val storeToken = snapshot?.token ?: current.requestToken
                if (!current.isLoading && current.errorMessage == null && storeToken > current.requestToken) {
                    current.copy(
                        requestToken = storeToken,
                        lastRequestedPage = queryPage(query),
                        lastPageAddedReviewCount = snapshot?.lastPageAddedReviewCount ?: 0,
                    )
                } else {
                    current
                }
            } else {
                val requestId = current.requestId + 1L
                ScreenState(
                    queryKey = queryKey,
                    requestToken = snapshot?.token ?: 0L,
                    requestId = requestId,
                    lastRequestedPage = queryPage(query),
                    lastCompletedRequestId = requestId,
                    lastPageAddedReviewCount = snapshot?.lastPageAddedReviewCount ?: 0,
                )
            }
        }
        val current = screenState.value
        return checkNotNull(sectionState(queryKey, current, query, snapshot))
    }

    /** Returns the current state only when [mediaId] and [type] match the active request query. */
    internal fun currentSectionState(mediaId: Long, type: MediaType?): ReviewSectionState? {
        val queryKey = queryKey(mediaId, type)
        val current = screenState.value
        if (current.queryKey != queryKey) return null
        val storeState = reviewStore.state.value
        val query = storeState.projectQuery(queryKey)
        val snapshot = storeState.queries[queryKey]
        return sectionState(queryKey, current, query, snapshot)
    }

    private fun sectionState(
        queryKey: ReviewQueryKey,
        request: ScreenState,
        query: ReviewQueryResult,
        querySnapshot: ReviewQuerySnapshot?,
    ): ReviewSectionState? {
        if (request.queryKey != queryKey) return null
        val pageInfo = query.pageInfo?.toPageInfo()
        val queryToken = querySnapshot?.token ?: request.requestToken
        val storeHasNewerPage = !request.isLoading &&
            request.errorMessage == null &&
            queryToken > request.requestToken
        val currentPage = if (storeHasNewerPage) queryPage(query) else request.lastRequestedPage
        val lastPageAddedReviewCount = if (storeHasNewerPage) {
            querySnapshot?.lastPageAddedReviewCount ?: 0
        } else {
            request.lastPageAddedReviewCount
        }
        val content = PageContainer<ReviewRecord>().apply {
            pageInfo?.let { this.pageInfo = it }
            pageData = query.reviews
        }
        return ReviewSectionState(
            query = queryKey,
            requestToken = maxOf(request.requestToken, queryToken),
            requestId = request.requestId,
            lastCompletedRequestId = request.lastCompletedRequestId,
            content = content,
            pageInfo = pageInfo,
            currentPage = currentPage.coerceAtLeast(1),
            hasLoaded = query.loadedPages.isNotEmpty(),
            isLoading = request.isLoading,
            errorMessage = request.errorMessage,
            isStale = query.stale,
            lastPageAddedReviewCount = lastPageAddedReviewCount,
            canRequestNextPage = !request.isLoading &&
                request.errorMessage == null &&
                pageInfo?.hasNextPage() == true &&
                lastPageAddedReviewCount > 0,
        )
    }

    private fun queryKey(mediaId: Long, type: MediaType?) = ReviewQueryKey(
        mediaId = mediaId,
        mediaType = type,
        sort = null,
    )

    private fun queryPage(query: ReviewQueryResult): Int = query.pageInfo?.currentPage ?: query.loadedPages.maxOrNull() ?: 1

    /**
     * Loads reviews for a given media entry. Repeatable for pagination; no loadedOnce guard.
     */
    fun load(mediaId: Long, type: MediaType?, page: Int) {
        val queryKey = queryKey(mediaId, type)
        val currentState = screenState.value
        val storeState = reviewStore.state.value
        val storedToken = storeState.queries[queryKey]?.token
        val token = if (page > 1 && currentState.queryKey == queryKey) {
            maxOf(currentState.requestToken, storedToken ?: currentState.requestToken)
        } else {
            requestSequence.next()
        }
        val requestStartReviewIds = storeState.queries[queryKey]?.orderedReviewIds?.toSet().orEmpty()
        screenState.update {
            it.copy(
                queryKey = queryKey,
                requestToken = token,
                requestId = it.requestId + 1L,
                lastRequestedPage = page,
                isLoading = true,
                errorMessage = null,
                lastPageAddedReviewCount = 0,
            )
        }
        val requestId = screenState.value.requestId

        viewModelScope.launch {
            runCatching {
                browseRepository.getReviewBrowse(
                    mediaId = mediaId,
                    page = page,
                    perPage = KeyUtil.PAGING_LIMIT,
                    type = type,
                    asHtml = false,
                    queryKey = queryKey,
                    readToken = token,
                ).getOrThrow()
            }.onSuccess {
                val current = screenState.value
                if (
                    current.queryKey != queryKey ||
                    current.requestToken != token ||
                    current.requestId != requestId
                ) {
                    return@onSuccess
                }
                val queryIds = reviewStore.state.value.queries[queryKey]?.orderedReviewIds.orEmpty()
                val addedReviewCount = if (page <= 1) {
                    queryIds.size
                } else {
                    queryIds.count { reviewId -> reviewId !in requestStartReviewIds }
                }
                screenState.update { active ->
                    if (
                        active.queryKey != queryKey ||
                        active.requestToken != token ||
                        active.requestId != requestId
                    ) {
                        active
                    } else {
                        active.copy(
                            isLoading = false,
                            errorMessage = null,
                            lastCompletedRequestId = requestId,
                            lastPageAddedReviewCount = addedReviewCount,
                        )
                    }
                }
            }.onFailure { throwable ->
                val current = screenState.value
                if (
                    current.queryKey != queryKey ||
                    current.requestToken != token ||
                    current.requestId != requestId
                ) {
                    return@onFailure
                }
                Timber.e(throwable, "ReviewViewModel load failed")
                screenState.update { active ->
                    if (
                        active.queryKey != queryKey ||
                        active.requestToken != token ||
                        active.requestId != requestId
                    ) {
                        active
                    } else {
                        active.copy(
                            isLoading = false,
                            errorMessage = throwable.message ?: "Failed to load reviews",
                            lastPageAddedReviewCount = 0,
                        )
                    }
                }
            }
        }
    }

    internal fun voteReview(
        review: ReviewRecord,
        target: ReviewRating,
        isAuthenticated: Boolean,
    ): ReviewVoteActionResult {
        if (!isAuthenticated) return ReviewVoteActionResult.LOGIN_REQUIRED
        val ticket = reviewVoteStateOwner.beginVote(review, target) ?: return ReviewVoteActionResult.BUSY
        dispatchRateReview(ticket.reviewId, ticket.rating, ticket)
        return ReviewVoteActionResult.SUBMITTED
    }

    private fun dispatchRateReview(
        reviewId: Long,
        rating: ReviewRating,
        ticket: ReviewVoteTicket,
    ) {
        viewModelScope.launch {
            val outcome = ReviewRateOutcome(
                reviewId = reviewId,
                result = rateReviewInteractor(reviewId, rating),
            )
            reviewVoteStateOwner.complete(ticket)
            _rateReviewEvents.send(outcome)
        }
    }

    override fun onCleared() {
        _rateReviewEvents.close()
        super.onCleared()
    }
}
