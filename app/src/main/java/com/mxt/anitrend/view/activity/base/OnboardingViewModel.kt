package com.mxt.anitrend.view.activity.base

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.mxt.anitrend.R
import com.mxt.anitrend.repository.UserRepository
import com.mxt.anitrend.util.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class OnboardingViewModel(
    private val settings: Settings,
    private val savedStateHandle: SavedStateHandle,
    private val userRepository: UserRepository,
) : ViewModel() {
    enum class OnboardingPage(
        @StringRes val titleRes: Int,
        @StringRes val descriptionRes: Int,
        @StringRes val illustrationDescriptionRes: Int,
    ) {
        DISCOVER(R.string.title_onboarding_discover, R.string.message_onboarding_discover, R.string.description_onboarding_discover),
        TRACK(R.string.title_onboarding_track, R.string.message_onboarding_track, R.string.description_onboarding_track),
        SOCIAL(R.string.title_onboarding_social, R.string.message_onboarding_social, R.string.description_onboarding_social),
        START(R.string.title_onboarding_start, R.string.message_onboarding_start, R.string.description_onboarding_start),
    }

    data class UiState(
        val page: OnboardingPage,
        val connecting: Boolean,
        val authenticated: Boolean,
        val completed: Boolean,
    )

    val pages: List<OnboardingPage> = OnboardingPage.entries
    private val _state = MutableStateFlow(
        UiState(
            page = OnboardingPage.entries.firstOrNull { it.name == savedStateHandle.get<String>(PAGE_KEY) } ?: OnboardingPage.DISCOVER,
            connecting = savedStateHandle[CONNECTING_KEY] ?: false,
            authenticated = settings.isAuthenticated && userRepository.cachedCurrentUser != null,
            completed = savedStateHandle[COMPLETED_KEY] ?: false,
        ),
    )
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var navigationConsumed = false

    fun onPageChanged(page: OnboardingPage) {
        if (!_state.value.completed) updateState(_state.value.copy(page = page))
    }

    fun beginConnection(): Boolean {
        if (_state.value.connecting || _state.value.completed) return false
        updateState(_state.value.copy(connecting = true))
        return true
    }

    fun onConnectionResult(success: Boolean) {
        val authenticated = settings.isAuthenticated && userRepository.cachedCurrentUser != null
        updateState(_state.value.copy(connecting = false, authenticated = authenticated))
        if (success && authenticated) complete()
    }

    /** Returning from a canceled external flow keeps the first-run flag and page intact. */
    fun onResume() {
        updateState(
            _state.value.copy(
                connecting = false,
                authenticated = settings.isAuthenticated && userRepository.cachedCurrentUser != null,
            ),
        )
    }

    fun continueAsGuest() {
        if (_state.value.page == OnboardingPage.START) complete()
    }

    fun continueAuthenticated() {
        if (_state.value.page == OnboardingPage.START && settings.isAuthenticated && userRepository.cachedCurrentUser != null) {
            complete()
        }
    }

    fun consumeNavigation(): Boolean {
        if (!_state.value.completed || navigationConsumed) return false
        navigationConsumed = true
        return true
    }

    private fun complete() {
        if (_state.value.completed || _state.value.page != OnboardingPage.START) return
        settings.isFreshInstall = false
        updateState(_state.value.copy(connecting = false, completed = true))
    }

    private fun updateState(state: UiState) {
        _state.value = state
        savedStateHandle[PAGE_KEY] = state.page.name
        savedStateHandle[CONNECTING_KEY] = state.connecting
        savedStateHandle[COMPLETED_KEY] = state.completed
    }

    private companion object {
        const val PAGE_KEY = "onboarding.page"
        const val CONNECTING_KEY = "onboarding.connecting"
        const val COMPLETED_KEY = "onboarding.completed"
    }
}
