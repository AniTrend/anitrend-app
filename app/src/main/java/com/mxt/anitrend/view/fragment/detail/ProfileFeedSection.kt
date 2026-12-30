package com.mxt.anitrend.view.fragment.detail

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewCompositionStrategy

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.view.container.CustomSwipeRefreshLayout
import com.mxt.anitrend.data.DatabaseHelper
import com.mxt.anitrend.data.store.feed.FeedQueryKey
import com.mxt.anitrend.data.store.feed.FeedScope
import com.mxt.anitrend.databinding.FragmentListBinding
import com.mxt.anitrend.domain.model.FeedItemUiModel
import com.mxt.anitrend.domain.model.PageInfoRecord
import com.mxt.anitrend.graphql.generated.ActivityType
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.feed.FeedItemLazyList
import com.mxt.anitrend.ui.feed.FeedRowCallbacks
import com.mxt.anitrend.ui.feed.countNewFeedItems
import com.mxt.anitrend.ui.media.ManualGridAppendGate
import com.mxt.anitrend.ui.state.EmptyState
import com.mxt.anitrend.ui.state.ErrorState
import com.mxt.anitrend.ui.state.InlineRetrySnackbar
import com.mxt.anitrend.ui.state.LoadingState
import com.mxt.anitrend.util.CompatUtil
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.view.fragment.list.renderableFeedItems
import com.mxt.anitrend.viewmodel.UserFeedViewModel
import io.noties.markwon.Markwon
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/** Ordinary feed renderer used by ProfileFragment's local section state. */
@Suppress("LongParameterList", "TooManyFunctions")
class ProfileFeedSection(
    private val markwon: Markwon,
    private val databaseHelper: DatabaseHelper,
    private val viewModel: UserFeedViewModel,
    private val userId: Long,
    type: String,
    private val onOpenMedia: (View, FeedItemUiModel) -> Unit,
    private val onOpenComments: (Long) -> Unit,
    private val onEditFeed: (FeedItemUiModel) -> Unit,
    private val onShowLikes: (Long, List<com.mxt.anitrend.domain.model.UserSummaryRecord>) -> Unit,
    private val onOpenProfile: (View, Long) -> Unit,
    private val onLongPressMedia: (View, FeedItemUiModel) -> Boolean,
    private val onToggleLike: (Long) -> Unit,
    private val onDeleteFeed: (Long) -> Unit,
) : CustomSwipeRefreshLayout.OnRefreshAndLoadListener {
    private var binding: FragmentListBinding? = null
    private var composeHost: androidx.compose.ui.platform.ComposeView? = null
    private var collectorJob: Job? = null
    private val listState = LazyListState()
    private val items = mutableStateOf<List<FeedItemUiModel>>(emptyList(), referentialEqualityPolicy())
    private val loadMoreRevision = mutableStateOf(0)
    private val appendGate = ManualGridAppendGate()
    private var pageInfo: PageInfoRecord? = null
    private var currentPage = 1
    private val activityType = runCatching { ActivityType.valueOf(type) }.getOrNull()
    private val queryKey =
        FeedQueryKey(
            scope = FeedScope.USER,
            userId = userId,
            mediaId = null,
            activityType = activityType,
            isFollowing = null,
            isMixed = null,
        )
    private var activeRequestIdentity: UserFeedViewModel.FeedRequestIdentity? = null
    private var requestStartFeedIds: Set<Long> = emptySet()
    private var requestInFlight = false

    internal sealed interface SurfaceState {
        data object Loading : SurfaceState
        data object Content : SurfaceState
        data object Empty : SurfaceState
        data class Error(val message: String) : SurfaceState
    }

    private val surfaceState = mutableStateOf<SurfaceState>(SurfaceState.Loading)
    private val inlineError = mutableStateOf<String?>(null)
    private var failedPage = 1
    private val rowCallbacks =
        FeedRowCallbacks(
            onToggleLike = onToggleLike,
            onDelete = ::deleteFeed,
            onOpenMedia = { target, item -> currentFeedItem(item.id)?.let { onOpenMedia(target, it) } },
            onOpenComments = onOpenComments,
            onEdit = { item -> currentFeedItem(item.id)?.takeIf { it.canEdit }?.let(onEditFeed) },
            onShowLikes = { item ->
                currentFeedItem(item.id)?.let { onShowLikes(it.id, it.likes) }
            },
            onOpenProfile = onOpenProfile,
            onLongPressMedia = { target, item ->
                currentFeedItem(item.id)?.let { onLongPressMedia(target, it) } ?: false
            },
        )

    /** Inflates and initializes the profile feed view. */
    fun inflate(inflater: LayoutInflater, container: ViewGroup): View {
        val sectionBinding = FragmentListBinding.inflate(inflater, container, false)
        binding = sectionBinding
        val composeHost = sectionBinding.container
        this.composeHost = composeHost
        composeHost.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        composeHost.setContent {
            AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                DisposableEffect(Unit) {
                    onDispose { stopCollecting() }
                }
                Box(Modifier.fillMaxSize()) {
                    when (val state = surfaceState.value) {
                        SurfaceState.Loading -> LoadingState(Modifier.fillMaxSize())
                        SurfaceState.Content -> {
                            val error = inlineError.value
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
                        SurfaceState.Empty ->
                            EmptyState(
                                title = stringResource(R.string.layout_empty_response),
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
        sectionBinding.root.context.let { context ->
            (context as? androidx.fragment.app.FragmentActivity)?.let {
                CompatUtil.configureSwipeRefreshLayout(sectionBinding.refreshLayout, it)
            }
        }
        return sectionBinding.root
    }

    /** Starts collecting profile feed state for [owner]. */
    fun start(owner: LifecycleOwner) {
        stopCollecting()
        collectorJob = owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect(::render)
            }
        }
        if (!requestInFlight && items.value.isEmpty()) requestPage(1)
    }

    /** Releases the feed list's scroll bridge and binding. */
    fun clear() {
        stopCollecting()
        activeRequestIdentity = null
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
        inlineError.value = null
        requestPage(1)
    }

    /** Ignores the refresh layout append callback. */
    override fun onLoad() = Unit

    private fun loadNextPage() {
        if (requestInFlight || !appendGate.canRequestNextPage || pageInfo?.hasNextPage != true) return
        currentPage++
        binding?.refreshLayout?.setLoading(true)
        requestPage(currentPage)
    }

    private fun requestPage(page: Int) {
        if (userId <= 0L) return
        activeRequestIdentity = null
        requestStartFeedIds = if (page <= 1) emptySet() else items.value.mapTo(mutableSetOf()) { it.id }
        requestInFlight = true
        inlineError.value = null
        if (items.value.isEmpty()) surfaceState.value = SurfaceState.Loading
        appendGate.onRequestStarted()
        viewModel.load(
            userId = userId.toInt(),
            page = page,
            pageLimit = KeyUtil.PAGING_LIMIT,
            isFollowing = null,
            type = activityType,
            isMixed = null,
            currentUserId = databaseHelper.currentUser?.id,
            onRequestStarted = { identity -> activeRequestIdentity = identity },
        )
    }

    private fun render(state: UserFeedViewModel.UiState) {
        val expectedIdentity = activeRequestIdentity ?: return
        if (!state.matchesProfileRequest(queryKey, expectedIdentity)) return
        when (state) {
            is UserFeedViewModel.UiState.Loading -> if (items.value.isEmpty()) surfaceState.value = SurfaceState.Loading
            is UserFeedViewModel.UiState.Error -> showError(state.message)
            is UserFeedViewModel.UiState.Success -> renderSuccess(
                identity = state.identity,
                items = state.items,
                pageInfo = state.pageInfo,
                isLoading = state.isLoading,
            )
        }
    }

    private fun renderSuccess(
        identity: UserFeedViewModel.FeedRequestIdentity,
        items: List<FeedItemUiModel>,
        pageInfo: PageInfoRecord?,
        isLoading: Boolean,
    ) {
        pageInfo?.let { this.pageInfo = it }
        val snapshot = renderableFeedItems(items)
        this.items.value = snapshot
        if (activeRequestIdentity == identity && !isLoading) {
            val previousIds = if (identity.page <= 1) emptySet() else requestStartFeedIds
            appendGate.onRequestSucceeded(countNewFeedItems(previousIds, snapshot))
            requestInFlight = false
            loadMoreRevision.value++
        }
        val nextSurfaceState = profileFeedSurfaceState(
            hasItems = snapshot.isNotEmpty(),
            isLoading = isLoading,
        )
        if (isLoading) {
            surfaceState.value = nextSurfaceState
            return
        }
        binding?.let(::finishRefreshIndicators)
        if (nextSurfaceState == SurfaceState.Empty) showEmpty() else showContent()
    }

    private fun deleteFeed(feedId: Long) {
        val item = currentFeedItem(feedId) ?: return
        if (item.canDelete && !item.isDeletePending) onDeleteFeed(feedId)
    }

    private fun currentFeedItem(feedId: Long): FeedItemUiModel? = items.value.firstOrNull { it.id == feedId }

    private fun showError(message: String) {
        val hasItems = items.value.isNotEmpty()
        surfaceState.value = profileFeedSurfaceState(
            hasItems = hasItems,
            isLoading = false,
            errorMessage = message,
        )
        failedPage = activeRequestIdentity?.page ?: currentPage
        requestInFlight = false
        appendGate.onRequestFailed()
        binding?.let(::finishRefreshIndicators)
        if (hasItems) {
            inlineError.value = message
        }
    }

    private fun stopCollecting() {
        collectorJob?.cancel()
        collectorJob = null
    }

    private fun showEmpty() {
        binding?.let(::finishRefreshIndicators)
        inlineError.value = null
        surfaceState.value = SurfaceState.Empty
    }

    private fun showContent() {
        binding?.let(::finishRefreshIndicators)
        inlineError.value = null
        surfaceState.value = SurfaceState.Content
    }

    private fun retryFailedPage() {
        val page = failedPage
        inlineError.value = null
        if (page > 1) {
            currentPage = page
            binding?.refreshLayout?.setLoading(true)
            requestPage(page)
        } else {
            onRefresh()
        }
    }

    private fun finishRefreshIndicators(sectionBinding: FragmentListBinding) {
        if (sectionBinding.refreshLayout.isRefreshing()) sectionBinding.refreshLayout.setRefreshing(false)
        if (sectionBinding.refreshLayout.isLoading()) sectionBinding.refreshLayout.setLoading(false)
    }
}

internal fun UserFeedViewModel.UiState.matchesProfileRequest(
    expectedQueryKey: FeedQueryKey,
    expectedIdentity: UserFeedViewModel.FeedRequestIdentity?,
): Boolean {
    val identity = identity ?: return false
    return identity == expectedIdentity && identity.queryKey == expectedQueryKey
}

internal fun profileFeedSurfaceState(
    hasItems: Boolean,
    isLoading: Boolean,
    errorMessage: String? = null,
): ProfileFeedSection.SurfaceState = when {
    hasItems -> ProfileFeedSection.SurfaceState.Content
    errorMessage != null -> ProfileFeedSection.SurfaceState.Error(errorMessage)
    isLoading -> ProfileFeedSection.SurfaceState.Loading
    else -> ProfileFeedSection.SurfaceState.Empty
}
