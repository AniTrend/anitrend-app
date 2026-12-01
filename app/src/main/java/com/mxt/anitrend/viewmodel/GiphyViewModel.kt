package com.mxt.anitrend.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mxt.anitrend.BuildConfig
import com.mxt.anitrend.model.api.retro.base.GiphyService
import com.mxt.anitrend.model.entity.giphy.Giphy
import com.mxt.anitrend.model.entity.giphy.GiphyContainer
import com.mxt.anitrend.util.KeyUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

class GiphyViewModel(
    private val giphyService: GiphyService,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    sealed interface UiState {
        data object Loading : UiState

        /** Complete snapshot, including retained rows while a refresh or append is in flight. */
        data class Success(
            val container: GiphyContainer,
            val isRefreshing: Boolean = false,
            val isLoadingMore: Boolean = false,
            val refreshError: String? = null,
            val appendError: String? = null,
        ) : UiState

        data class Error(val message: String) : UiState
    }

    private val _state = MutableStateFlow<UiState>(UiState.Loading)
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var items: List<Giphy> = emptyList()
    private var currentContainer: GiphyContainer? = null
    private var query: String? = null
    private var nextOffset = 0
    private var canAppend = false
    private var inFlight = false
    private var generation = 0L
    private var request: Job? = null

    /** Reattaching the dialog must not restart an existing query or request. */
    fun loadIfNeeded() {
        if (request == null) refresh(null)
    }

    /** A submission or retry starts at offset zero and replaces only a different query. */
    fun refresh(query: String?) {
        val nextQuery = query?.takeIf(String::isNotBlank)
        val sameQuery = nextQuery == this.query
        request?.cancel()
        val requestGeneration = ++generation
        this.query = nextQuery
        inFlight = false
        if (!sameQuery) {
            items = emptyList()
            currentContainer = null
            nextOffset = 0
            canAppend = false
        }
        _state.value = currentContainer?.let { UiState.Success(it, isRefreshing = true) } ?: UiState.Loading
        load(offset = 0, requestGeneration = requestGeneration)
    }

    /** Retries the exact failed page, rather than restarting a failed append at page one. */
    fun retry() {
        when (val current = _state.value) {
            UiState.Loading -> Unit
            is UiState.Error -> refresh(query)
            is UiState.Success -> when {
                current.appendError != null -> load(offset = nextOffset, requestGeneration = generation)
                current.refreshError != null -> refresh(query)
            }
        }
    }

    fun loadMore() {
        val current = _state.value
        if (inFlight || !canAppend || (current is UiState.Success && current.appendError != null)) return
        load(offset = nextOffset, requestGeneration = generation)
    }

    private fun load(
        offset: Int,
        requestGeneration: Long,
    ) {
        val requestedQuery = query
        val isAppend = offset > 0
        inFlight = true
        if (isAppend) {
            currentContainer?.let { _state.value = UiState.Success(it, isLoadingMore = true) }
        } else if (currentContainer == null) {
            _state.value = UiState.Loading
        }
        request = viewModelScope.launch {
            try {
                val container = withContext(ioDispatcher) {
                    val response = if (requestedQuery == null) {
                        giphyService.getTrending(BuildConfig.GIPHY_KEY, KeyUtil.PAGING_LIMIT, offset, "PG")
                    } else {
                        giphyService.findGif(BuildConfig.GIPHY_KEY, requestedQuery, KeyUtil.PAGING_LIMIT, offset, "PG", "en")
                    }
                    if (!response.isSuccessful) {
                        throw IllegalStateException("Giphy request failed: ${response.code()}")
                    }
                    response.body() ?: throw IllegalStateException("Empty response body")
                }
                if (requestGeneration != generation) return@launch

                val previous = if (offset == 0) emptyList() else items
                val knownIds = previous.mapNotNullTo(HashSet()) { it.id }
                val newItems = container.data.filter { it.id?.let(knownIds::add) ?: true }
                items = previous + newItems
                val count = container.pagination?.count?.takeIf { it > 0 } ?: container.data.size
                nextOffset = offset + count
                canAppend = newItems.isNotEmpty() &&
                    (container.pagination?.let { nextOffset < it.total_count } ?: true)
                currentContainer = GiphyContainer(items, container.pagination, container.meta)
                inFlight = false
                _state.value = UiState.Success(currentContainer!!)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (requestGeneration != generation) return@launch
                inFlight = false
                Timber.e(error, "Giphy request failed")
                val message = error.message ?: "Failed to load GIFs"
                val retained = currentContainer
                _state.value = when {
                    isAppend && retained != null -> UiState.Success(retained, appendError = message)
                    retained != null -> UiState.Success(retained, refreshError = message)
                    else -> UiState.Error(message)
                }
            }
        }
    }
}
