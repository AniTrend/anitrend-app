package com.mxt.anitrend.view.fragment.detail

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.view.container.CustomSwipeRefreshLayout
import com.mxt.anitrend.databinding.FragmentListBinding
import com.mxt.anitrend.domain.model.FeedItemUiModel
import com.mxt.anitrend.domain.model.PageInfoRecord
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.feed.FeedItemLazyList
import com.mxt.anitrend.ui.feed.FeedRowCallbacks
import com.mxt.anitrend.ui.feed.countNewFeedItems
import com.mxt.anitrend.ui.media.ManualGridAppendGate
import com.mxt.anitrend.ui.state.EmptyState
import com.mxt.anitrend.ui.state.ErrorState
import com.mxt.anitrend.ui.state.InlineRetrySnackbar
import com.mxt.anitrend.ui.state.LoadingState
import com.mxt.anitrend.view.fragment.list.renderableFeedItems
import com.mxt.anitrend.viewmodel.MediaFeedViewModel
import io.noties.markwon.Markwon
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job

/** View-only media feed section backed by the canonical feed store projection. */
@Suppress("LongParameterList", "TooManyFunctions")
class MediaFeedSection(
    context: Context,
    private val markwon: Markwon,
    private val viewModel: MediaFeedViewModel,
    private val mediaId: Long,
    private val isFollowing: Boolean,
    private val pageLimit: Int,
    private val currentUserId: Long?,
    private val onToggleLike: (Long) -> Unit,
    private val onDeleteFeed: (Long) -> Unit,
    private val onOpenMedia: (View, FeedItemUiModel) -> Unit,
    private val onOpenComments: (Long) -> Unit,
    private val onEditFeed: (FeedItemUiModel) -> Unit,
    private val onShowLikes: (FeedItemUiModel) -> Unit,
    private val onOpenProfile: (View, Long) -> Unit,
    private val onLongPressMedia: (View, FeedItemUiModel) -> Boolean,
) : CustomSwipeRefreshLayout.OnRefreshAndLoadListener {
    private val appContext = context
    private var binding: FragmentListBinding? = null
    private var collectionJob: Job? = null
    private var composeHost: ComposeView? = null
    private val listState = LazyListState()
    private val items = mutableStateOf<List<FeedItemUiModel>>(emptyList(), referentialEqualityPolicy())
    private val loadMoreRevision = mutableStateOf(0)
    private val appendGate = ManualGridAppendGate()
    private var pageInfo: PageInfoRecord? = null
    private var currentPage = 1
    private var activeRequestPage: Int? = null
    private var requestStartFeedIds: Set<Long> = emptySet()
    private var requestInFlight = false

    private sealed interface SurfaceState {
        data object Loading : SurfaceState
        data object Content : SurfaceState
        data class Empty(val message: String) : SurfaceState
        data class Error(val message: String) : SurfaceState
    }

    private val surfaceState = mutableStateOf<SurfaceState>(SurfaceState.Loading)
    private val retainedError = mutableStateOf<String?>(null)
    private var failedPage = 1

    private val rowCallbacks =
        FeedRowCallbacks(
            onToggleLike = onToggleLike,
            onDelete = ::deleteFeed,
            onOpenMedia = { target, item -> currentFeedItem(item.id)?.let { onOpenMedia(target, it) } },
            onOpenComments = onOpenComments,
            onEdit = { item -> currentFeedItem(item.id)?.takeIf { it.canEdit }?.let(onEditFeed) },
            onShowLikes = { item -> currentFeedItem(item.id)?.let(onShowLikes) },
            onOpenProfile = onOpenProfile,
            onLongPressMedia = { target, item ->
                currentFeedItem(item.id)?.let { onLongPressMedia(target, it) } ?: false
            },
        )

    private val currentBinding: FragmentListBinding
        get() = checkNotNull(binding)

    /** Inflates and initializes the media feed view. */
    fun createView(inflater: LayoutInflater, container: ViewGroup?): View {
        val sectionBinding = FragmentListBinding.inflate(inflater, container, false)
        binding = sectionBinding
        val composeHost = sectionBinding.container
        this.composeHost = composeHost
        composeHost.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        composeHost.setContent {
            AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                Box(Modifier.fillMaxSize()) {
                    when (val state = surfaceState.value) {
                        SurfaceState.Loading -> LoadingState(Modifier.fillMaxSize())
                        SurfaceState.Content -> {
                            val error = retainedError.value
                            if (error == null) {
                                FeedItemLazyList(
                                    items = items.value,
                                    listState = listState,
                                    callbacks = rowCallbacks,
                                    markwon = markwon,
                                    onLoadMore = ::loadNextPage,
                                    loadMoreRevision = loadMoreRevision.value,
                                )
                            } else {
                                Column(Modifier.fillMaxSize()) {
                                    Box(Modifier.weight(1f)) {
                                        FeedItemLazyList(
                                            items = items.value,
                                            listState = listState,
                                            callbacks = rowCallbacks,
                                            markwon = markwon,
                                            onLoadMore = ::loadNextPage,
                                            loadMoreRevision = loadMoreRevision.value,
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
                        is SurfaceState.Empty ->
                            EmptyState(
                                title = state.message,
                                actionLabel = stringResource(R.string.try_again),
                                onAction = ::onRefresh,
                                modifier = Modifier.fillMaxSize(),
                            )
                        is SurfaceState.Error ->
                            ErrorState(
                                message = state.message,
                                onRetry = ::retryFailedPage,
                                modifier = Modifier.fillMaxSize(),
                            )
                    }
                }
            }
        }
        sectionBinding.refreshLayout.setOnRefreshAndLoadListener(this)
        sectionBinding.refreshLayout.scrollBoundary = { direction ->
            if (direction < 0) listState.canScrollBackward else listState.canScrollForward
        }
        return sectionBinding.root
    }

    /** Starts collecting feed state for [owner]. */
    fun start(owner: LifecycleOwner) {
        collectionJob?.cancel()
        collectionJob = owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { state ->
                    when (state) {
                        is MediaFeedViewModel.UiState.Loading -> if (items.value.isEmpty()) showLoading()
                        is MediaFeedViewModel.UiState.Success ->
                            render(
                                items = state.items,
                                pageInfo = state.pageInfo,
                                requestedPage = state.requestedPage,
                                isLoading = state.isLoading,
                            )
                        is MediaFeedViewModel.UiState.Error -> showError(state.message)
                    }
                }
            }
        }
    }

    /** Activates the section and loads the first page when needed. */
    fun select() {
        if (!requestInFlight && items.value.isEmpty()) onRefresh() else showContent()
    }

    /** Releases the list's scroll bridge and view resources. */
    fun destroyView() {
        collectionJob?.cancel()
        collectionJob = null
        binding?.refreshLayout?.apply {
            setOnRefreshAndLoadListener(null)
            scrollBoundary = null
        }
        composeHost?.disposeComposition()
        composeHost = null
        binding = null
    }

    /** Resets pagination and requests the first feed page. */
    override fun onRefresh() {
        currentPage = 1
        pageInfo = null
        retainedError.value = null
        requestPage(1)
    }

    /** Requests the next feed page. */
    override fun onLoad() = loadNextPage()

    private fun loadNextPage() {
        if (requestInFlight || !appendGate.canRequestNextPage || pageInfo?.hasNextPage != true) return
        currentPage++
        currentBinding.refreshLayout.setLoading(true)
        requestPage(currentPage)
    }

    private fun requestPage(page: Int) {
        activeRequestPage = page
        requestStartFeedIds = if (page <= 1) emptySet() else items.value.mapTo(mutableSetOf()) { it.id }
        requestInFlight = true
        retainedError.value = null
        if (items.value.isEmpty()) surfaceState.value = SurfaceState.Loading
        viewModel.load(
            mediaId = mediaId,
            isFollowing = isFollowing,
            page = page,
            pageLimit = pageLimit,
            currentUserId = currentUserId,
        )
    }

    private fun render(
        items: List<FeedItemUiModel>,
        pageInfo: PageInfoRecord?,
        requestedPage: Int,
        isLoading: Boolean,
    ) {
        val sectionBinding = binding ?: return
        pageInfo?.let { this.pageInfo = it }
        val snapshot = renderableFeedItems(items)
        this.items.value = snapshot
        if (activeRequestPage == requestedPage && !isLoading) {
            val previousIds = if (requestedPage <= 1) emptySet() else requestStartFeedIds
            appendGate.onRequestSucceeded(countNewFeedItems(previousIds, snapshot))
            activeRequestPage = null
            requestInFlight = false
            loadMoreRevision.value++
        }
        if (isLoading) return
        finishRefreshIndicators(sectionBinding)
        if (snapshot.isEmpty()) showEmpty() else showContent()
    }

    private fun deleteFeed(feedId: Long) {
        val item = items.value.firstOrNull { it.id == feedId } ?: return
        if (item.canDelete && !item.isDeletePending) onDeleteFeed(feedId)
    }
    private fun currentFeedItem(feedId: Long): FeedItemUiModel? = items.value.firstOrNull { it.id == feedId }

    private fun showLoading() {
        if (items.value.isEmpty()) surfaceState.value = SurfaceState.Loading
    }

    private fun showContent() {
        val current = binding ?: return
        finishRefreshIndicators(current)
        retainedError.value = null
        surfaceState.value = SurfaceState.Content
    }

    private fun showEmpty() {
        val current = binding ?: return
        finishRefreshIndicators(current)
        retainedError.value = null
        surfaceState.value = SurfaceState.Empty(appContext.getString(R.string.layout_empty_response))
    }

    private fun showError(message: String) {
        failedPage = activeRequestPage ?: currentPage
        requestInFlight = false
        activeRequestPage = null
        appendGate.onRequestFailed()
        val current = binding ?: return
        finishRefreshIndicators(current)
        if (items.value.isEmpty()) {
            surfaceState.value = SurfaceState.Error(message)
        } else {
            retainedError.value = message
        }
    }
    private fun retryFailedPage() {
        val page = failedPage
        retainedError.value = null
        if (page > 1) {
            currentPage = page
            binding?.refreshLayout?.setLoading(true)
            requestPage(page)
        } else {
            onRefresh()
        }
    }

    private fun finishRefreshIndicators(current: FragmentListBinding) {
        if (current.refreshLayout.isRefreshing()) current.refreshLayout.setRefreshing(false)
        if (current.refreshLayout.isLoading()) current.refreshLayout.setLoading(false)
    }
}
