package com.mxt.anitrend.view.fragment.list

import android.os.Bundle
import com.mxt.anitrend.ui.preferences.observeAdultContentChanges
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier

import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.view.container.CustomSwipeRefreshLayout
import com.mxt.anitrend.databinding.FragmentMediaLatestBinding
import com.mxt.anitrend.data.DatabaseHelper
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.navigation.extension.NavigationArgs
import com.mxt.anitrend.navigation.extension.navigateToMedia
import com.mxt.anitrend.navigation.model.MediaScreenParam
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.media.LOAD_MORE_VISIBLE_THRESHOLD
import com.mxt.anitrend.ui.media.LatestMediaList
import com.mxt.anitrend.ui.media.ManualGridAppendGate
import com.mxt.anitrend.ui.media.MediaItems
import com.mxt.anitrend.ui.paging.ManualPageState
import com.mxt.anitrend.ui.state.EmptyState
import com.mxt.anitrend.ui.state.ErrorState
import com.mxt.anitrend.ui.state.InlineRetrySnackbar
import com.mxt.anitrend.ui.state.LoadingState
import com.mxt.anitrend.util.CompatUtil
import com.mxt.anitrend.util.KeyUtil

import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.util.media.MediaActionUtil
import com.mxt.anitrend.viewmodel.MediaLatestViewModel
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel

/**
 * ViewModel-first host for the latest media list. The fragment owns paging,
 * refresh, error surfaces, and navigation; [LatestMediaList] renders the rows.
 */
open class MediaLatestList :
    Fragment(),
    CustomSwipeRefreshLayout.OnRefreshAndLoadListener {

    private val settings: Settings by inject()
    private val databaseHelper: DatabaseHelper by inject()
    private val mediaLatestViewModel: MediaLatestViewModel by viewModel()

    private var _binding: FragmentMediaLatestBinding? = null
    protected val binding: FragmentMediaLatestBinding
        get() = requireNotNull(_binding)

    protected lateinit var requestArgs: Bundle

    // ID-only model equality must not suppress re-renders for new source snapshots.
    private var displayState by mutableStateOf(
        MediaLatestViewModel.DisplayState(),
        referentialEqualityPolicy(),
    )
    private val pageState = ManualPageState()
    private val gridState = LazyGridState()
    private var hasMorePages = true
    private var requestInFlight = false
    private var appendGate = ManualGridAppendGate()
    private var failedPage = 1
    private var suppressFilteredAppendUntilScroll = false
    private var pendingFilteredAppend = false
    private var scrollObservedAtAppendBoundary = false
    private var searchProjectionGeneration = 0L

    private sealed interface ListSurfaceState {
        data object Loading : ListSurfaceState
        data object Content : ListSurfaceState
        data class Empty(val message: String) : ListSurfaceState
        data class Error(val message: String) : ListSurfaceState
    }
    private data class GridScrollSample(
        val queryGeneration: Long,
        val isScrollInProgress: Boolean,
        val firstVisibleItem: Int,
        val firstVisibleItemScrollOffset: Int,
        val isNearAppendBoundary: Boolean,
    )

    private val surfaceState = mutableStateOf<ListSurfaceState>(ListSurfaceState.Loading)
    private val inlineError = mutableStateOf<String?>(null)

    companion object {
        private const val STATE_SEARCH_QUERY = "media_latest_search_query"

        @JvmStatic
        fun newInstance(params: Bundle): MediaLatestList {
            val args = Bundle(params)
            return MediaLatestList().apply {
                arguments = args
            }
        }
    }

    fun applySearchQuery(query: String?) {
        if (mediaLatestViewModel.searchQuery != query) {
            searchProjectionGeneration++
            suppressFilteredAppendUntilScroll = true
            pendingFilteredAppend = false
            scrollObservedAtAppendBoundary = false
        }
        mediaLatestViewModel.applySearchQuery(query)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState?.containsKey(STATE_SEARCH_QUERY) == true) {
            applySearchQuery(savedInstanceState.getString(STATE_SEARCH_QUERY))
            suppressFilteredAppendUntilScroll = true
            pendingFilteredAppend = false
            scrollObservedAtAppendBoundary = false
        } else if (mediaLatestViewModel.searchQuery != null) {
            suppressFilteredAppendUntilScroll = true
            pendingFilteredAppend = false
            scrollObservedAtAppendBoundary = false
        }
        observeAdultContentChanges(::resetAndLoad)
        requestArgs =
            Bundle(arguments ?: Bundle()).apply {
                if (!containsKey(KeyUtil.arg_page_limit)) {
                    putInt(KeyUtil.arg_page_limit, KeyUtil.PAGING_LIMIT)
                }
            }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_SEARCH_QUERY, mediaLatestViewModel.searchQuery)
        super.onSaveInstanceState(outState)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val listBinding = FragmentMediaLatestBinding.inflate(inflater, container, false)
        attachList(listBinding)
        return listBinding.root
    }

    /**
     * Wires an already-inflated list host. Hosts such as [TrendingFragment] embed
     * the list in their own layout instead of inflating [onCreateView]'s binding.
     */
    protected fun attachList(listBinding: FragmentMediaLatestBinding) {
        _binding = listBinding
        listBinding.refreshLayout.setOnRefreshAndLoadListener(this)
        listBinding.refreshLayout.scrollBoundary = { direction ->
            if (direction < 0) gridState.canScrollBackward else gridState.canScrollForward
        }
        activity?.let { CompatUtil.configureSwipeRefreshLayout(listBinding.refreshLayout, it) }
        val scoreFormat = if (settings.isAuthenticated) databaseHelper.currentUser?.mediaListOptions?.scoreFormat else null
        listBinding.mediaListView.setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed,
        )
        listBinding.mediaListView.setContent {
            AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                Box(Modifier.fillMaxSize()) {
                    val renderLatestList: @Composable () -> Unit = {
                        if (displayState.hasSourceItems && displayState.items.isEmpty()) {
                            EmptyState(
                                title = stringResource(R.string.layout_empty_response),
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            LatestMediaList(
                                items = MediaItems(displayState.items),
                                scoreFormat = scoreFormat,
                                listState = gridState,
                                onMediaClick = { media -> navigateToMedia(MediaScreenParam(media.id, media.type)) },
                                onMediaLongClick = ::onMediaLongClick,
                                onLoadMore = { loadMore(fromGridScroll = true) },
                            )
                        }
                    }
                    when (val state = surfaceState.value) {
                        ListSurfaceState.Loading -> LoadingState(Modifier.fillMaxSize())
                        ListSurfaceState.Content -> {
                            val error = inlineError.value
                            if (error == null) {
                                renderLatestList()
                            } else {
                                Column(Modifier.fillMaxSize()) {
                                    Box(Modifier.weight(1f)) {
                                        renderLatestList()
                                    }
                                    InlineRetrySnackbar(
                                        message = error,
                                        onRetry = ::retryFailedPage,
                                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                                    )
                                }
                            }
                        }
                        is ListSurfaceState.Empty ->
                            EmptyState(
                                title = state.message,
                                actionLabel = stringResource(R.string.try_again),
                                onAction = ::retryFailedPage,
                                modifier = Modifier.fillMaxSize(),
                            )
                        is ListSurfaceState.Error ->
                            ErrorState(
                                message = state.message,
                                onRetry = ::retryFailedPage,
                                modifier = Modifier.fillMaxSize(),
                            )
                    }
                }
            }
        }
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        observeViewModel()
        if (!mediaLatestViewModel.displayState.value.hasLoadedSnapshot) {
            showLoading()
            onRefresh()
        }
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    var lastQueryGeneration: Long? = null
                    var lastVisibleItem: Int? = null
                    var lastScrollOffset = 0
                    var scrollWasActive = false
                    snapshotFlow { currentGridScrollSample() }.collect { sample ->
                        if (lastQueryGeneration != sample.queryGeneration) {
                            lastQueryGeneration = sample.queryGeneration
                            lastVisibleItem = sample.firstVisibleItem
                            lastScrollOffset = sample.firstVisibleItemScrollOffset
                            scrollWasActive = false
                            pendingFilteredAppend = false
                            scrollObservedAtAppendBoundary = false
                            return@collect
                        }

                        val previousVisibleItem = lastVisibleItem
                        val movedForward =
                            previousVisibleItem != null &&
                                (
                                    sample.firstVisibleItem > previousVisibleItem ||
                                        (
                                            sample.firstVisibleItem == previousVisibleItem &&
                                                sample.firstVisibleItemScrollOffset > lastScrollOffset
                                            )
                                    )
                        val movedBackward =
                            previousVisibleItem != null &&
                                (
                                    sample.firstVisibleItem < previousVisibleItem ||
                                        (
                                            sample.firstVisibleItem == previousVisibleItem &&
                                                sample.firstVisibleItemScrollOffset < lastScrollOffset
                                            )
                                    )
                        lastVisibleItem = sample.firstVisibleItem
                        lastScrollOffset = sample.firstVisibleItemScrollOffset
                        val observedScroll = sample.isScrollInProgress || scrollWasActive
                        scrollWasActive = sample.isScrollInProgress

                        if (!observedScroll) {
                            if (suppressFilteredAppendUntilScroll && !sample.isNearAppendBoundary) {
                                pendingFilteredAppend = false
                                scrollObservedAtAppendBoundary = false
                            }
                            return@collect
                        }
                        if (!suppressFilteredAppendUntilScroll) return@collect
                        if (movedBackward || !sample.isNearAppendBoundary) {
                            pendingFilteredAppend = false
                            scrollObservedAtAppendBoundary = false
                            return@collect
                        }
                        if (movedForward) {
                            scrollObservedAtAppendBoundary = true
                            if (pendingFilteredAppend && isGridNearAppendBoundary()) {
                                pendingFilteredAppend = false
                                suppressFilteredAppendUntilScroll = false
                                scrollObservedAtAppendBoundary = false
                                loadMore(fromGridScroll = true)
                            }
                        }
                    }
                }
                launch {
                    mediaLatestViewModel.displayState.collect { state ->
                        displayState = state
                    }
                }
                launch {
                    mediaLatestViewModel.state.collect { state ->
                        when (state) {
                            is MediaLatestViewModel.UiState.Loading -> if (!displayState.hasSourceItems) showLoading()
                            is MediaLatestViewModel.UiState.Success -> {
                                if (state.page != pageState.currentPage) return@collect
                                displayState = mediaLatestViewModel.displayState.value
                                requestInFlight = false
                                hasMorePages = state.hasMorePages
                                appendGate.onRequestSucceeded(state.itemsInPage)
                                stopRefreshIndicators()
                                if (state.items.isEmpty()) {
                                    showEmptyState()
                                } else {
                                    showContent()
                                    if (state.page > 1 && state.itemsInPage == 0) showLoadMoreError()
                                }
                            }
                            is MediaLatestViewModel.UiState.Error -> {
                                if (state.page != pageState.currentPage) return@collect
                                displayState = mediaLatestViewModel.displayState.value
                                requestInFlight = false
                                if (state.page > 1) appendGate.onRequestFailed()
                                showErrorState(state.message)
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onRefresh() {
        pageState.onRefreshPage()
        hasMorePages = true
        appendGate = ManualGridAppendGate()
        pendingFilteredAppend = false
        scrollObservedAtAppendBoundary = false
        inlineError.value = null
        if (!displayState.hasSourceItems) surfaceState.value = ListSurfaceState.Loading
        makeRequest()
    }

    override fun onLoad() {
        pendingFilteredAppend = false
        scrollObservedAtAppendBoundary = false
        loadMore()
    }

    private fun loadMore(fromGridScroll: Boolean = false) {
        if (fromGridScroll && suppressFilteredAppendUntilScroll) {
            if (!isGridNearAppendBoundary()) {
                pendingFilteredAppend = false
                scrollObservedAtAppendBoundary = false
                return
            }
            if (!scrollObservedAtAppendBoundary) {
                pendingFilteredAppend = true
                return
            }
            suppressFilteredAppendUntilScroll = false
            pendingFilteredAppend = false
            scrollObservedAtAppendBoundary = false
        }
        if (
            requestInFlight ||
            !hasMorePages ||
            !appendGate.canRequestNextPage ||
            !displayState.hasSourceItems
        ) {
            return
        }
        binding.refreshLayout.setLoading(true)
        pageState.currentPage++
        makeRequest()
    }

    private fun isGridNearAppendBoundary(): Boolean = currentGridScrollSample().isNearAppendBoundary

    private fun currentGridScrollSample(): GridScrollSample {
        val info = gridState.layoutInfo
        val visibleItems = info.visibleItemsInfo
        val firstVisibleItem = visibleItems.firstOrNull()?.index ?: 0
        return GridScrollSample(
            queryGeneration = searchProjectionGeneration,
            isScrollInProgress = gridState.isScrollInProgress,
            firstVisibleItem = firstVisibleItem,
            firstVisibleItemScrollOffset = gridState.firstVisibleItemScrollOffset,
            isNearAppendBoundary =
            info.totalItemsCount > 0 &&
                info.totalItemsCount - visibleItems.size <=
                firstVisibleItem + LOAD_MORE_VISIBLE_THRESHOLD,
        )
    }

    /** Clears rendered pages and reloads from the first page. */
    protected fun resetAndLoad() {
        pageState.onRefreshPage()
        hasMorePages = true
        appendGate = ManualGridAppendGate()
        pendingFilteredAppend = false
        scrollObservedAtAppendBoundary = false
        mediaLatestViewModel.clearLoadedSnapshot()
        displayState = mediaLatestViewModel.displayState.value
        inlineError.value = null
        surfaceState.value = ListSurfaceState.Loading
        makeRequest()
    }

    protected fun makeRequest() {
        requestInFlight = true
        inlineError.value = null
        if (!displayState.hasSourceItems) surfaceState.value = ListSurfaceState.Loading
        if (pageState.currentPage > 1) appendGate.onRequestStarted()
        val type = NavigationArgs.resolveMediaType(requestArgs.getString(KeyUtil.arg_mediaType))
        val sort = NavigationArgs.optionalString(requestArgs.containsKey(KeyUtil.arg_sort), requestArgs.getString(KeyUtil.arg_sort))
        val isAdult: Boolean? =
            if (!settings.displayAdultContent) {
                false
            } else {
                NavigationArgs.optionalBoolean(requestArgs.containsKey(KeyUtil.arg_isAdult), requestArgs.getBoolean(KeyUtil.arg_isAdult))
            }
        mediaLatestViewModel.load(
            type = type,
            page = pageState.currentPage,
            pageLimit = NavigationArgs.intWithDefault(requestArgs.containsKey(KeyUtil.arg_page_limit), requestArgs.getInt(KeyUtil.arg_page_limit), KeyUtil.PAGING_LIMIT),
            sort = sort,
            isAdult = isAdult,
        )
    }

    private fun onMediaLongClick(media: MediaBase) {
        if (settings.isAuthenticated) {
            val host = activity ?: return
            MediaActionUtil
                .Builder()
                .setId(media.id)
                .build(host)
                .startSeriesAction()
        } else {
            context?.let {
                Toast.makeText(it, R.string.info_login_req, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun stopRefreshIndicators() {
        if (binding.refreshLayout.isRefreshing()) {
            binding.refreshLayout.setRefreshing(false)
        }
        if (binding.refreshLayout.isLoading()) {
            binding.refreshLayout.setLoading(false)
        }
    }

    private fun showEmptyState() {
        stopRefreshIndicators()
        if (pageState.currentPage > 1) {
            showLoadMoreError()
        } else {
            inlineError.value = null
            surfaceState.value = ListSurfaceState.Empty(getString(R.string.layout_empty_response))
        }
    }

    private fun showErrorState(error: String) {
        failedPage = pageState.currentPage
        stopRefreshIndicators()
        if (pageState.currentPage > 1 && displayState.hasSourceItems) {
            showLoadMoreError(error)
        } else if (displayState.hasSourceItems) {
            inlineError.value = error
        } else {
            surfaceState.value = ListSurfaceState.Error(error)
        }
    }

    private fun showLoading() {
        if (!displayState.hasSourceItems) surfaceState.value = ListSurfaceState.Loading
    }
    private fun showContent() {
        inlineError.value = null
        surfaceState.value = ListSurfaceState.Content
    }

    private fun showLoadMoreError(message: String = getString(R.string.text_unable_to_load_next_page)) {
        failedPage = pageState.currentPage
        if (displayState.hasSourceItems) {
            surfaceState.value = ListSurfaceState.Content
            inlineError.value = message
        } else {
            surfaceState.value = ListSurfaceState.Error(message)
        }
    }

    private fun retryFailedPage() {
        inlineError.value = null
        if (failedPage > 1) {
            pageState.currentPage = failedPage
            binding.refreshLayout.setLoading(true)
            makeRequest()
        } else {
            onRefresh()
        }
    }

    override fun onDestroyView() {
        binding.mediaListView.disposeComposition()
        _binding = null
        super.onDestroyView()
    }
}
