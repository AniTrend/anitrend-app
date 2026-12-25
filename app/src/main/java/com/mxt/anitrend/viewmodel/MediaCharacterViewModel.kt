package com.mxt.anitrend.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.model.entity.anilist.edge.CharacterEdge
import com.mxt.anitrend.model.entity.container.attribute.PageInfo
import com.mxt.anitrend.model.entity.container.body.ConnectionContainer
import com.mxt.anitrend.model.entity.container.body.EdgeContainer
import com.mxt.anitrend.repository.MediaRepository
import com.mxt.anitrend.util.KeyUtil
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import timber.log.Timber

class MediaCharacterViewModel(
    private val mediaRepository: MediaRepository,
) : ViewModel() {

    data class Query(val mediaId: Long, val type: MediaType?, val isAdult: Boolean?)

    sealed interface UiState {
        val query: Query?
        val page: Int
        val requestId: Long

        data class Loading(
            override val query: Query?,
            override val page: Int,
            override val requestId: Long,
        ) : UiState

        data class Success(
            val content: ConnectionContainer<EdgeContainer<CharacterEdge>>,
            override val query: Query,
            override val page: Int,
            override val requestId: Long,
            val isEmpty: Boolean,
        ) : UiState

        data class Error(
            val message: String,
            override val query: Query,
            override val page: Int,
            override val requestId: Long,
        ) : UiState
    }

    private data class CharacterRoleIdentity(val role: String, val characterId: Long)

    private val _state =
        MutableStateFlow<UiState>(
            UiState.Loading(query = null, page = 1, requestId = 0L),
        )
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val acceptedEdges = linkedMapOf<CharacterRoleIdentity, CharacterEdge>()
    private var activeQuery: Query? = null
    private var lastSuccessfulState: UiState.Success? = null
    private var lastPageInfo: PageInfo? = null
    private var lastPageAddedContentCount = 0
    private var lastAcceptedPage = 0
    private var pageInFlight: Int? = null
    private var failedPage: Int? = null
    private var generationEnded = false
    private var requestGeneration = 0L
    private var requestId = 0L
    private var loadJob: Job? = null

    internal fun currentSectionState(
        query: Query,
    ): DetailSectionState<ConnectionContainer<EdgeContainer<CharacterEdge>>, Query>? {
        if (query != activeQuery) return null
        val currentState = _state.value
        return DetailSectionState(
            query = query,
            requestId = currentState.requestId,
            content = lastSuccessfulState?.content,
            pageInfo = lastPageInfo,
            currentPage = pageInFlight ?: failedPage ?: lastAcceptedPage.takeIf { it > 0 } ?: 1,
            hasLoaded = lastSuccessfulState != null,
            isLoading = pageInFlight != null,
            errorMessage = (currentState as? UiState.Error)?.message,
            canRequestNextPage =
            pageInFlight == null &&
                failedPage == null &&
                lastAcceptedPage > 0 &&
                lastPageAddedContentCount > 0 &&
                !generationEnded &&
                lastPageInfo?.hasNextPage() == true,
            emissionIdentity = currentState,
        )
    }

    /** Drops an old effective query without fetching a section the user has not selected. */
    fun invalidate() {
        requestGeneration++
        requestId++
        activeQuery = null
        loadJob?.cancel()
        acceptedEdges.clear()
        lastSuccessfulState = null
        lastPageInfo = null
        lastPageAddedContentCount = 0
        lastAcceptedPage = 0
        pageInFlight = null
        failedPage = null
        generationEnded = false
        _state.value = UiState.Loading(query = null, page = 1, requestId = requestId)
    }

    fun load(query: Query, page: Int) {
        val sameQuery = query == activeQuery
        if (page == 1) {
            if (sameQuery && pageInFlight == 1) return
            requestGeneration++
            activeQuery = query
            if (!sameQuery) {
                lastSuccessfulState = null
                lastPageInfo = null
            }
            acceptedEdges.clear()
            lastPageAddedContentCount = 0
            lastAcceptedPage = 0
            failedPage = null
            generationEnded = false
        } else if (
            !sameQuery ||
            pageInFlight != null ||
            generationEnded ||
            page != lastAcceptedPage + 1
        ) {
            return
        }

        val issuedGeneration = requestGeneration
        val issuedRequestId = ++requestId
        pageInFlight = page
        failedPage = null
        loadJob?.cancel()
        _state.value = UiState.Loading(query, page, issuedRequestId)
        loadJob =
            viewModelScope.launch {
                val result =
                    runCatching {
                        mediaRepository.getMediaCharacters(
                            id = query.mediaId,
                            type = query.type,
                            isAdult = query.isAdult,
                            page = page,
                            perPage = KeyUtil.PAGING_LIMIT,
                        ).getOrThrow()
                    }
                if (
                    issuedGeneration != requestGeneration ||
                    issuedRequestId != requestId ||
                    query != activeQuery ||
                    page != pageInFlight
                ) {
                    return@launch
                }
                result.fold(
                    onSuccess = { response ->
                        val connection = response.connection
                        val pageInfo = connection?.let { if (it.hasPageInfo()) it.pageInfo else null }
                        val previousCount = acceptedEdges.size
                        connection?.edges.orEmpty().forEach { edge ->
                            acceptedEdges[CharacterRoleIdentity(edge.role.orEmpty(), edge.node.id)] = edge
                        }
                        val addedContentCount = acceptedEdges.size - previousCount
                        val isEmpty = connection == null || connection.isEmpty
                        val snapshot = edgeConnectionSnapshot(acceptedEdges.values.toList(), pageInfo)
                        val success =
                            UiState.Success(
                                content = snapshot,
                                query = query,
                                page = page,
                                requestId = issuedRequestId,
                                isEmpty = isEmpty,
                            )
                        pageInFlight = null
                        failedPage = null
                        lastAcceptedPage = page
                        lastPageInfo = pageInfo
                        lastPageAddedContentCount = addedContentCount
                        generationEnded = isEmpty || addedContentCount == 0 || pageInfo?.hasNextPage() == false
                        lastSuccessfulState = success
                        _state.value = success
                    },
                    onFailure = { throwable ->
                        pageInFlight = null
                        failedPage = page
                        Timber.e(throwable, "MediaCharacterViewModel load failed")
                        _state.value =
                            UiState.Error(
                                message = throwable.message ?: "Failed to load media characters",
                                query = query,
                                page = page,
                                requestId = issuedRequestId,
                            )
                    },
                )
            }
    }
}
