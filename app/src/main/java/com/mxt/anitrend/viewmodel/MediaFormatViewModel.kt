package com.mxt.anitrend.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.model.entity.container.attribute.PageInfo
import com.mxt.anitrend.model.entity.container.body.ConnectionContainer
import com.mxt.anitrend.model.entity.container.body.PageContainer
import com.mxt.anitrend.model.entity.group.RecyclerItem
import com.mxt.anitrend.repository.CharacterRepository
import com.mxt.anitrend.repository.StaffRepository
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.collection.GroupingUtil
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import timber.log.Timber

class MediaFormatViewModel(
    private val characterRepository: CharacterRepository,
    private val staffRepository: StaffRepository,
) : ViewModel() {

    sealed interface Owner {
        data class Character(val id: Long) : Owner
        data class Staff(val id: Long, val onList: Boolean?) : Owner
    }

    data class Query(
        val owner: Owner,
        val mediaType: MediaType?,
    )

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
            /** Complete renderable snapshot; consumers replace adapter contents on every emission. */
            val items: List<RecyclerItem>,
            val pageInfo: PageInfo?,
            val isEmpty: Boolean,
            override val query: Query,
            override val page: Int,
            override val requestId: Long,
        ) : UiState

        data class Error(
            val message: String,
            override val query: Query,
            override val page: Int,
            override val requestId: Long,
        ) : UiState
    }

    /** Last successful display snapshot; a different query clears it before loading. */
    private var lastSuccessfulState: UiState.Success? = null

    private val _state = MutableStateFlow<UiState>(UiState.Loading(query = null, page = 1, requestId = 0L))
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val acceptedMediaById = linkedMapOf<Long, MediaBase>()

    private var requestGeneration = 0L
    private var requestId = 0L

    private var activeQuery: Query? = null

    private var lastAcceptedPage = 0
    private var lastAcceptedPageAddedContentCount = 0

    private var failedPage: Int? = null

    private var generationEnded = false

    private var pageInFlight: Int? = null

    private val queuedPages = sortedSetOf<Int>()

    /**
     * Loads media grouped by format. Page one starts a fresh generation, including
     * when the same query has already settled. Continuation pages must match the
     * active typed owner/query and advance contiguously.
     */
    fun load(query: Query, page: Int) {
        val inFlight = pageInFlight
        if (page == 1) {
            val sameQuery = query == activeQuery
            if (sameQuery && inFlight == 1) return
            requestGeneration++
            activeQuery = query
            if (!sameQuery) lastSuccessfulState = null
            acceptedMediaById.clear()
            pageInFlight = null
            queuedPages.clear()
            lastAcceptedPage = 0
            lastAcceptedPageAddedContentCount = 0
            failedPage = null
            generationEnded = false
            launchPage(query, page)
        } else if (query != activeQuery) {
            return
        } else if (generationEnded) {
            return
        } else if (page <= lastAcceptedPage) {
            return
        } else if (page == lastAcceptedPage + 1) {
            if (inFlight == null) launchPage(query, page)
        } else {
            queuedPages.add(page)
        }
    }

    /** Returns rebind state only for the exact active typed owner/query. */
    internal fun currentSectionState(query: Query): DetailSectionState<List<RecyclerItem>, Query>? {
        if (query != activeQuery) return null

        val currentState = _state.value
        val snapshot = lastSuccessfulState
        val pageInfo = snapshot?.pageInfo
        return DetailSectionState(
            query = query,
            requestId = currentState.requestId,
            content = snapshot?.items,
            pageInfo = pageInfo,
            currentPage = pageInFlight ?: failedPage ?: lastAcceptedPage.takeIf { it > 0 } ?: 1,
            hasLoaded = snapshot != null,
            isLoading = pageInFlight != null,
            errorMessage = (currentState as? UiState.Error)?.message,
            canRequestNextPage =
            pageInFlight == null &&
                failedPage == null &&
                lastAcceptedPage > 0 &&
                lastAcceptedPageAddedContentCount > 0 &&
                !generationEnded &&
                pageInfo?.hasNextPage() == true,
            emissionIdentity = currentState,
        )
    }

    private fun launchPage(
        query: Query,
        page: Int,
    ) {
        val issuedGeneration = requestGeneration
        val issuedRequestId = ++requestId
        pageInFlight = page
        failedPage = null
        _state.value = UiState.Loading(query, page, issuedRequestId)
        viewModelScope.launch {
            val result =
                when (val owner = query.owner) {
                    is Owner.Character ->
                        characterRepository.getCharacterMedia(
                            id = owner.id,
                            page = page,
                            perPage = KeyUtil.PAGING_LIMIT,
                            type = query.mediaType,
                        )
                    is Owner.Staff ->
                        staffRepository.getStaffMedia(
                            id = owner.id,
                            onList = owner.onList,
                            page = page,
                            perPage = KeyUtil.PAGING_LIMIT,
                            type = query.mediaType,
                        )
                }
            result.fold(
                onSuccess = { container ->
                    applyAcceptedPage(container, query, page, issuedGeneration, issuedRequestId)
                },
                onFailure = { throwable ->
                    applyFailedPage(throwable, query, page, issuedGeneration, issuedRequestId)
                },
            )
        }
    }

    private fun applyAcceptedPage(
        container: ConnectionContainer<PageContainer<MediaBase>>,
        query: Query,
        page: Int,
        issuedGeneration: Long,
        issuedRequestId: Long,
    ) {
        // Ignore responses that are no longer current: the generation moved on,
        // the query changed, or the page is no longer the one in flight, so a
        // refresh cannot be overwritten by a pre-refresh in-flight response.
        if (
            issuedGeneration != requestGeneration ||
            issuedRequestId != requestId ||
            query != activeQuery ||
            page != pageInFlight
        ) {
            return
        }
        val pageContainer = container.connection
        val pageInfo = pageContainer?.let { if (it.hasPageInfo()) it.pageInfo else null }
        val previousItemCount = acceptedMediaById.size
        if (pageContainer != null && !pageContainer.isEmpty) {
            // First-seen order is preserved; a repeated id's later server object
            // replaces the previously stored value.
            pageContainer.pageData.forEach { media ->
                acceptedMediaById[media.id] = media
            }
        }
        val addedContentCount = acceptedMediaById.size - previousItemCount
        val items = GroupingUtil.groupMediaByFormat(acceptedMediaById.values.toList(), null)
        val success =
            UiState.Success(
                items = items,
                pageInfo = pageInfo,
                isEmpty = pageContainer == null || pageContainer.isEmpty,
                query = query,
                page = page,
                requestId = issuedRequestId,
            )
        pageInFlight = null
        failedPage = null
        lastAcceptedPage = page
        lastAcceptedPageAddedContentCount = addedContentCount
        if (
            pageContainer == null ||
            pageContainer.isEmpty ||
            addedContentCount == 0 ||
            pageInfo?.hasNextPage() == false
        ) {
            // Terminal page: the generation ends; drop queued pages.
            generationEnded = true
            queuedPages.clear()
        }
        lastSuccessfulState = success
        _state.value = success
        if (!generationEnded) launchNextContiguousPage(query, page)
    }

    private fun applyFailedPage(
        throwable: Throwable,
        query: Query,
        page: Int,
        issuedGeneration: Long,
        issuedRequestId: Long,
    ) {
        // Drop responses that are no longer current, mirroring applyAcceptedPage.
        if (
            issuedGeneration != requestGeneration ||
            issuedRequestId != requestId ||
            query != activeQuery ||
            page != pageInFlight
        ) {
            return
        }
        pageInFlight = null
        failedPage = page
        queuedPages.clear()
        Timber.e(throwable, "MediaFormatViewModel load failed")
        _state.value = UiState.Error(
            message = throwable.message ?: "Failed to load media format",
            query = query,
            page = page,
            requestId = issuedRequestId,
        )
    }

    private fun launchNextContiguousPage(
        query: Query,
        page: Int,
    ) {
        val next = page + 1
        if (next in queuedPages) {
            queuedPages.remove(next)
            launchPage(query, next)
        }
    }
}
