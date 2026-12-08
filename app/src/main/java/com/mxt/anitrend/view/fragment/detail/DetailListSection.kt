package com.mxt.anitrend.view.fragment.detail

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.grid.LazyGridState
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.view.container.CustomSwipeRefreshLayout
import com.mxt.anitrend.databinding.FragmentDetailListSectionBinding
import com.mxt.anitrend.model.entity.container.attribute.PageInfo
import com.mxt.anitrend.ui.detail.DetailGridRow
import com.mxt.anitrend.ui.detail.DetailGridScrollPosition
import com.mxt.anitrend.ui.detail.DetailListGrid
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.media.ManualGridAppendGate
import com.mxt.anitrend.ui.state.EmptyState
import com.mxt.anitrend.ui.state.ErrorState
import com.mxt.anitrend.ui.state.InlineRetrySnackbar
import com.mxt.anitrend.ui.state.LoadingState

/** View-only Compose grid controller for grouped detail destination sections. */
@Suppress("TooManyFunctions")
class DetailListSection(
    private val onLoadPage: (Int) -> Unit,
) : CustomSwipeRefreshLayout.OnRefreshAndLoadListener {

    private var binding: FragmentDetailListSectionBinding? = null
    private val gridState = LazyGridState()
    private val rows = mutableStateOf<List<DetailGridRow>>(emptyList(), referentialEqualityPolicy())
    private val pendingScrollPosition = mutableStateOf<DetailGridScrollPosition?>(null)
    private var restoredScrollPosition: DetailGridScrollPosition? = null
    private var appliedScrollPosition: DetailGridScrollPosition? = null
    private val appendGate = ManualGridAppendGate()
    private var pageInfo: PageInfo? = null
    private var hasLoaded = false
    private var currentPage = 1
    private var lastEmissionIdentity: Any? = null
    private var lastRequestFailed = false
    private var hasSettledUnproductivePage = false

    private var hasSectionState = false
    private var isRequestInFlight = false

    private sealed interface SurfaceState {
        data object Loading : SurfaceState
        data object Content : SurfaceState
        data object Empty : SurfaceState
        data class Error(val message: String) : SurfaceState
    }

    private val surfaceState = mutableStateOf<SurfaceState>(SurfaceState.Loading)
    private val inlineError = mutableStateOf<String?>(null)

    /** Inflates the Compose grid and binds refresh/load gestures to its scroll state. */
    fun createView(inflater: LayoutInflater, container: ViewGroup?): View {
        val sectionBinding = FragmentDetailListSectionBinding.inflate(inflater, container, false)
        binding = sectionBinding
        val composeHost: ComposeView = sectionBinding.container
        composeHost.setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed,
        )
        sectionBinding.refreshLayout.setOnRefreshAndLoadListener(this)
        sectionBinding.refreshLayout.setPermitLoad(false)
        sectionBinding.refreshLayout.scrollBoundary = { direction ->
            when (direction) {
                -1 -> gridState.canScrollBackward
                1 -> gridState.canScrollForward
                else -> false
            }
        }
        composeHost.setContent {
            AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                Box(Modifier.fillMaxSize().nestedScroll(rememberNestedScrollInteropConnection())) {
                    when (val state = surfaceState.value) {
                        SurfaceState.Loading -> LoadingState(Modifier.fillMaxSize())
                        SurfaceState.Content -> {
                            val error = inlineError.value
                            if (error == null) {
                                DetailListGrid(
                                    rows = rows.value,
                                    gridState = gridState,
                                    callbackTarget = composeHost,
                                    onLoadMore = ::onLoad,
                                    pendingScrollPosition = pendingScrollPosition.value,
                                    canRestoreScrollPosition = canRestoreScrollPosition(),
                                    onScrollPositionRestored = ::onScrollPositionRestored,
                                )
                            } else {
                                Column(Modifier.fillMaxSize()) {
                                    Box(Modifier.weight(1f)) {
                                        DetailListGrid(
                                            rows = rows.value,
                                            gridState = gridState,
                                            callbackTarget = composeHost,
                                            onLoadMore = ::onLoad,
                                            pendingScrollPosition = pendingScrollPosition.value,
                                            canRestoreScrollPosition = canRestoreScrollPosition(),
                                            onScrollPositionRestored = ::onScrollPositionRestored,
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
        return sectionBinding.root
    }

    /** Activates the section, loading its first page when needed. */
    fun select() {
        if (!hasSectionState) {
            showLoading()
            onRefresh()
        } else if (isRequestInFlight) {
            if (rows.value.isEmpty()) showLoading() else showContent()
        } else if (lastRequestFailed) {
            if (rows.value.isNotEmpty()) showContent()
        } else if (hasLoaded && rows.value.isEmpty()) {
            showContentOrEmpty(isEmpty = true)
        } else if (rows.value.isNotEmpty()) {
            showContent()
        }
    }

    /** Rebinds a query-scoped ViewModel snapshot before the section is activated. */
    internal fun bindQueryState(
        items: List<DetailGridRow>,
        pageInfo: PageInfo?,
        currentPage: Int,
        hasLoaded: Boolean,
        isLoading: Boolean,
        errorMessage: String?,
        canRequestNextPage: Boolean,
        emissionIdentity: Any,
    ) {
        this.currentPage = currentPage.coerceAtLeast(1)
        this.pageInfo = pageInfo
        rows.value = items
        this.hasLoaded = hasLoaded
        hasSectionState = true
        isRequestInFlight = isLoading
        lastRequestFailed = errorMessage != null
        lastEmissionIdentity = emissionIdentity
        hasSettledUnproductivePage =
            hasLoaded &&
            !canRequestNextPage &&
            pageInfo?.hasNextPage() == true &&
            !isLoading &&
            errorMessage == null
        binding?.let(::finishRefreshIndicators)

        when {
            errorMessage != null -> renderError(errorMessage)
            isLoading -> {
                appendGate.onRequestStarted()
                if (rows.value.isEmpty()) {
                    surfaceState.value = SurfaceState.Loading
                    binding?.refreshLayout?.setRefreshing(true)
                } else {
                    showContent()
                    if (this.currentPage == 1) {
                        binding?.refreshLayout?.setRefreshing(true)
                    } else {
                        binding?.refreshLayout?.setLoading(true)
                    }
                }
            }
            else -> {
                appendGate.onRequestSucceeded(if (canRequestNextPage) 1 else 0)
                showContentOrEmpty(rows.value.isEmpty())
            }
        }
    }

    /** Drops section-local rows and paging mirrors when its effective query changes. */
    internal fun resetForQuery() {
        restoredScrollPosition = null
        appliedScrollPosition = null
        binding?.let(::finishRefreshIndicators)
        rows.value = emptyList()
        pageInfo = null
        hasLoaded = false
        hasSectionState = false
        isRequestInFlight = false
        currentPage = 1
        lastEmissionIdentity = null
        lastRequestFailed = false
        hasSettledUnproductivePage = false
        inlineError.value = null
        pendingScrollPosition.value = DetailGridScrollPosition(0, 0)
        appendGate.onRequestStarted()
        surfaceState.value = SurfaceState.Loading
    }

    /** Requests a refresh of the current list page. */
    fun refresh() {
        onRefresh()
    }

    /** Shows the list loading state. */
    fun renderLoading() {
        showLoading()
        isRequestInFlight = true
    }

    /** Replaces the rendered state with an already accumulated full snapshot. */
    internal fun renderSnapshot(
        items: List<DetailGridRow>,
        pageInfo: PageInfo?,
        isEmpty: Boolean,
        emissionIdentity: Any,
    ) {
        val current = binding ?: return
        if (!acceptEmission(emissionIdentity)) return

        val updatedRows = items
        val addedContentCount =
            if (isEmpty) {
                0
            } else if (currentPage == 1) {
                updatedRows.count { it !is DetailGridRow.Header }
            } else {
                val oldKeys = HashSet<String>(rows.value.size)
                rows.value.forEach { oldKeys.add(it.key) }
                updatedRows.count { it !is DetailGridRow.Header && it.key !in oldKeys }
            }
        rows.value = updatedRows
        this.pageInfo = pageInfo
        hasLoaded = true
        lastRequestFailed = false
        hasSettledUnproductivePage = addedContentCount == 0
        appendGate.onRequestSucceeded(addedContentCount)
        finishRefreshIndicators(current)
        showContentOrEmpty(updatedRows.isEmpty())
        hasSectionState = true
        isRequestInFlight = false
    }

    fun renderError(message: String) {
        lastRequestFailed = true
        appendGate.onRequestFailed()
        finishRefreshIndicators(binding ?: return)
        if (rows.value.isNotEmpty()) {
            surfaceState.value = SurfaceState.Content
            inlineError.value = message
        } else {
            surfaceState.value = SurfaceState.Error(message)
        }
        hasSectionState = true
        isRequestInFlight = false
    }

    private fun onScrollPositionRestored() {
        restoredScrollPosition = pendingScrollPosition.value
        appliedScrollPosition =
            DetailGridScrollPosition(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset)
        pendingScrollPosition.value = null
    }

    /** Saves the visible-grid position into [outState] under [key]. */
    fun saveState(outState: android.os.Bundle, key: String) {
        val current = DetailGridScrollPosition(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset)
        val position =
            pendingScrollPosition.value
                ?: restoredScrollPosition?.takeIf { current == appliedScrollPosition }
                ?: current
        outState.putInt("$key.firstVisibleItemIndex", position.firstVisibleItemIndex)
        outState.putInt("$key.firstVisibleItemScrollOffset", position.firstVisibleItemScrollOffset)
    }

    /** Restores the visible-grid position from [savedState] under [key]. */
    fun restoreState(savedState: android.os.Bundle?, key: String) {
        savedState ?: return
        pendingScrollPosition.value =
            DetailGridScrollPosition(
                firstVisibleItemIndex = savedState.getInt("$key.firstVisibleItemIndex", 0),
                firstVisibleItemScrollOffset = savedState.getInt("$key.firstVisibleItemScrollOffset", 0),
            )
    }

    /** Releases the view projection; the owner rebinds its canonical snapshot on recreation. */
    fun destroyView() {
        binding?.apply {
            refreshLayout.setOnRefreshAndLoadListener(null)
            refreshLayout.scrollBoundary = null
            container.disposeComposition()
        }
        binding = null
        rows.value = emptyList()
        inlineError.value = null
        surfaceState.value = SurfaceState.Loading
        lastEmissionIdentity = null
    }

    override fun onRefresh() {
        restoredScrollPosition = null
        appliedScrollPosition = null
        currentPage = 1
        pageInfo = null
        lastEmissionIdentity = null
        lastRequestFailed = false
        hasSettledUnproductivePage = false
        inlineError.value = null
        appendGate.onRequestStarted()
        showLoading()
        onLoadPage(currentPage)
        hasSectionState = true
        isRequestInFlight = true
    }

    /** Requests the next page only after a productive prior page. */
    override fun onLoad() {
        val current = binding ?: return
        if (!hasLoaded || !appendGate.canRequestNextPage || pageInfo?.hasNextPage() != true) return

        currentPage++
        lastRequestFailed = false
        hasSettledUnproductivePage = false
        appendGate.onRequestStarted()
        current.refreshLayout.setLoading(true)
        onLoadPage(currentPage)
        hasSectionState = true
        isRequestInFlight = true
    }

    private fun acceptEmission(identity: Any): Boolean {
        if (identity === lastEmissionIdentity) return false
        lastEmissionIdentity = identity
        return true
    }

    private fun finishRefreshIndicators(current: FragmentDetailListSectionBinding) {
        if (current.refreshLayout.isRefreshing()) current.refreshLayout.setRefreshing(false)
        if (current.refreshLayout.isLoading()) current.refreshLayout.setLoading(false)
    }

    private fun showContentOrEmpty(isEmpty: Boolean) {
        inlineError.value = null
        if (isEmpty) {
            surfaceState.value = SurfaceState.Empty
        } else {
            surfaceState.value = SurfaceState.Content
        }
    }

    private fun showContent() {
        surfaceState.value = SurfaceState.Content
    }

    private fun showLoading() {
        if (rows.value.isEmpty()) surfaceState.value = SurfaceState.Loading
    }

    private fun retryFailedPage() {
        val failedPage = currentPage
        inlineError.value = null
        if (lastRequestFailed && failedPage > 1) {
            lastEmissionIdentity = null
            lastRequestFailed = false
            hasSettledUnproductivePage = false
            appendGate.onRequestStarted()
            binding?.refreshLayout?.setLoading(true)
            isRequestInFlight = true
            onLoadPage(failedPage)
        } else {
            onRefresh()
        }
    }

    private fun canRestoreScrollPosition(): Boolean {
        val position = pendingScrollPosition.value ?: return false
        return rows.value.size > position.firstVisibleItemIndex ||
            pageInfo?.hasNextPage() != true ||
            hasSettledUnproductivePage ||
            lastRequestFailed
    }
}
