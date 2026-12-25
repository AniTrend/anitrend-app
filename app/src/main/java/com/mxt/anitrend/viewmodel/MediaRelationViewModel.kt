package com.mxt.anitrend.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.model.entity.anilist.edge.MediaEdge
import com.mxt.anitrend.model.entity.container.body.ConnectionContainer
import com.mxt.anitrend.model.entity.container.body.EdgeContainer
import com.mxt.anitrend.repository.MediaRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import timber.log.Timber

class MediaRelationViewModel(
    private val mediaRepository: MediaRepository,
) : ViewModel() {

    data class Query(val mediaId: Long, val type: MediaType?, val isAdult: Boolean?)

    sealed interface UiState {
        val query: Query?
        val requestId: Long

        data class Loading(
            override val query: Query?,
            override val requestId: Long,
        ) : UiState

        data class Success(
            val content: ConnectionContainer<EdgeContainer<MediaEdge>>,
            override val query: Query,
            override val requestId: Long,
        ) : UiState

        data class Error(
            val message: String,
            override val query: Query,
            override val requestId: Long,
        ) : UiState
    }

    private val _state =
        MutableStateFlow<UiState>(
            UiState.Loading(query = null, requestId = 0L),
        )
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var activeQuery: Query? = null
    private var lastSuccessfulState: UiState.Success? = null
    private var requestGeneration = 0L
    private var requestId = 0L
    private var requestInFlight = false
    private var loadJob: Job? = null

    internal fun currentSectionState(
        query: Query,
    ): DetailSectionState<ConnectionContainer<EdgeContainer<MediaEdge>>, Query>? {
        if (query != activeQuery) return null
        val currentState = _state.value
        val pageInfo =
            lastSuccessfulState?.content?.connection?.let {
                if (it.hasPageInfo()) it.pageInfo else null
            }
        return DetailSectionState(
            query = query,
            requestId = currentState.requestId,
            content = lastSuccessfulState?.content,
            pageInfo = pageInfo,
            currentPage = 1,
            hasLoaded = lastSuccessfulState != null,
            isLoading = requestInFlight,
            errorMessage = (currentState as? UiState.Error)?.message,
            canRequestNextPage = false,
            emissionIdentity = currentState,
        )
    }

    /** Drops an old effective query without fetching a section the user has not selected. */
    fun invalidate() {
        requestGeneration++
        requestId++
        activeQuery = null
        requestInFlight = false
        loadJob?.cancel()
        lastSuccessfulState = null
        _state.value = UiState.Loading(query = null, requestId = requestId)
    }

    /** Media relations are one complete, non-paginated response. */
    fun load(query: Query) {
        val sameQuery = query == activeQuery
        if (sameQuery && requestInFlight) return
        requestGeneration++
        activeQuery = query
        if (!sameQuery) lastSuccessfulState = null
        val issuedGeneration = requestGeneration
        val issuedRequestId = ++requestId
        requestInFlight = true
        loadJob?.cancel()
        _state.value = UiState.Loading(query, issuedRequestId)
        loadJob =
            viewModelScope.launch {
                val result =
                    runCatching {
                        mediaRepository.getMediaRelations(
                            id = query.mediaId,
                            type = query.type,
                            isAdult = query.isAdult,
                        ).getOrThrow()
                    }
                if (
                    issuedGeneration != requestGeneration ||
                    issuedRequestId != requestId ||
                    query != activeQuery
                ) {
                    return@launch
                }
                result.fold(
                    onSuccess = { content ->
                        val success = UiState.Success(content, query, issuedRequestId)
                        requestInFlight = false
                        lastSuccessfulState = success
                        _state.value = success
                    },
                    onFailure = { throwable ->
                        requestInFlight = false
                        Timber.e(throwable, "MediaRelationViewModel load failed")
                        _state.value =
                            UiState.Error(
                                message = throwable.message ?: "Failed to load relations",
                                query = query,
                                requestId = issuedRequestId,
                            )
                    },
                )
            }
    }
}
