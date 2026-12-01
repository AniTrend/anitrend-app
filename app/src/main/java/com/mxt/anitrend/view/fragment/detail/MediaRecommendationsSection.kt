package com.mxt.anitrend.view.fragment.detail

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewCompositionStrategy

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.paging.LoadState
import androidx.paging.CombinedLoadStates
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.view.container.CustomSwipeRefreshLayout
import com.mxt.anitrend.databinding.FragmentListBinding
import com.mxt.anitrend.domain.model.RecommendationItemUiModel
import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.media.RecommendationGrid
import com.mxt.anitrend.ui.paging.PagingLoadStateRenderer
import com.mxt.anitrend.ui.state.EmptyState
import com.mxt.anitrend.ui.state.ErrorState
import com.mxt.anitrend.ui.state.InlineRetrySnackbar
import com.mxt.anitrend.ui.state.LoadingState
import com.mxt.anitrend.viewmodel.MediaRecommendationsViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job

/** View-only Paging 3 recommendation section with direct Compose item rendering. */
@Suppress("LongParameterList", "TooManyFunctions")
class MediaRecommendationsSection(
    private val context: Context,
    private val viewModel: MediaRecommendationsViewModel,
    private val mediaId: Long,
    private val mediaType: String?,
    private val isAdultContent: Boolean,
    private val scoreFormat: String?,
    private val onOpenMedia: (View, RecommendationItemUiModel) -> Unit,
    private val onLongPressMedia: (View, RecommendationItemUiModel) -> Boolean,
) : CustomSwipeRefreshLayout.OnRefreshAndLoadListener {
    private data class PagingSnapshot(val loadStates: CombinedLoadStates, val itemCount: Int)

    private var binding: FragmentListBinding? = null
    private var collectionJob: Job? = null
    private val selected = mutableStateOf(false)
    private val refreshSignal = mutableStateOf(0)
    private val paging = MutableStateFlow<PagingSnapshot?>(null)
    private val listState = LazyGridState()
    private val pagingRetry = mutableStateOf<(() -> Unit)?>(null)
    private sealed interface SurfaceState {
        data object Loading : SurfaceState
        data object Content : SurfaceState
        data class Empty(val message: String) : SurfaceState
        data class Error(val message: String) : SurfaceState
    }
    private val surfaceState = mutableStateOf<SurfaceState>(SurfaceState.Loading)
    private val inlineError = mutableStateOf<String?>(null)
    fun createView(inflater: LayoutInflater, container: ViewGroup?): View {
        val content = FragmentListBinding.inflate(inflater, container, false)
        binding = content
        content.refreshLayout.setPermitLoad(false)
        content.refreshLayout.setOnRefreshAndLoadListener(this)
        content.refreshLayout.scrollBoundary = { direction ->
            if (direction < 0) listState.canScrollBackward else listState.canScrollForward
        }
        content.container.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        content.container.setContent {
            if (selected.value) {
                val items = viewModel.pagingDataFlow.collectAsLazyPagingItems()
                LaunchedEffect(refreshSignal.value) {
                    if (refreshSignal.value > 0) {
                        refreshSignal.value = 0
                        items.refresh()
                    }
                }
                LaunchedEffect(items) {
                    pagingRetry.value = { items.retry() }
                    snapshotFlow { PagingSnapshot(items.loadState, items.itemCount) }
                        .collect { paging.value = it }
                }
                AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                    Box(Modifier.fillMaxSize()) {
                        when (val state = surfaceState.value) {
                            SurfaceState.Loading -> LoadingState(Modifier.fillMaxSize())
                            SurfaceState.Content -> {
                                val error = inlineError.value
                                if (error == null) {
                                    RecommendationGrid(
                                        items = items,
                                        listState = listState,
                                        scoreFormat = scoreFormat,
                                        onOpenMedia = { onOpenMedia(content.container, it) },
                                        onLongPressMedia = { onLongPressMedia(content.container, it) },
                                    )
                                } else {
                                    Column(Modifier.fillMaxSize()) {
                                        Box(Modifier.weight(1f)) {
                                            RecommendationGrid(
                                                items = items,
                                                listState = listState,
                                                scoreFormat = scoreFormat,
                                                onOpenMedia = { onOpenMedia(content.container, it) },
                                                onLongPressMedia = { onLongPressMedia(content.container, it) },
                                            )
                                        }
                                        InlineRetrySnackbar(
                                            message = error,
                                            onRetry = ::onRefresh,
                                            modifier = Modifier.fillMaxWidth().padding(8.dp),
                                        )
                                    }
                                }
                            }
                            is SurfaceState.Empty ->
                                EmptyState(
                                    title = state.message,
                                    actionLabel = context.getString(R.string.try_again),
                                    onAction = ::onRefresh,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            is SurfaceState.Error ->
                                ErrorState(
                                    message = state.message,
                                    onRetry = ::onRefresh,
                                    modifier = Modifier.fillMaxSize(),
                                )
                        }
                    }
                }
            }
        }
        return content.root
    }

    fun start(owner: LifecycleOwner) {
        collectionJob?.cancel()
        collectionJob = owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                paging.collect { snapshot ->
                    if (selected.value && snapshot != null) render(snapshot)
                }
            }
        }
    }

    fun select() {
        if (!selected.value) {
            val type = mediaType?.let { runCatching { MediaType.valueOf(it) }.getOrNull() }
            viewModel.load(mediaId, type, if (isAdultContent) null else false)
            selected.value = true
        }
        paging.value?.let(::render) ?: run {
            surfaceState.value = SurfaceState.Loading
        }
    }

    private fun render(snapshot: PagingSnapshot) {
        if (binding == null) return
        PagingLoadStateRenderer(
            itemCount = { snapshot.itemCount },
            callbacks = PagingLoadStateRenderer.Callbacks(
                showLoading = { surfaceState.value = SurfaceState.Loading },
                showContent = {
                    inlineError.value = null
                    surfaceState.value = SurfaceState.Content
                },
                showError = ::showError,
                showEmpty = ::showEmpty,
                stopRefreshIndicators = ::stopRefreshIndicators,
                messages = PagingLoadStateRenderer.Callbacks.Messages(
                    errorMessage = { context.getString(R.string.text_error_request) },
                    emptyMessage = { context.getString(R.string.layout_empty_response) },
                ),
            ),
        ).render(snapshot.loadStates)
    }

    override fun onRefresh() {
        if (paging.value?.loadStates?.refresh is LoadState.Error) {
            pagingRetry.value?.invoke()
        } else {
            refreshSignal.value++
        }
    }

    override fun onLoad() = Unit

    private fun showError(message: String) {
        stopRefreshIndicators()
        if ((paging.value?.itemCount ?: 0) > 0) {
            surfaceState.value = SurfaceState.Content
            inlineError.value = message
        } else {
            surfaceState.value = SurfaceState.Error(message)
        }
    }

    private fun showEmpty(message: String) {
        stopRefreshIndicators()
        inlineError.value = null
        surfaceState.value = SurfaceState.Empty(message)
    }

    private fun stopRefreshIndicators() {
        binding?.refreshLayout?.setRefreshing(false)
        binding?.refreshLayout?.setLoading(false)
    }

    fun destroyView() {
        collectionJob?.cancel()
        collectionJob = null
        binding?.apply {
            refreshLayout.scrollBoundary = null
            container.disposeComposition()
        }
        binding = null
        selected.value = false
        paging.value = null
        pagingRetry.value = null
        inlineError.value = null
    }
}
