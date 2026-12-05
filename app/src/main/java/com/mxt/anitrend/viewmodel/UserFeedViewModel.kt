package com.mxt.anitrend.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mxt.anitrend.data.store.feed.FeedQueryKey
import com.mxt.anitrend.data.store.feed.FeedScope
import com.mxt.anitrend.data.store.feed.FeedStore
import com.mxt.anitrend.data.store.mutation.MutationRegistry
import com.mxt.anitrend.data.store.mutation.OperationKey
import com.mxt.anitrend.data.store.mutation.OperationStatus
import com.mxt.anitrend.data.store.mutation.RequestSequence
import com.mxt.anitrend.domain.feed.interactor.DeleteFeedInteractor
import com.mxt.anitrend.domain.like.interactor.ToggleLikeInteractor
import com.mxt.anitrend.domain.model.DeleteFeedCommand
import com.mxt.anitrend.domain.model.FeedItemUiModel
import com.mxt.anitrend.domain.model.PageInfoRecord
import com.mxt.anitrend.domain.model.ToggleLikeCommand
import com.mxt.anitrend.domain.model.toFeedItemUiModel
import com.mxt.anitrend.graphql.generated.ActivityType
import com.mxt.anitrend.graphql.generated.LikeableType
import com.mxt.anitrend.repository.FeedRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber

class UserFeedViewModel(
    private val feedRepository: FeedRepository,
    private val feedStore: FeedStore,
    private val mutationRegistry: MutationRegistry,
    private val toggleLikeInteractor: ToggleLikeInteractor,
    private val deleteFeedInteractor: DeleteFeedInteractor,
    private val requestSequence: RequestSequence,
) : ViewModel() {

    data class FeedRequestIdentity(
        val queryKey: FeedQueryKey,
        val requestToken: Long,
        val generation: Long,
        val page: Int,
    )

    sealed interface UiState {
        val identity: FeedRequestIdentity?

        data class Loading(override val identity: FeedRequestIdentity?) : UiState

        data class Success(
            override val identity: FeedRequestIdentity,
            val items: List<FeedItemUiModel>,
            val pageInfo: PageInfoRecord?,
            val loadedPages: Set<Int>,
            val replaceExisting: Boolean,
            val isLoading: Boolean,
            val requestedPage: Int,
        ) : UiState

        data class Error(
            val message: String,
            override val identity: FeedRequestIdentity,
        ) : UiState
    }

    private data class ScreenState(
        val identity: FeedRequestIdentity? = null,
        val currentUserId: Long? = null,
        val isLoading: Boolean = false,
        val errorMessage: String? = null,
    )

    private val screenState = MutableStateFlow(ScreenState())

    val state: StateFlow<UiState> =
        screenState
            .flatMapLatest { screen ->
                val identity = screen.identity ?: return@flatMapLatest flowOf(UiState.Loading(null))

                combine(
                    feedStore.observeQuery(identity.queryKey),
                    mutationRegistry.state,
                    flowOf(screen),
                ) { query, operations, currentScreen ->
                    val currentIdentity = checkNotNull(currentScreen.identity)
                    when {
                        currentScreen.errorMessage != null -> {
                            UiState.Error(currentScreen.errorMessage, currentIdentity)
                        }
                        currentScreen.isLoading && query.feeds.isEmpty() -> {
                            UiState.Loading(currentIdentity)
                        }
                        else -> {
                            UiState.Success(
                                identity = currentIdentity,
                                items = query.feeds.map { feed ->
                                    feed.toFeedItemUiModel(
                                        isLikePending = operations[OperationKey.feedLike(feed.id)].isRunning(),
                                        isDeletePending = operations[OperationKey.feedDelete(feed.id)].isRunning(),
                                        currentUserId = currentScreen.currentUserId,
                                    )
                                },
                                pageInfo = query.pageInfo,
                                loadedPages = query.loadedPages,
                                replaceExisting = currentIdentity.page <= 1,
                                isLoading = currentScreen.isLoading,
                                requestedPage = currentIdentity.page,
                            )
                        }
                    }
                }
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = UiState.Loading(null),
            )

    fun load(
        userId: Int?,
        page: Int,
        pageLimit: Int,
        isFollowing: Boolean?,
        type: ActivityType?,
        isMixed: Boolean?,
        currentUserId: Long? = null,
        onRequestStarted: (FeedRequestIdentity) -> Unit = {},
    ): FeedRequestIdentity? {
        if (userId == null || userId <= 0) {
            return null
        }

        val queryKey = FeedQueryKey(
            scope = FeedScope.USER,
            userId = userId.toLong(),
            mediaId = null,
            activityType = type,
            isFollowing = isFollowing,
            isMixed = isMixed,
        )
        val generation = requestSequence.next()
        val previousIdentity = screenState.value.identity
        val token = if (page > 1 && previousIdentity?.queryKey == queryKey) {
            previousIdentity.requestToken
        } else {
            generation
        }
        val identity = FeedRequestIdentity(
            queryKey = queryKey,
            requestToken = token,
            generation = generation,
            page = page,
        )
        // Install the section's request gate before this identity reaches collectors.
        onRequestStarted(identity)
        screenState.update {
            it.copy(
                identity = identity,
                currentUserId = currentUserId,
                isLoading = true,
                errorMessage = null,
            )
        }

        viewModelScope.launch {
            feedRepository.getFeedList(
                userId = userId.toLong(),
                page = page,
                perPage = pageLimit,
                isFollowing = isFollowing,
                type = type,
                isMixed = isMixed,
                queryKey = queryKey,
                readToken = token,
            ).onSuccess {
                screenState.update { current ->
                    if (current.identity == identity) {
                        current.copy(
                            isLoading = false,
                            errorMessage = null,
                        )
                    } else {
                        current
                    }
                }
            }.onFailure { throwable ->
                if (screenState.value.identity != identity) {
                    return@onFailure
                }
                Timber.e(throwable, "UserFeedViewModel load failed")
                screenState.update { current ->
                    if (current.identity == identity) {
                        current.copy(
                            isLoading = false,
                            errorMessage = throwable.message ?: "Failed to load user feed",
                        )
                    } else {
                        current
                    }
                }
            }
        }
        return identity
    }

    fun toggleLike(feedId: Long) {
        if (mutationRegistry.state.value[OperationKey.feedLike(feedId)].isRunning()) {
            return
        }
        viewModelScope.launch {
            toggleLikeInteractor(
                ToggleLikeCommand(
                    id = feedId,
                    likeableType = LikeableType.ACTIVITY,
                ),
            )
        }
    }

    fun deleteFeed(feedId: Long) {
        if (mutationRegistry.state.value[OperationKey.feedDelete(feedId)].isRunning()) {
            return
        }
        viewModelScope.launch {
            deleteFeedInteractor(DeleteFeedCommand(feedId = feedId))
        }
    }

    private fun OperationStatus?.isRunning(): Boolean = this is OperationStatus.Running
}
