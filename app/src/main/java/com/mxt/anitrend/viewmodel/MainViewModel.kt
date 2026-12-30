package com.mxt.anitrend.viewmodel

import android.content.SharedPreferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mxt.anitrend.model.entity.anilist.User
import com.mxt.anitrend.repository.UserRepository
import com.mxt.anitrend.util.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import timber.log.Timber

/** Immutable snapshot of the preferences that affect runtime Compose roots. */
data class UiPreferences(
    val theme: String,
    val language: String?,
    val listViewStyle: Int,
    val displayAdultContent: Boolean,
)

/**
 * Owns the current-user fetch for the main navigation shell and publishes
 * live preferences for runtime Compose roots without coupling preference
 * changes to user loading.
 */
class MainViewModel(
    private val userRepository: UserRepository,
    private val settings: Settings,
) : ViewModel() {

    sealed interface UiState {
        data object Loading : UiState
        data class Success(val user: User) : UiState
        data class Error(val message: String) : UiState
    }

    private val _state = MutableStateFlow<UiState>(UiState.Loading)
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _uiPreferences = MutableStateFlow(settings.readUiPreferences())
    val uiPreferences: StateFlow<UiPreferences> = _uiPreferences.asStateFlow()

    private val uiPreferencesListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        _uiPreferences.value = settings.readUiPreferences()
    }

    init {
        settings.registerOnSharedPreferenceChangeListener(uiPreferencesListener)
    }

    /**
     * Fetches the currently authenticated user. Does not throttle -- the
     * caller (MainActivity) is expected to apply its own 5-minute throttle
     * via [com.mxt.anitrend.presenter.base.BasePresenter.updateUserLastSyncTimeStampIf].
     */
    fun loadCurrentUser() {
        viewModelScope.launch {
            _state.value = UiState.Loading
            runCatching {
                userRepository.getCurrentUser(asHtml = false).getOrThrow()
            }.onSuccess { user ->
                _state.value = UiState.Success(user)
            }.onFailure { throwable ->
                Timber.e(throwable, "MainViewModel current user fetch failed")
                _state.value = UiState.Error(
                    throwable.message ?: "Failed to load current user",
                )
            }
        }
    }

    fun currentUser() = userRepository.cachedCurrentUser

    override fun onCleared() {
        settings.unregisterOnSharedPreferenceChangeListener(uiPreferencesListener)
        super.onCleared()
    }
}

private fun Settings.readUiPreferences() = UiPreferences(
    theme = theme,
    language = userLanguage,
    listViewStyle = mediaListStyle,
    displayAdultContent = displayAdultContent,
)
