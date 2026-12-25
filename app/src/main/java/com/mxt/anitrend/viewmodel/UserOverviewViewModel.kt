package com.mxt.anitrend.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mxt.anitrend.data.store.user.UserStore
import com.mxt.anitrend.domain.model.ToggleUserFollowCommand
import com.mxt.anitrend.domain.user.interactor.ToggleUserFollowInteractor
import com.mxt.anitrend.model.entity.anilist.User
import com.mxt.anitrend.model.entity.base.UserBase
import com.mxt.anitrend.repository.UserRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import timber.log.Timber

class UserOverviewViewModel(
    private val userRepository: UserRepository,
    private val toggleUserFollowInteractor: ToggleUserFollowInteractor,
    private val userStore: UserStore,
) : ViewModel() {

    sealed interface UiState {
        data object Loading : UiState
        data class Success(val user: User) : UiState
        data class Error(val message: String) : UiState
    }

    sealed interface CountState {
        data object Loading : CountState
        data object Failed : CountState
        data class Loaded(val total: Int) : CountState
    }

    data class OptionalStats(
        val following: CountState = CountState.Loading,
        val followers: CountState = CountState.Loading,
        val favourites: CountState = CountState.Loading,
    )

    private val _state = MutableStateFlow<UiState>(UiState.Loading)
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _optionalStats = MutableStateFlow(OptionalStats())
    val optionalStats: StateFlow<OptionalStats> = _optionalStats.asStateFlow()

    private val _isFollowing = MutableStateFlow<Boolean?>(null)

    /**
     * Committed follow state of the displayed profile, derived from the canonical
     * [UserStore]. Null means no committed record exists yet, so the server-loaded
     * follow value from the overview response stays the fallback.
     */
    val isFollowing: StateFlow<Boolean?> = _isFollowing.asStateFlow()

    private val _followPending = MutableStateFlow(false)
    val followPending: StateFlow<Boolean> = _followPending.asStateFlow()

    /** Snapshot of the authenticated user used to gate the profile follow action. */
    val currentUserSnapshot: UserBase?
        get() = userRepository.cachedCurrentUser

    private var loadedOnce = false
    private var displayedUserId: Long = 0L
    private var followObservationJob: Job? = null
    private var statsUserId: Long = 0L

    /**
     * Loads the user overview by AniList ID or username. After the first successful load,
     * subsequent calls are ignored until a new ViewModel instance is created.
     * Failed loads remain retryable.
     */
    fun load(userId: Long = 0, userName: String = "") {
        if (loadedOnce) return
        viewModelScope.launch {
            _state.value = UiState.Loading
            runCatching {
                userRepository.getUserOverview(
                    id = if (userId > 0) userId else null,
                    userName = if (userName.isNotBlank()) userName else null,
                    asHtml = false,
                ).getOrThrow()
            }.onSuccess { user ->
                _state.value = UiState.Success(user)
                loadedOnce = true
                observeCommittedFollowState(user.id)
                loadOptionalStats(user.id)
            }.onFailure { throwable ->
                Timber.e(throwable, "UserOverviewViewModel load failed")
                _state.value = UiState.Error(
                    throwable.message ?: "Failed to load user overview",
                )
            }
        }
    }

    private fun observeCommittedFollowState(userId: Long) {
        if (userId <= 0L) return
        displayedUserId = userId
        _isFollowing.value = null
        followObservationJob?.cancel()
        followObservationJob = viewModelScope.launch {
            userStore.observeUser(userId)
                .filterNotNull()
                .collect { record ->
                    if (record.id == userId && userId == displayedUserId) {
                        _isFollowing.value = record.isFollowing
                    }
                }
        }
    }

    private fun loadOptionalStats(userId: Long) {
        if (userId <= 0L || statsUserId == userId) return
        statsUserId = userId
        _optionalStats.value = OptionalStats()
        loadFollowingCount(userId)
        loadFollowersCount(userId)
        loadFavouritesCount(userId)
    }

    fun retryFollowingCount() {
        if (statsUserId > 0L && _optionalStats.value.following == CountState.Failed) {
            loadFollowingCount(statsUserId)
        }
    }

    fun retryFollowersCount() {
        if (statsUserId > 0L && _optionalStats.value.followers == CountState.Failed) {
            loadFollowersCount(statsUserId)
        }
    }

    fun retryFavouritesCount() {
        if (statsUserId > 0L && _optionalStats.value.favourites == CountState.Failed) {
            loadFavouritesCount(statsUserId)
        }
    }

    private fun loadFollowingCount(userId: Long) {
        _optionalStats.value = _optionalStats.value.copy(following = CountState.Loading)
        viewModelScope.launch {
            val nextState = runCatching {
                userRepository.getFollowing(id = userId, perPage = 1).getOrThrow()
                    .pageInfo?.total ?: 0
            }.fold(
                onSuccess = { CountState.Loaded(it) },
                onFailure = {
                    Timber.w(it, "Failed to load following count for user %d", userId)
                    CountState.Failed
                },
            )
            if (userId == statsUserId) {
                _optionalStats.value = _optionalStats.value.copy(following = nextState)
            }
        }
    }

    private fun loadFollowersCount(userId: Long) {
        _optionalStats.value = _optionalStats.value.copy(followers = CountState.Loading)
        viewModelScope.launch {
            val nextState = runCatching {
                userRepository.getFollowers(id = userId, perPage = 1).getOrThrow()
                    .pageInfo?.total ?: 0
            }.fold(
                onSuccess = { CountState.Loaded(it) },
                onFailure = {
                    Timber.w(it, "Failed to load followers count for user %d", userId)
                    CountState.Failed
                },
            )
            if (userId == statsUserId) {
                _optionalStats.value = _optionalStats.value.copy(followers = nextState)
            }
        }
    }

    private fun loadFavouritesCount(userId: Long) {
        _optionalStats.value = _optionalStats.value.copy(favourites = CountState.Loading)
        viewModelScope.launch {
            val nextState = runCatching {
                userRepository.getFavouritesCount(id = userId, perPage = 1).getOrThrow().connection.let { connection ->
                    listOfNotNull(
                        connection.anime?.pageInfo?.total,
                        connection.manga?.pageInfo?.total,
                        connection.characters?.pageInfo?.total,
                        connection.staff?.pageInfo?.total,
                        connection.studios?.pageInfo?.total,
                    ).sum()
                }
            }.fold(
                onSuccess = { CountState.Loaded(it) },
                onFailure = {
                    Timber.w(it, "Failed to load favourites count for user %d", userId)
                    CountState.Failed
                },
            )
            if (userId == statsUserId) {
                _optionalStats.value = _optionalStats.value.copy(favourites = nextState)
            }
        }
    }

    /**
     * Fire-and-forget follow toggle for the displayed profile. IDs that do not match the
     * currently displayed profile are ignored; the authoritative committed state is
     * delivered back through [isFollowing].
     */
    fun toggleFollow(userId: Long) {
        if (userId <= 0L || userId != displayedUserId || _followPending.value) return
        _followPending.value = true
        viewModelScope.launch {
            try {
                toggleUserFollowInteractor(ToggleUserFollowCommand(userId = userId))
            } finally {
                _followPending.value = false
            }
        }
    }
}
