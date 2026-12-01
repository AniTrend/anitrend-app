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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.setValue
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

    // Referential policy: same-id in-place model mutations arrive on new list
    // instances that structural equality would reject as unchanged.
    private var renderedItems by mutableStateOf(emptyList<MediaBase>(), referentialEqualityPolicy())
    private val pageState = ManualPageState()
    private val gridState = LazyGridState()
    private var hasMorePages = true
    private var requestInFlight = false
    private var appendGate = ManualGridAppendGate()
    private var failedPage = 1

    private sealed interface ListSurfaceState {
        data object Loading : ListSurfaceState
        data object Content : ListSurfaceState
        data class Empty(val message: String) : ListSurfaceState
        data class Error(val message: String) : ListSurfaceState
    }

    private val surfaceState = mutableStateOf<ListSurfaceState>(ListSurfaceState.Loading)
    private val inlineError = mutableStateOf<String?>(null)

    companion object {
        @JvmStatic
        fun newInstance(params: Bundle): MediaLatestList {
            val args = Bundle(params)
            return MediaLatestList().apply {
                arguments = args
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        observeAdultContentChanges(::resetAndLoad)
        requestArgs =
            Bundle(arguments ?: Bundle()).apply {
                if (!containsKey(KeyUtil.arg_page_limit)) {
                    putInt(KeyUtil.arg_page_limit, KeyUtil.PAGING_LIMIT)
                }
            }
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
                    when (val state = surfaceState.value) {
                        ListSurfaceState.Loading -> LoadingState(Modifier.fillMaxSize())
                        ListSurfaceState.Content -> {
                            val error = inlineError.value
                            if (error == null) {
                                LatestMediaList(
                                    items = MediaItems(renderedItems),
                                    scoreFormat = scoreFormat,
                                    listState = gridState,
                                    onMediaClick = { media -> navigateToMedia(MediaScreenParam(media.id, media.type)) },
                                    onMediaLongClick = ::onMediaLongClick,
                                    onLoadMore = ::loadMore,
                                )
                            } else {
                                Column(Modifier.fillMaxSize()) {
                                    Box(Modifier.weight(1f)) {
                                        LatestMediaList(
                                            items = MediaItems(renderedItems),
                                            scoreFormat = scoreFormat,
                                            listState = gridState,
                                            onMediaClick = { media -> navigateToMedia(MediaScreenParam(media.id, media.type)) },
                                            onMediaLongClick = ::onMediaLongClick,
                                            onLoadMore = ::loadMore,
                                        )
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
        if (renderedItems.isEmpty()) {
            showLoading()
            onRefresh()
        }
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                mediaLatestViewModel.state.collect { state ->
                    when (state) {
                        is MediaLatestViewModel.UiState.Loading -> if (renderedItems.isEmpty()) showLoading()
                        is MediaLatestViewModel.UiState.Success -> {
                            if (state.page != pageState.currentPage) return@collect
                            requestInFlight = false
                            hasMorePages = state.hasMorePages
                            appendGate.onRequestSucceeded(state.itemsInPage)
                            renderedItems = state.items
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
                            requestInFlight = false
                            if (state.page > 1) appendGate.onRequestFailed()
                            showErrorState(state.message)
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
        inlineError.value = null
        if (renderedItems.isEmpty()) surfaceState.value = ListSurfaceState.Loading
        makeRequest()
    }

    override fun onLoad() {
        loadMore()
    }

    private fun loadMore() {
        if (
            requestInFlight ||
            !hasMorePages ||
            !appendGate.canRequestNextPage ||
            renderedItems.isEmpty()
        ) {
            return
        }
        binding.refreshLayout.setLoading(true)
        pageState.currentPage++
        makeRequest()
    }

    /** Clears rendered pages and reloads from the first page. */
    protected fun resetAndLoad() {
        pageState.onRefreshPage()
        hasMorePages = true
        appendGate = ManualGridAppendGate()
        renderedItems = emptyList()
        inlineError.value = null
        surfaceState.value = ListSurfaceState.Loading
        makeRequest()
    }

    protected fun makeRequest() {
        requestInFlight = true
        inlineError.value = null
        if (renderedItems.isEmpty()) surfaceState.value = ListSurfaceState.Loading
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
        if (pageState.currentPage > 1 && renderedItems.isNotEmpty()) {
            showLoadMoreError(error)
        } else if (renderedItems.isNotEmpty()) {
            surfaceState.value = ListSurfaceState.Content
            inlineError.value = error
        } else {
            surfaceState.value = ListSurfaceState.Error(error)
        }
    }

    private fun showLoading() {
        if (renderedItems.isEmpty()) surfaceState.value = ListSurfaceState.Loading
    }
    private fun showContent() {
        inlineError.value = null
        surfaceState.value = ListSurfaceState.Content
    }

    private fun showLoadMoreError(message: String = getString(R.string.text_unable_to_load_next_page)) {
        failedPage = pageState.currentPage
        if (renderedItems.isNotEmpty()) {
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
