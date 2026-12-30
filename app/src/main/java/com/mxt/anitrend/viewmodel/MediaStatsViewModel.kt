package com.mxt.anitrend.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.model.entity.anilist.Media
import com.mxt.anitrend.repository.MediaRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import timber.log.Timber

class MediaStatsViewModel(
    private val mediaRepository: MediaRepository,
) : ViewModel() {

    sealed interface UiState {
        data object Loading : UiState
        data class Success(val media: Media) : UiState
        data class Error(val message: String) : UiState
    }

    private val _state = MutableStateFlow<UiState>(UiState.Loading)
    val state: StateFlow<UiState> = _state.asStateFlow()

    private data class Request(val mediaId: Long, val type: MediaType?, val isAdult: Boolean?)
    private var loadedRequest: Request? = null
    private var generation = 0L
    private var loadJob: Job? = null

    /** Reuses only a successful result for the same media and effective adult filter. */
    fun load(mediaId: Long, type: MediaType?, isAdult: Boolean?) {
        val request = Request(mediaId, type, isAdult)
        if (request == loadedRequest) return
        loadedRequest = null
        val requestGeneration = ++generation
        loadJob?.cancel()
        _state.value = UiState.Loading
        loadJob = viewModelScope.launch {
            runCatching {
                mediaRepository.getMediaStats(
                    id = mediaId,
                    type = type,
                    isAdult = isAdult,
                ).getOrThrow()
            }.onSuccess { media ->
                if (requestGeneration != generation) return@onSuccess
                _state.value = UiState.Success(media)
                loadedRequest = request
            }.onFailure { throwable ->
                if (requestGeneration != generation) return@onFailure
                Timber.e(throwable, "MediaStatsViewModel load failed")
                _state.value = UiState.Error(
                    throwable.message ?: "Failed to load media stats",
                )
            }
        }
    }
}
