package com.mxt.anitrend.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mxt.anitrend.data.store.mutation.MutationResult
import com.mxt.anitrend.domain.model.ToggleUserFollowCommand
import com.mxt.anitrend.domain.user.interactor.ToggleUserFollowInteractor
import com.mxt.anitrend.model.entity.base.UserBase
import com.mxt.anitrend.model.entity.container.body.PageContainer
import com.mxt.anitrend.repository.UserRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import timber.log.Timber

class UserListViewModel(
    private val userRepository: UserRepository,
    private val toggleUserFollowInteractor: ToggleUserFollowInteractor,
) : ViewModel() {

    enum class ListType {
        FOLLOWERS,
        FOLLOWING,
    }

    data class Query(
        val userId: Long,
        val listType: ListType,
        val perPage: Int,
    )

    data class RequestIdentity(
        val query: Query,
        val page: Int,
        val requestId: Long,
    )

    sealed interface UiState {
        data object Idle : UiState
        data class Loading(val request: RequestIdentity) : UiState
        data class Success(val request: RequestIdentity, val container: PageContainer<UserBase>) : UiState
        data class Error(val request: RequestIdentity, val message: String) : UiState
    }

    private val requestLock = Any()
    private var nextRequestId = 0L
    private var activeRequest: RequestIdentity? = null
    private var activeRequestJob: Job? = null

    private val _state = MutableStateFlow<UiState>(UiState.Idle)
    val state: StateFlow<UiState> = _state.asStateFlow()
    private val _pendingFollowIds = MutableStateFlow<Set<Long>>(emptySet())
    val pendingFollowIds: StateFlow<Set<Long>> = _pendingFollowIds.asStateFlow()
    private val followPendingLock = Any()

    fun toggleFollow(userId: Long): Deferred<MutationResult>? {
        synchronized(followPendingLock) {
            if (userId in _pendingFollowIds.value) return null
            _pendingFollowIds.value = _pendingFollowIds.value + userId
        }
        return viewModelScope.async {
            try {
                toggleUserFollowInteractor(ToggleUserFollowCommand(userId = userId))
            } finally {
                synchronized(followPendingLock) {
                    _pendingFollowIds.value = _pendingFollowIds.value - userId
                }
            }
        }
    }

    /**
     * Loads one page and publishes it only while its complete query/page identity remains
     * active. The callback lets a UI owner bind that identity before Loading is emitted.
     */
    fun load(
        query: Query,
        page: Int,
        onRequestStarted: (RequestIdentity) -> Unit = {},
    ): RequestIdentity = synchronized(requestLock) {
        val current = activeRequest
        val currentState = _state.value as? UiState.Loading
        if (
            current != null &&
            current.query == query &&
            current.page == page &&
            currentState?.request == current &&
            activeRequestJob?.isActive == true
        ) {
            onRequestStarted(current)
            return@synchronized current
        }

        val request = RequestIdentity(
            query = query,
            page = page,
            requestId = ++nextRequestId,
        )
        activeRequestJob?.cancel()
        activeRequest = request
        activeRequestJob = null
        onRequestStarted(request)
        _state.value = UiState.Loading(request)
        activeRequestJob = viewModelScope.launch {
            try {
                val container = when (query.listType) {
                    ListType.FOLLOWERS -> userRepository.getFollowers(
                        id = query.userId,
                        page = page,
                        perPage = query.perPage,
                    ).getOrThrow()
                    ListType.FOLLOWING -> userRepository.getFollowing(
                        id = query.userId,
                        page = page,
                        perPage = query.perPage,
                    ).getOrThrow()
                }
                synchronized(requestLock) {
                    if (activeRequest == request) {
                        _state.value = UiState.Success(request, container)
                    }
                }
            } catch (cancellationException: CancellationException) {
                throw cancellationException
            } catch (throwable: Throwable) {
                synchronized(requestLock) {
                    if (activeRequest == request) {
                        when (query.listType) {
                            ListType.FOLLOWERS -> Timber.e(throwable, "UserListViewModel followers failed")
                            ListType.FOLLOWING -> Timber.e(throwable, "UserListViewModel following failed")
                        }
                        _state.value = UiState.Error(
                            request = request,
                            message = throwable.message ?: when (query.listType) {
                                ListType.FOLLOWERS -> "Failed to load followers"
                                ListType.FOLLOWING -> "Failed to load following"
                            },
                        )
                    }
                }
            } finally {
                synchronized(requestLock) {
                    if (activeRequest == request) {
                        activeRequestJob = null
                    }
                }
            }
        }
        request
    }
}
