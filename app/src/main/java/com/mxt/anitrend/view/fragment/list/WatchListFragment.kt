package com.mxt.anitrend.view.fragment.list

import android.content.Intent
import com.mxt.anitrend.ui.preferences.observeAdultContentChanges
import android.net.Uri
import android.os.Bundle
import android.os.Parcelable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.fragment.FragmentBase
import com.mxt.anitrend.base.custom.view.container.CustomSwipeRefreshLayout
import com.mxt.anitrend.databinding.FragmentListBinding
import com.mxt.anitrend.extension.parcelableArrayList
import com.mxt.anitrend.model.entity.anilist.ExternalLink
import com.mxt.anitrend.model.entity.crunchy.Episode
import com.mxt.anitrend.navigation.model.MediaScreenParam
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.episode.EpisodeList
import com.mxt.anitrend.ui.episode.EpisodeRowUiState
import com.mxt.anitrend.ui.state.EmptyState
import com.mxt.anitrend.ui.state.ErrorState
import com.mxt.anitrend.ui.state.InlineRetrySnackbar
import com.mxt.anitrend.ui.state.LoadingState
import com.mxt.anitrend.util.CompatUtil
import com.mxt.anitrend.util.DialogUtil
import com.mxt.anitrend.util.KeyUtil

import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.util.markdown.createRouteMarkwon
import com.mxt.anitrend.viewmodel.WatchListViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel

/**
 * Created by max on 2017/11/03.
 * WatchListFragment for anime types
 */
class WatchListFragment :
    FragmentBase<Episode, WatchListViewModel.UiState>(),
    CustomSwipeRefreshLayout.OnRefreshAndLoadListener {
    private val watchListViewModel: WatchListViewModel by viewModel()
    private val settings: Settings by inject()

    private var viewBinding: FragmentListBinding? = null
    private var composeView: ComposeView? = null
    private val episodes = mutableStateOf(emptyList<EpisodeRowUiState>())
    private val episodeListState = LazyGridState()
    private var unfilteredScrollPosition: Pair<Int, Int>? = null
    private var pendingUnfilteredScrollPosition: Pair<Int, Int>? = null
    private var restoreUnfilteredScrollJob: Job? = null
    private sealed interface SurfaceState {
        data object Loading : SurfaceState
        data object Content : SurfaceState
        data class Empty(val message: String) : SurfaceState
        data class Error(val message: String) : SurfaceState
    }
    private val surfaceState = mutableStateOf<SurfaceState>(SurfaceState.Loading)
    private val inlineError = mutableStateOf<String?>(null)

    companion object {
        const val ARG_FEED_ROUTE = "navigation_watch_feed"

        @JvmStatic
        fun newInstance(
            params: Bundle,
            popular: Boolean,
        ): WatchListFragment {
            val args =
                Bundle(params).apply {
                    putBoolean(KeyUtil.arg_popular, popular)
                }
            return WatchListFragment().apply {
                arguments = args
            }
        }

        @JvmStatic
        fun newInstance(
            externalLinks: List<ExternalLink>,
            popular: Boolean,
        ): WatchListFragment {
            val args =
                Bundle().apply {
                    putParcelableArrayList(
                        KeyUtil.arg_list_model,
                        ArrayList<Parcelable>(externalLinks),
                    )
                    putBoolean(KeyUtil.arg_popular, popular)
                }
            return WatchListFragment().apply {
                arguments = args
            }
        }

        /**
         * The airing feed route has no media parameter and resolves to id 0 /
         * null type. Media-specific producers retain arg_id / arg_mediaType for
         * this compatibility reader.
         */
        fun fromBundle(bundle: Bundle?): MediaScreenParam? = resolve(
            legacyId = bundle?.getLong(KeyUtil.arg_id) ?: 0L,
            legacyType = bundle?.getString(KeyUtil.arg_mediaType),
        )

        @VisibleForTesting
        internal fun resolve(legacyId: Long, legacyType: String?): MediaScreenParam = MediaScreenParam(mediaId = legacyId, mediaType = legacyType)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        observeAdultContentChanges(::onRefresh)
        val args = arguments
        val mediaIdentity = fromBundle(args)
        watchListViewModel.configure(
            mediaId = mediaIdentity?.mediaId ?: 0L,
            mediaType = mediaIdentity?.mediaType,
            isPopular = args?.getBoolean(KeyUtil.arg_popular) ?: false,
            isFeedRoute = args?.getBoolean(ARG_FEED_ROUTE) == true,
            externalLinks = args?.parcelableArrayList(KeyUtil.arg_list_model),
        )
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val binding = FragmentListBinding.inflate(inflater, container, false)
        viewBinding = binding
        binding.refreshLayout.setOnRefreshAndLoadListener(this)
        // RSS episodes have no paginated endpoint; only pull-to-refresh is supported.
        binding.refreshLayout.setPermitLoad(false)
        activity?.let { CompatUtil.configureSwipeRefreshLayout(binding.refreshLayout, it) }
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        val host = requireNotNull(viewBinding).container.apply {
            // Preserve the legacy series-image action target for the row dialog.
            id = R.id.series_image
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                    Box(Modifier.fillMaxSize()) {
                        when (val state = surfaceState.value) {
                            SurfaceState.Loading -> LoadingState(Modifier.fillMaxSize())
                            SurfaceState.Content -> {
                                val error = inlineError.value
                                if (error == null) {
                                    EpisodeList(
                                        items = episodes.value,
                                        listState = episodeListState,
                                        onEpisodeClick = ::dispatchEpisodeClick,
                                        onEpisodeLongClick = {},
                                    )
                                } else {
                                    Column(Modifier.fillMaxSize()) {
                                        Box(Modifier.weight(1f)) {
                                            EpisodeList(
                                                items = episodes.value,
                                                listState = episodeListState,
                                                onEpisodeClick = ::dispatchEpisodeClick,
                                                onEpisodeLongClick = {},
                                            )
                                        }
                                        InlineRetrySnackbar(
                                            message = error,
                                            onRetry = ::retryFailedRequest,
                                            modifier = Modifier.fillMaxWidth().padding(8.dp),
                                        )
                                    }
                                }
                            }
                            is SurfaceState.Empty ->
                                EmptyState(
                                    title = state.message,
                                    actionLabel = stringResource(R.string.try_again),
                                    onAction = ::retryFailedRequest,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            is SurfaceState.Error ->
                                ErrorState(
                                    message = state.message,
                                    onRetry = ::retryFailedRequest,
                                    modifier = Modifier.fillMaxSize(),
                                )
                        }
                    }
                }
            }
        }
        composeView = host
        val refreshLayout = requireNotNull(viewBinding).refreshLayout
        refreshLayout.scrollBoundary = { direction ->
            if (direction < 0) episodeListState.canScrollBackward else episodeListState.canScrollForward
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                watchListViewModel.state.collect { state -> onChanged(state) }
            }
        }
    }

    override fun onDestroyView() {
        viewBinding?.apply {
            refreshLayout.scrollBoundary = null
            container.disposeComposition()
        }
        super.onDestroyView()
        composeView = null
        viewBinding = null
    }

    private fun dispatchEpisodeClick(index: Int) {
        val host = context ?: return
        if (composeView?.id != R.id.series_image) return
        val episode = watchListViewModel.episodeActionAt(index) ?: return
        DialogUtil.createMessage(
            context = host,
            title = episode.title,
            content = episode.description + "<br/><br/>" + (episode.copyright ?: ""),
            markwon = createRouteMarkwon(host),
            positive = R.string.Watch,
            negative = R.string.Dismiss,
            neutral = R.string.action_search,
            onPositive = {
                if (episode.link != null) {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(episode.link))
                    startActivity(intent)
                } else {
                    Toast.makeText(host, R.string.text_premium_show, Toast.LENGTH_SHORT).show()
                }
            },
            onNegative = {},
            onNeutral = {},
        )
    }

    override fun onChanged(value: WatchListViewModel.UiState?) {
        when (value) {
            null, is WatchListViewModel.UiState.Loading -> {
                if (!watchListViewModel.hasContent()) {
                    episodes.value = emptyList()
                    showLoading()
                }
            }
            is WatchListViewModel.UiState.Content -> {
                episodes.value = value.rows
                val pendingPosition = pendingUnfilteredScrollPosition
                if (pendingPosition != null && value.rows.isNotEmpty() && value.rows.size == value.sourceCount) {
                    val expectedCount = value.sourceCount
                    restoreUnfilteredScrollJob?.cancel()
                    restoreUnfilteredScrollJob = viewLifecycleOwner.lifecycleScope.launch {
                        snapshotFlow { episodeListState.layoutInfo.totalItemsCount }.first { it == expectedCount }
                        episodeListState.scrollToItem(pendingPosition.first, pendingPosition.second)
                        if (pendingUnfilteredScrollPosition == pendingPosition) {
                            pendingUnfilteredScrollPosition = null
                        }
                    }
                }
                clearProgressIndicators()
                if (value.rows.isNotEmpty()) {
                    showContent()
                } else {
                    showEmpty(getString(R.string.layout_empty_response))
                }
            }
            is WatchListViewModel.UiState.Empty -> {
                val message =
                    when (value.reason) {
                        WatchListViewModel.EmptyReason.NO_EPISODES -> getString(R.string.layout_empty_response)
                        WatchListViewModel.EmptyReason.MISSING_EPISODE_LINKS -> getString(R.string.waring_missing_episode_links)
                    }
                showEmpty(message)
            }
            is WatchListViewModel.UiState.Error -> showError(value.message ?: getString(R.string.layout_empty_response))
        }
    }

    /** The ViewModel's source RSS snapshot, not its filtered projection, owns content-on-return. */
    private fun hasContent(): Boolean = watchListViewModel.hasContent()

    /** Called by the toolbar filter bridge; query state and row projection live in the ViewModel. */
    fun applySearchQuery(searchQuery: String?) {
        if (searchQuery.isNullOrEmpty()) {
            unfilteredScrollPosition?.let {
                pendingUnfilteredScrollPosition = it
                unfilteredScrollPosition = null
            }
        } else if (unfilteredScrollPosition == null) {
            restoreUnfilteredScrollJob?.cancel()
            restoreUnfilteredScrollJob = null
            unfilteredScrollPosition =
                pendingUnfilteredScrollPosition
                    ?: (episodeListState.firstVisibleItemIndex to episodeListState.firstVisibleItemScrollOffset)
            pendingUnfilteredScrollPosition = null
        }
        watchListViewModel.onSearchQueryChanged(searchQuery)
    }

    override fun onStart() {
        super.onStart()
        if (hasContent()) {
            watchListViewModel.restoreContent()
            updateUI()
        } else {
            showLoading()
            makeRequest()
        }
    }

    override fun updateUI() {
        onChanged(watchListViewModel.state.value)
    }

    override fun makeRequest() {
        watchListViewModel.refresh()
    }

    override fun onRefresh() {
        inlineError.value = null
        showLoading()
        watchListViewModel.refresh()
    }

    // The custom container requires this callback, but bottom-loading is disabled for RSS.
    override fun onLoad() = Unit

    override fun showError(error: String) {
        super.showError(error)
        clearProgressIndicators()
        if (episodes.value.isEmpty()) {
            surfaceState.value = SurfaceState.Error(error)
        } else {
            surfaceState.value = SurfaceState.Content
            inlineError.value = error
        }
    }

    override fun showEmpty(message: String) {
        super.showEmpty(message)
        clearProgressIndicators()
        inlineError.value = null
        surfaceState.value = SurfaceState.Empty(message)
    }

    private fun showLoading() {
        if (episodes.value.isEmpty()) {
            inlineError.value = null
            surfaceState.value = SurfaceState.Loading
        }
    }

    private fun showContent() {
        inlineError.value = null
        surfaceState.value = SurfaceState.Content
    }

    private fun retryFailedRequest() {
        inlineError.value = null
        onRefresh()
    }
    private fun clearProgressIndicators() {
        val refreshLayout = viewBinding?.refreshLayout ?: return
        if (refreshLayout.isRefreshing()) {
            refreshLayout.setRefreshing(false)
        } else if (refreshLayout.isLoading()) {
            refreshLayout.setLoading(false)
        }
    }
}
