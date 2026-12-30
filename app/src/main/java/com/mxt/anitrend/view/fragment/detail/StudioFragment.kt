package com.mxt.anitrend.view.fragment.detail

import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.fragment.FragmentBaseList
import com.mxt.anitrend.base.custom.view.widget.FavouriteToolbarWidget
import com.mxt.anitrend.base.custom.view.widget.FavouriteWidgetRenderState
import com.mxt.anitrend.data.DatabaseHelper
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.model.entity.container.body.ConnectionContainer
import com.mxt.anitrend.model.entity.container.body.PageContainer
import com.mxt.anitrend.navigation.extension.navigateToMedia
import com.mxt.anitrend.navigation.extension.screenParam
import com.mxt.anitrend.navigation.model.MediaScreenParam
import com.mxt.anitrend.navigation.model.StudioScreenParam
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.format.EnumLabels
import com.mxt.anitrend.ui.media.ManualGridAppendGate
import com.mxt.anitrend.ui.media.MediaSeriesGrid
import com.mxt.anitrend.ui.media.appendMediaSeriesPage
import com.mxt.anitrend.ui.mediasearch.MediaSeriesCardUiState
import com.mxt.anitrend.ui.state.LoadingState
import com.mxt.anitrend.ui.state.ErrorState
import com.mxt.anitrend.util.CompatUtil
import com.mxt.anitrend.util.DialogUtil
import com.mxt.anitrend.util.KeyUtil

import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.util.graphql.GraphUtil
import com.mxt.anitrend.util.media.MediaActionUtil
import com.mxt.anitrend.viewmodel.StudioMediaViewModel
import com.mxt.anitrend.viewmodel.StudioViewModel
import java.util.Locale
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel

/**
 * Unified Studio destination.
 *
 * The former Activity and its hosted media section are one logical screen, so
 * this Fragment owns the studio identity, metadata, media list,
 * toolbar actions, and pagination state without a child FragmentManager.
 */
@Suppress("TooManyFunctions") // Lifecycle, navigation, and studio list responsibilities stay centralized.
class StudioFragment : FragmentBaseList<MediaBase, ConnectionContainer<PageContainer<MediaBase>>>() {

    private var studioId: Long = 0
    private var model: com.mxt.anitrend.domain.model.StudioRecord? = null
    private var favouriteWidget: FavouriteToolbarWidget? = null

    private val mediaGridState = LazyGridState()
    private val mediaAppendGate = ManualGridAppendGate()
    private val mediaItems = mutableStateOf(emptyList<MediaSeriesCardUiState>(), referentialEqualityPolicy())
    private var mediaLoading = false
    private var lastMediaState: StudioMediaViewModel.UiState? = null
    private val studioState = mutableStateOf<StudioViewModel.UiState>(StudioViewModel.UiState.Loading)
    private val settings: Settings by inject()
    private val databaseHelper: DatabaseHelper by inject()
    private val studioViewModel: StudioViewModel by viewModel()
    private val mediaViewModel: StudioMediaViewModel by viewModel()

    /** Argument helpers for the studio destination. */
    companion object {
        /** Reads the studio identity from typed or legacy arguments. */
        fun fromBundle(bundle: Bundle?): StudioScreenParam? = resolve(
            typed = bundle?.screenParam<StudioScreenParam>(),
            legacyId = bundle?.getLong(KeyUtil.arg_id) ?: 0L,
        )

        @VisibleForTesting
        internal fun resolve(typed: StudioScreenParam?, legacyId: Long): StudioScreenParam? {
            typed?.let { param ->
                if (param.studioId > 0) return param
            }
            return legacyId.takeIf { it > 0 }?.let(::StudioScreenParam)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        studioId = fromBundle(arguments)?.studioId ?: 0L
        mColumnSize = R.integer.grid_giphy_x3
        isPager = true
        isFilterableEnabled = true
        setInflateMenu(R.menu.custom_menu)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        listComposeView.setContent {
            AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                    StudioHeader(
                        state = studioState.value,
                        retryEnabled = studioId > 0L,
                        onRetry = { studioViewModel.load(studioId) },
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        ListSurfaceContent {
                            MediaSeriesGrid(
                                items = mediaItems.value,
                                modifier = Modifier.fillMaxSize(),
                                listState = mediaGridState,
                                columnsResource = mColumnSize,
                                onMediaClick = ::openMedia,
                                onMediaLongClick = ::openManage,
                                onLoadMore = ::onGridLoadMore,
                            )
                        }
                    }
                }
            }
        }
        swipeRefreshLayout.scrollBoundary = { direction ->
            if (direction < 0) mediaGridState.canScrollBackward else mediaGridState.canScrollForward
        }
        setSwipeRefreshLayoutEnabled(false)
        observeStudio()
        observeMedia()
    }

    override fun onStart() {
        super.onStart()
        if (mediaItems.value.isEmpty()) {
            onRefresh()
        } else {
            updateUI()
        }
    }

    private fun observeStudio() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    studioViewModel.state.collect { state ->
                        when (state) {
                            is StudioViewModel.UiState.Loading -> studioState.value = state
                            is StudioViewModel.UiState.Success -> {
                                model = state.studio
                                studioState.value = state
                            }
                            is StudioViewModel.UiState.Error -> studioState.value = state
                        }
                    }
                }
                launch {
                    combine(
                        studioViewModel.favouriteFlag,
                        studioViewModel.favouriteLoading,
                    ) { flag, loading ->
                        FavouriteWidgetRenderState.fromFlag(
                            flag = flag,
                            fallbackIsFavourite = model?.isFavourite ?: false,
                            isLoading = loading,
                        )
                    }.collect { renderState ->
                        favouriteWidget?.render(renderState)
                    }
                }
            }
        }
    }

    private fun observeMedia() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                mediaViewModel.state.collect { state ->
                    if (state === lastMediaState) return@collect
                    lastMediaState = state
                    when (state) {
                        is StudioMediaViewModel.UiState.Loading -> {
                            mediaLoading = true
                            showLoading()
                        }
                        is StudioMediaViewModel.UiState.Success -> {
                            mediaLoading = false
                            if (!state.container.isEmpty) {
                                val pageContainer = state.container.connection
                                if (pageContainer.hasPageInfo()) {
                                    pageState.setPageInfo(pageContainer.pageInfo)
                                }
                                renderMediaPage(pageContainer.pageData)
                            } else {
                                renderMediaPage(emptyList())
                            }
                        }
                        is StudioMediaViewModel.UiState.Error -> {
                            mediaLoading = false
                            mediaAppendGate.onRequestFailed()
                            showError(state.message)
                        }
                    }
                }
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        super.onCreateOptionsMenu(menu, inflater)
        menu.findItem(R.id.action_genre)?.isVisible = false
        menu.findItem(R.id.action_tag)?.isVisible = false
        menu.findItem(R.id.action_type)?.isVisible = false
        menu.findItem(R.id.action_year)?.isVisible = false
        menu.findItem(R.id.action_status)?.isVisible = false

        val isAuth = studioViewModel.isAuthenticated()
        menu.findItem(R.id.action_favourite)?.isVisible = isAuth
        if (isAuth) {
            favouriteWidget = menu.findItem(R.id.action_favourite)?.actionView as? FavouriteToolbarWidget
            favouriteWidget?.setTheme(settings.theme)
            if (favouriteWidget == null) {
                menu.findItem(R.id.action_favourite)?.isVisible = false
            } else {
                favouriteWidget?.setOnToggleAction {
                    studioViewModel.toggleFavouriteStudio(studioId)
                }
                renderFavouriteWidget()
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        val context = context ?: return super.onOptionsItemSelected(item)
        when (item.itemId) {
            R.id.action_sort -> {
                val mediaSortTypes = KeyUtil.MediaSortType
                DialogUtil.createSelection(
                    context = requireActivity(),
                    title = R.string.app_filter_sort,
                    selectedIndex = CompatUtil.getIndexOf(mediaSortTypes, settings.mediaSort),
                    selectableItems = mediaSortTypes.map { value ->
                        requireActivity().getString(EnumLabels.sort(value) ?: EnumLabels.unknown)
                    },
                    onPositive = { index ->
                        settings.mediaSort = mediaSortTypes.getOrNull(index) ?: settings.mediaSort
                    },
                )
                return true
            }
            R.id.action_order -> {
                val sortOrders = arrayOf(KeyUtil.ASC, KeyUtil.DESC)
                DialogUtil.createSelection(
                    context = requireActivity(),
                    title = R.string.app_filter_order,
                    selectedIndex = CompatUtil.getIndexOf(sortOrders, settings.sortOrder),
                    selectableItems = CompatUtil.getStringList(requireActivity(), R.array.order_by_types),
                    onPositive = { index ->
                        settings.saveSortOrder(sortOrders.getOrNull(index) ?: settings.sortOrder)
                    },
                )
                return true
            }
            R.id.action_share -> {
                val current = model
                if (current != null) {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        putExtra(
                            Intent.EXTRA_TEXT,
                            String.format(Locale.getDefault(), "%s - %s", current.name, current.siteUrl),
                        )
                        type = "text/plain"
                    }
                    startActivity(Intent.createChooser(intent, getString(R.string.abc_shareactionprovider_share_with)))
                } else {
                    Toast.makeText(context, R.string.text_activity_loading, Toast.LENGTH_SHORT).show()
                }
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    private fun renderFavouriteWidget() {
        favouriteWidget?.render(
            FavouriteWidgetRenderState.fromFlag(
                flag = studioViewModel.favouriteFlag.value,
                fallbackIsFavourite = model?.isFavourite ?: false,
                isLoading = studioViewModel.favouriteLoading.value,
            ),
        )
    }

    override fun updateUI() {
        setSwipeRefreshLayoutEnabled(false)
        showContent()
        if (swipeRefreshLayout.isRefreshing()) {
            swipeRefreshLayout.setRefreshing(false)
        } else if (swipeRefreshLayout.isLoading()) {
            swipeRefreshLayout.setLoading(false)
        }
    }

    override fun makeRequest() {
        if (studioId <= 0) {
            mediaLoading = false
            showError(getString(R.string.text_error_request))
            return
        }
        mediaAppendGate.onRequestStarted()
        mediaLoading = true
        mediaViewModel.load(
            studioId = studioId,
            page = pageState.currentPage,
            perPage = KeyUtil.PAGING_LIMIT,
            sort = settings.mediaSort + settings.sortOrder,
        )
    }

    private fun renderMediaPage(content: List<MediaBase>?) {
        val scoreFormat = if (settings.isAuthenticated) databaseHelper.currentUser?.mediaListOptions?.scoreFormat else null
        val mapped = content.orEmpty().map { MediaSeriesCardUiState.from(requireContext(), it, scoreFormat) }
        if (mapped.isEmpty()) {
            if (pageState.currentPage <= 1) {
                clearListContent()
                mediaItems.value = emptyList()
            }
            mediaAppendGate.onRequestSucceeded(itemsInPage = 0)
            setLimitReached()
            showEmpty(getString(R.string.layout_empty_response))
            return
        }
        val previous = if (pageState.currentPage <= 1) emptyList() else mediaItems.value
        val next = appendMediaSeriesPage(previous, mapped)
        mediaItems.value = next
        mediaAppendGate.onRequestSucceeded(itemsInPage = next.size - previous.size)
        updateUI()
    }

    private fun onGridLoadMore() {
        if (
            mediaLoading ||
            !mediaAppendGate.canRequestNextPage ||
            pageState.getPageInfo()?.hasNextPage() == false
        ) {
            return
        }
        mediaLoading = true
        pageState.currentPage++
        pageState.currentOffset += KeyUtil.PAGING_LIMIT
        swipeRefreshLayout.setLoading(true)
        makeRequest()
    }

    private fun openMedia(item: MediaSeriesCardUiState) {
        navigateToMedia(MediaScreenParam(item.id, item.renderModel.mediaType))
    }

    private fun openManage(item: MediaSeriesCardUiState) {
        openManage(item.id)
    }

    private fun openManage(mediaId: Long) {
        if (settings.isAuthenticated) {
            val host = activity ?: return
            mediaActionUtil = MediaActionUtil.Builder().setId(mediaId).build(host)
            mediaActionUtil.startSeriesAction()
        } else {
            context?.let {
                Toast.makeText(it, R.string.info_login_req, Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onChanged(value: ConnectionContainer<PageContainer<MediaBase>>?) = Unit

    override fun onSharedPreferenceChanged(
        sharedPreferences: SharedPreferences,
        key: String?,
    ) {
        if (key != null && isFilterableEnabled && GraphUtil.isKeyFilter(key)) {
            clearListContent()
            mediaItems.value = emptyList()
            onRefresh()
        }
    }

    override fun onResume() {
        super.onResume()
        if (studioId > 0) {
            studioViewModel.load(studioId)
        } else {
            studioState.value = StudioViewModel.UiState.Error(getString(R.string.text_error_request))
        }
    }

    override fun onDestroyView() {
        swipeRefreshLayout.scrollBoundary = null

        favouriteWidget?.setOnToggleAction(null)
        favouriteWidget = null
        super.onDestroyView()
    }
}

@Composable
private fun StudioHeader(
    state: StudioViewModel.UiState,
    retryEnabled: Boolean,
    onRetry: () -> Unit,
) {
    when (state) {
        StudioViewModel.UiState.Loading -> LoadingState(
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth(0.68f).height(24.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.extraSmall),
                    )
                    Box(
                        modifier = Modifier.fillMaxWidth(0.42f).height(16.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.extraSmall),
                    )
                }
            },
        )
        is StudioViewModel.UiState.Error -> if (retryEnabled) {
            ErrorState(
                message = state.message,
                onRetry = onRetry,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            Text(
                text = state.message,
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        is StudioViewModel.UiState.Success -> Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = state.studio.name,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                state.studio.isAnimationStudio?.let { isAnimationStudio ->
                    Text(
                        text = stringResource(
                            if (isAnimationStudio) R.string.label_studio_animation else R.string.label_studio_other_company,
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                state.studio.siteUrl?.takeIf(String::isNotBlank)?.let { url ->
                    SelectionContainer {
                        Text(
                            text = url,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
