package com.mxt.anitrend.view.fragment.list

import android.content.SharedPreferences
import android.os.Bundle
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.fragment.FragmentBaseList
import com.mxt.anitrend.data.DatabaseHelper
import com.mxt.anitrend.extension.parcelable
import com.mxt.anitrend.navigation.extension.NavigationArgs
import com.mxt.anitrend.navigation.extension.navigateToMedia
import com.mxt.anitrend.navigation.model.MediaScreenParam
import com.mxt.anitrend.model.entity.anilist.Genre
import com.mxt.anitrend.model.entity.anilist.MediaTag
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.model.entity.container.body.PageContainer
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.format.EnumLabels
import com.mxt.anitrend.ui.media.ManualGridAppendGate
import com.mxt.anitrend.ui.mediabrowse.MediaBrowseGrid
import com.mxt.anitrend.ui.preferences.observeAdultContentChanges
import com.mxt.anitrend.ui.state.EmptyState
import com.mxt.anitrend.util.CompatUtil
import com.mxt.anitrend.util.KeyUtil

import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.util.collection.GenreTagUtil
import com.mxt.anitrend.util.date.DateUtil
import com.mxt.anitrend.util.graphql.GraphUtil
import com.mxt.anitrend.util.media.MediaActionUtil
import com.mxt.anitrend.util.media.MediaBrowseUtil
import com.mxt.anitrend.view.sheet.BottomSheetMediaFilter
import com.mxt.anitrend.view.sheet.MediaFilterSheetResult
import com.mxt.anitrend.viewmodel.MediaBrowseViewModel
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import java.util.Locale
import java.util.UUID

private val ANIME_FORMAT_FILTER_OPTIONS: Array<String?> =
    arrayOf(null, KeyUtil.TV, KeyUtil.TV_SHORT, KeyUtil.MOVIE, KeyUtil.SPECIAL, KeyUtil.OVA, KeyUtil.ONA, KeyUtil.MUSIC)

private val MANGA_FORMAT_FILTER_OPTIONS: Array<String?> =
    arrayOf(null, KeyUtil.MANGA, KeyUtil.NOVEL, KeyUtil.ONE_SHOT)

private val MEDIA_STATUS_FILTER_OPTIONS: Array<String?> =
    arrayOf(null, KeyUtil.FINISHED, KeyUtil.RELEASING, KeyUtil.NOT_YET_RELEASED, KeyUtil.CANCELLED)

/** Shared ASC/DESC option values for the order filters across list fragments. */
internal val mediaFilterSortOrders: Array<String> = arrayOf(KeyUtil.ASC, KeyUtil.DESC)

/**
 * Maps a single-choice filter sheet result to the setting value that should be persisted.
 * APPLY with a selected option returns the option value (the leading null sentinel of the
 * format/status arrays is a real selection). APPLY without a selection reports no change.
 * RESET reports the filter's existing default value instead of inventing a new sentinel,
 * so hosts restore the same state the Settings getter falls back to.
 */
internal fun resolveSingleFilterValue(
    action: String,
    selectedIndex: Int,
    values: Array<out String?>,
    defaultValue: String?,
): Pair<Boolean, String?> = when (action) {
    MediaFilterSheetResult.ACTION_RESET -> true to defaultValue
    else -> {
        if (selectedIndex in values.indices) {
            true to values[selectedIndex]
        } else {
            false to null
        }
    }
}

/** Year-range variant of [resolveSingleFilterValue]; RESET restores the host's active default. */
internal fun resolveSingleFilterYear(
    action: String,
    selectedIndex: Int,
    years: List<Int>,
    defaultYear: Int = DateUtil.getCurrentYear(1),
): Pair<Boolean, Int> = when (action) {
    MediaFilterSheetResult.ACTION_RESET -> true to defaultYear
    else -> {
        val year = years.getOrNull(selectedIndex)
        if (year != null) true to year else false to 0
    }
}

/**
 * Decides whether a sheet result belongs to the host's current pending request.
 * Acceptance requires an active pending filter identity AND an exact request ID
 * match, so delayed or duplicate results from an earlier invocation are rejected
 * without disturbing the pending operation.
 */
internal fun shouldAcceptFilterResult(
    pendingFilterKind: String?,
    pendingRequestId: String?,
    result: MediaFilterSheetResult,
): Boolean = pendingFilterKind != null && pendingRequestId != null && result.requestId == pendingRequestId

/**
 * Created by max on 2018/02/03.
 * Multi purpose media browse fragment
 */
open class MediaBrowseFragment : FragmentBaseList<MediaBase, PageContainer<MediaBase>>() {
    protected lateinit var requestArgs: Bundle
    private var mediaBrowseUtil: MediaBrowseUtil? = null

    private val settings: Settings by inject()
    private val databaseHelper: DatabaseHelper by inject()
    private val mediaBrowseViewModel: MediaBrowseViewModel by viewModel()
    private val mediaBrowseItems =
        mutableStateOf<List<MediaBase>>(emptyList(), referentialEqualityPolicy())
    private val mediaBrowseRenderItems =
        mutableStateOf<List<MediaBase>>(emptyList(), referentialEqualityPolicy())
    private val mediaBrowseGridState = LazyGridState()
    private var lastObservedBrowseGridIndex = mediaBrowseGridState.firstVisibleItemIndex
    private var lastObservedBrowseGridScrollOffset = mediaBrowseGridState.firstVisibleItemScrollOffset
    private val mediaAppendGate = ManualGridAppendGate()
    private var isCompatType = false
    private var activeBrowseRequestPage: Int? = null
    private var requestStartItemCount = 0
    private var browseRequestInFlight = false
    private var searchProjectionNeedsUserScroll = false

    /** Distinguishes which filter an open sheet result belongs to. */
    protected enum class BrowseFilterKind { SORT, ORDER, GENRES, TAGS, TYPE, YEAR, STATUS }

    private var pendingFilter: BrowseFilterKind? = null
    private var pendingFilterRequestId: String? = null

    companion object {
        private const val STATE_PENDING_FILTER = "state_pending_filter"
        private const val STATE_SEARCH_QUERY = "state_search_query"
        private const val STATE_PENDING_REQUEST_ID = "state_pending_request_id"
        private const val FILTER_SHEET_TAG = "media_filter_sheet"

        @JvmStatic
        fun newInstance(params: Bundle): MediaBrowseFragment {
            val args = Bundle(params)
            return MediaBrowseFragment().apply {
                arguments = args
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getString(STATE_SEARCH_QUERY)?.let { query ->
            searchProjectionNeedsUserScroll = query.isNotBlank()
            applySearchQuery(query)
        }
        observeAdultContentChanges {
            resetBrowseContent()
            onRefresh()
        }
        savedInstanceState?.getString(STATE_PENDING_FILTER)?.let { name ->
            pendingFilter = runCatching { BrowseFilterKind.valueOf(name) }.getOrNull()
        }
        pendingFilterRequestId = savedInstanceState?.getString(STATE_PENDING_REQUEST_ID)
        childFragmentManager.setFragmentResultListener(
            BottomSheetMediaFilter.RESULT_KEY,
            this,
        ) { _, bundle ->
            val result =
                bundle.parcelable<MediaFilterSheetResult>(BottomSheetMediaFilter.RESULT_BUNDLE_KEY)
            if (result != null) {
                applyFilterResult(result)
            }
        }
        applyBrowseConfiguration(arguments)
    }

    protected fun applyBrowseConfiguration(configuration: Bundle?) {
        requestArgs =
            (configuration?.let { Bundle(it) } ?: Bundle()).apply {
                if (!containsKey(KeyUtil.arg_page_limit)) {
                    putInt(KeyUtil.arg_page_limit, KeyUtil.PAGING_LIMIT)
                }
            }
        val browseUtil = configuration?.parcelable<MediaBrowseUtil>(KeyUtil.arg_media_util) ?: MediaBrowseUtil(true)
        mediaBrowseUtil = browseUtil

        isPager = true
        isFilterableEnabled = browseUtil.isFilterEnabled
        isCompatType = browseUtil.isCompactType
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        attachBrowseComposeView()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                mediaBrowseViewModel.state.collect { state ->
                    when (state) {
                        is MediaBrowseViewModel.UiState.Loading -> Unit
                        is MediaBrowseViewModel.UiState.Success -> handleSuccess(state)
                        is MediaBrowseViewModel.UiState.Error -> {
                            state.content?.let { content ->
                                mediaBrowseItems.value = content.pageData
                                mediaBrowseRenderItems.value = state.renderItems
                            }
                            onBrowseRequestFailed()
                            showError(state.message)
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (mediaBrowseItems.value.isEmpty()) {
            showLoading()
            onRefresh()
        } else {
            updateUI()
        }
    }

    override fun onDestroyView() {
        swipeRefreshLayout.scrollBoundary = null
        super.onDestroyView()
    }

    private fun attachBrowseComposeView() {
        val scoreFormat = if (settings.isAuthenticated) databaseHelper.currentUser?.mediaListOptions?.scoreFormat else null
        listComposeView.setContent {
            LaunchedEffect(mediaBrowseGridState) {
                lastObservedBrowseGridIndex = mediaBrowseGridState.firstVisibleItemIndex
                lastObservedBrowseGridScrollOffset = mediaBrowseGridState.firstVisibleItemScrollOffset
                snapshotFlow {
                    Triple(
                        mediaBrowseGridState.isScrollInProgress,
                        mediaBrowseGridState.firstVisibleItemIndex,
                        mediaBrowseGridState.firstVisibleItemScrollOffset,
                    )
                }.collect { (isScrolling, firstVisibleItemIndex, firstVisibleItemScrollOffset) ->
                    val movedTowardEnd =
                        firstVisibleItemIndex > lastObservedBrowseGridIndex ||
                            (
                                firstVisibleItemIndex == lastObservedBrowseGridIndex &&
                                    firstVisibleItemScrollOffset > lastObservedBrowseGridScrollOffset
                                )
                    if (searchProjectionNeedsUserScroll && isScrolling && movedTowardEnd) {
                        searchProjectionNeedsUserScroll = false
                    }
                    lastObservedBrowseGridIndex = firstVisibleItemIndex
                    lastObservedBrowseGridScrollOffset = firstVisibleItemScrollOffset
                }
            }
            val preferences = com.mxt.anitrend.ui.preferences.observedUiPreferences()
            val columnsResource = when {
                isCompatType -> R.integer.grid_giphy_x3
                preferences.listViewStyle == KeyUtil.LIST_VIEW_STYLE_COMPACT_X1 -> R.integer.single_list_x1
                else -> R.integer.grid_list_x2
            }
            AniTrendTheme(theme = preferences.theme) {
                ListSurfaceContent {
                    if (
                        mediaBrowseItems.value.isNotEmpty() &&
                        mediaBrowseRenderItems.value.isEmpty() &&
                        mediaBrowseViewModel.searchQuery.value.isNotBlank()
                    ) {
                        EmptyState(
                            title = stringResource(R.string.layout_empty_response),
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        MediaBrowseGrid(
                            items = mediaBrowseRenderItems.value,
                            isCompatType = isCompatType,
                            scoreFormat = scoreFormat,
                            style = preferences.listViewStyle,
                            columnsResource = columnsResource,
                            listState = mediaBrowseGridState,
                            onMediaClick = ::onBrowseMediaClick,
                            onMediaLongClick = ::onBrowseMediaLongClick,
                            onLoadMore = ::onGridLoadMore,
                        )
                    }
                }
            }
        }
        swipeRefreshLayout.scrollBoundary = { direction ->
            when (direction) {
                -1 -> mediaBrowseGridState.canScrollBackward
                1 -> mediaBrowseGridState.canScrollForward
                else -> false
            }
        }
    }

    private fun onBrowseMediaClick(media: MediaBase) {
        navigateToMedia(MediaScreenParam(media.id, media.type))
    }

    private fun onBrowseMediaLongClick(media: MediaBase) {
        if (settings.isAuthenticated) {
            val host = activity ?: return
            mediaActionUtil =
                MediaActionUtil
                    .Builder()
                    .setId(media.id)
                    .build(host)
            mediaActionUtil.startSeriesAction()
        } else {
            context?.let {
                Toast.makeText(it, R.string.info_login_req, Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_PENDING_FILTER, pendingFilter?.name)
        outState.putString(STATE_PENDING_REQUEST_ID, pendingFilterRequestId)
        outState.putString(STATE_SEARCH_QUERY, mediaBrowseViewModel.searchQuery.value)
    }
    fun applySearchQuery(query: String?) {
        val nextQuery = query.orEmpty()
        val currentQuery = mediaBrowseViewModel.searchQuery.value
        if (currentQuery != nextQuery && (currentQuery.isNotBlank() || nextQuery.isNotBlank())) {
            searchProjectionNeedsUserScroll = true
        }
        mediaBrowseViewModel.applySearchQuery(query)
    }

    private fun applyFilterResult(result: MediaFilterSheetResult) {
        val active = pendingFilter ?: return
        if (!shouldAcceptFilterResult(active.name, pendingFilterRequestId, result)) return
        pendingFilter = null
        pendingFilterRequestId = null
        if (result.action == MediaFilterSheetResult.ACTION_CANCEL) return
        val selectedIndex = result.selectedIndices.firstOrNull() ?: -1
        when (active) {
            BrowseFilterKind.SORT -> applySortFilter(result.action, selectedIndex)
            BrowseFilterKind.ORDER -> applyOrderFilter(result.action, selectedIndex)
            BrowseFilterKind.GENRES -> applyGenreFilter(result)
            BrowseFilterKind.TAGS -> applyTagFilter(result)
            BrowseFilterKind.TYPE -> applyTypeFilter(result.action, selectedIndex)
            BrowseFilterKind.YEAR -> applyYearFilter(result.action, selectedIndex)
            BrowseFilterKind.STATUS -> applyStatusFilter(result.action, selectedIndex)
        }
    }

    private fun applySortFilter(action: String, selectedIndex: Int) {
        val (changed, value) = resolveSingleFilterValue(
            action,
            selectedIndex,
            KeyUtil.MediaSortType,
            KeyUtil.POPULARITY,
        )
        if (changed) settings.mediaSort = value
    }

    private fun applyOrderFilter(action: String, selectedIndex: Int) {
        val (changed, value) = resolveSingleFilterValue(
            action,
            selectedIndex,
            mediaFilterSortOrders,
            KeyUtil.DESC,
        )
        if (changed && value != null) settings.saveSortOrder(value)
    }

    private fun applyGenreFilter(result: MediaFilterSheetResult) {
        val genres = mediaBrowseViewModel.genreCollection
        if (genres.isNotEmpty()) {
            settings.selectedGenres =
                GenreTagUtil.createGenreSelectionMap(genres, result.selectedIndices.toTypedArray())
        }
    }

    private fun applyTagFilter(result: MediaFilterSheetResult) {
        val tagList = mediaBrowseViewModel.mediaTags
        if (tagList.isNotEmpty()) {
            settings.selectedTags =
                GenreTagUtil.createTagSelectionMap(tagList, result.selectedIndices.toTypedArray())
        }
    }

    private fun applyTypeFilter(action: String, selectedIndex: Int) {
        val isAnime = CompatUtil.equals(requestArgs.getString(KeyUtil.arg_mediaType), KeyUtil.ANIME)
        val formats = if (isAnime) ANIME_FORMAT_FILTER_OPTIONS else MANGA_FORMAT_FILTER_OPTIONS
        val (changed, value) = resolveSingleFilterValue(action, selectedIndex, formats, null)
        if (changed) {
            if (isAnime) settings.animeFormat = value else settings.mangaFormat = value
        }
    }

    private fun applyYearFilter(action: String, selectedIndex: Int) {
        val (changed, year) = resolveSingleFilterYear(
            action,
            selectedIndex,
            DateUtil.getYearRanges(1950, 1),
            resetBrowseSeasonYear(),
        )
        if (changed && updateBrowseSeasonYear(year)) {
            resetBrowseContent()
            showLoading()
            onRefresh()
        }
    }

    protected open fun selectedBrowseSeasonYear(): Int = settings.seasonYear

    protected open fun resetBrowseSeasonYear(): Int = DateUtil.getCurrentYear(1)

    /**
     * Updates the selected year. Return true when the host needs an explicit
     * request refresh; preference-backed hosts refresh through their listener.
     */
    protected open fun updateBrowseSeasonYear(year: Int): Boolean {
        settings.saveSeasonYear(year)
        return false
    }

    private fun applyStatusFilter(action: String, selectedIndex: Int) {
        val (changed, value) = resolveSingleFilterValue(action, selectedIndex, MEDIA_STATUS_FILTER_OPTIONS, null)
        if (changed) settings.mediaStatus = value
    }

    /**
     * Shows the M3 selection sheet for the given filter and tracks it as the pending
     * result owner. A new sheet is refused while a pending request is still active so
     * results cannot be cross-correlated between overlapping invocations.
     */
    protected fun showFilterSheet(
        kind: BrowseFilterKind,
        title: Int,
        options: List<String>,
        selectedIndices: Collection<Int>,
        multiSelect: Boolean,
    ) {
        if (pendingFilter != null) return
        val requestId = UUID.randomUUID().toString()
        pendingFilter = kind
        pendingFilterRequestId = requestId
        BottomSheetMediaFilter
            .newInstance(title, options, selectedIndices, multiSelect, requestId)
            .show(childFragmentManager, FILTER_SHEET_TAG)
    }

    @Deprecated("Deprecated in Java")
    override fun onCreateOptionsMenu(
        menu: Menu,
        inflater: MenuInflater,
    ) {
        @Suppress("DEPRECATION")
        super.onCreateOptionsMenu(menu, inflater)
        if (mediaBrowseUtil?.isBasicFilter == true) {
            menu.findItem(R.id.action_type).isVisible = false
            menu.findItem(R.id.action_year).isVisible = false
            menu.findItem(R.id.action_status).isVisible = false
            menu.findItem(R.id.action_genre).isVisible = false
            menu.findItem(R.id.action_tag).isVisible = false
        }
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        val ctx = context ?: return super.onOptionsItemSelected(item)
        when (item.itemId) {
            R.id.action_sort -> {
                showFilterSheet(
                    BrowseFilterKind.SORT,
                    R.string.app_filter_sort,
                    KeyUtil.MediaSortType.map { value ->
                        ctx.getString(EnumLabels.sort(value) ?: EnumLabels.unknown)
                    },
                    listOf(CompatUtil.getIndexOf(KeyUtil.MediaSortType, settings.mediaSort)),
                    multiSelect = false,
                )
                return true
            }
            R.id.action_order -> {
                showFilterSheet(
                    BrowseFilterKind.ORDER,
                    R.string.app_filter_order,
                    CompatUtil.getStringList(ctx, R.array.order_by_types),
                    listOf(CompatUtil.getIndexOf(mediaFilterSortOrders, settings.sortOrder)),
                    multiSelect = false,
                )
                return true
            }
            R.id.action_genre -> {
                val genres: List<Genre> = mediaBrowseViewModel.genreCollection
                if (CompatUtil.isEmpty(genres)) {
                    Toast.makeText(ctx, R.string.app_splash_loading, Toast.LENGTH_SHORT).show()
                } else {
                    showFilterSheet(
                        BrowseFilterKind.GENRES,
                        R.string.app_filter_genres,
                        genres.map { it.genre.orEmpty() },
                        settings.selectedGenres.orEmpty().keys,
                        multiSelect = true,
                    )
                }
                return true
            }
            R.id.action_tag -> {
                val tagList: List<MediaTag> = mediaBrowseViewModel.mediaTags
                if (CompatUtil.isEmpty(tagList)) {
                    Toast.makeText(ctx, R.string.app_splash_loading, Toast.LENGTH_SHORT).show()
                } else {
                    showFilterSheet(
                        BrowseFilterKind.TAGS,
                        R.string.app_filter_tags,
                        tagList.map { it.name.orEmpty() },
                        settings.selectedTags.orEmpty().keys,
                        multiSelect = true,
                    )
                }
                return true
            }
            R.id.action_type -> {
                val isAnime = CompatUtil.equals(requestArgs.getString(KeyUtil.arg_mediaType), KeyUtil.ANIME)
                val formatOptions = if (isAnime) ANIME_FORMAT_FILTER_OPTIONS else MANGA_FORMAT_FILTER_OPTIONS
                showFilterSheet(
                    BrowseFilterKind.TYPE,
                    R.string.app_filter_show_type,
                    formatOptions.map { format ->
                        if (format == null) {
                            ctx.getString(R.string.media_status_all)
                        } else {
                            ctx.getString(EnumLabels.mediaFormat(format) ?: EnumLabels.unknown)
                        }
                    },
                    listOf(
                        CompatUtil.getIndexOf(
                            if (isAnime) ANIME_FORMAT_FILTER_OPTIONS else MANGA_FORMAT_FILTER_OPTIONS,
                            if (isAnime) settings.animeFormat else settings.mangaFormat,
                        ),
                    ),
                    multiSelect = false,
                )
                return true
            }
            R.id.action_year -> {
                val yearRanges = DateUtil.getYearRanges(1950, 1)
                showFilterSheet(
                    BrowseFilterKind.YEAR,
                    R.string.app_filter_year,
                    yearRanges.map { it.toString() },
                    listOf(CompatUtil.getIndexOf(yearRanges, selectedBrowseSeasonYear())),
                    multiSelect = false,
                )
                return true
            }
            R.id.action_status -> {
                val isAnime = CompatUtil.equals(requestArgs.getString(KeyUtil.arg_mediaType), KeyUtil.ANIME)
                showFilterSheet(
                    BrowseFilterKind.STATUS,
                    if (isAnime) R.string.anime else R.string.manga,
                    MEDIA_STATUS_FILTER_OPTIONS.map { status ->
                        if (status == null) {
                            ctx.getString(R.string.media_status_all)
                        } else {
                            ctx.getString(EnumLabels.mediaStatus(status) ?: EnumLabels.unknown)
                        }
                    },
                    listOf(CompatUtil.getIndexOf(MEDIA_STATUS_FILTER_OPTIONS, settings.mediaStatus)),
                    multiSelect = false,
                )
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences, key: String?) {
        if (
            key == getString(R.string.pref_key_list_view_style) ||
            key == getString(R.string.pref_key_display_adult_content)
        ) {
            return
        }
        if (key != null && isFilterableEnabled && GraphUtil.isKeyFilter(key)) {
            resetBrowseContent()
            showLoading()
            onRefresh()
        } else {
            super.onSharedPreferenceChanged(sharedPreferences, key)
        }
    }

    override fun updateUI() {
        if (mediaBrowseItems.value.isEmpty()) {
            showEmpty(getString(R.string.layout_empty_response))
        } else {
            showContent()
        }
        if (swipeRefreshLayout.isRefreshing()) {
            swipeRefreshLayout.setRefreshing(false)
        }
        if (swipeRefreshLayout.isLoading()) {
            swipeRefreshLayout.setLoading(false)
        }
    }

    private fun onGridLoadMore() {
        if (searchProjectionNeedsUserScroll) {
            val firstVisibleItemIndex = mediaBrowseGridState.firstVisibleItemIndex
            val firstVisibleItemScrollOffset = mediaBrowseGridState.firstVisibleItemScrollOffset
            val movedTowardEnd =
                firstVisibleItemIndex > lastObservedBrowseGridIndex ||
                    (
                        firstVisibleItemIndex == lastObservedBrowseGridIndex &&
                            firstVisibleItemScrollOffset > lastObservedBrowseGridScrollOffset
                        )
            if (!mediaBrowseGridState.isScrollInProgress || !movedTowardEnd) return
            searchProjectionNeedsUserScroll = false
            lastObservedBrowseGridIndex = firstVisibleItemIndex
            lastObservedBrowseGridScrollOffset = firstVisibleItemScrollOffset
        }
        if (browseRequestInFlight || !mediaAppendGate.canRequestNextPage) return
        if (pageState.getPageInfo()?.hasNextPage() == false) return
        pageState.currentPage += 1
        pageState.currentOffset += KeyUtil.PAGING_LIMIT
        swipeRefreshLayout.setLoading(true)
        makeRequest()
    }

    protected fun onBrowseRequestStarted() {
        browseRequestInFlight = true
        activeBrowseRequestPage = pageState.currentPage
        requestStartItemCount = mediaBrowseItems.value.size
        mediaAppendGate.onRequestStarted()
    }

    protected fun onBrowseRequestFailed() {
        if (activeBrowseRequestPage != null) {
            mediaAppendGate.onRequestFailed()
            browseRequestInFlight = false
            activeBrowseRequestPage = null
        }
    }

    protected fun resetBrowseContent() {
        mediaBrowseViewModel.clearLoadedMedia()
        mediaBrowseItems.value = emptyList()
        mediaBrowseRenderItems.value = emptyList()
        clearListContent()
        mediaAppendGate.onRequestSucceeded(itemsInPage = 0)
        browseRequestInFlight = false
        activeBrowseRequestPage = null
        requestStartItemCount = 0
        pageState.setPageInfo(null)
    }

    protected fun appendBrowsePage(pageItems: List<MediaBase>) {
        val page = activeBrowseRequestPage ?: pageState.currentPage
        val currentItems = if (page <= 1) emptyList() else mediaBrowseItems.value
        val knownIds = HashSet<Long>(currentItems.size + pageItems.size)
        val nextItems = ArrayList<MediaBase>(currentItems.size + pageItems.size)
        currentItems.forEach { item ->
            knownIds.add(item.id)
            nextItems.add(item)
        }
        var itemsInPage = 0
        pageItems.forEach { item ->
            if (knownIds.add(item.id)) {
                nextItems.add(item)
                itemsInPage += 1
            }
        }
        if (page <= 1 || itemsInPage > 0) {
            mediaBrowseItems.value = nextItems
        }
        completeBrowseRequest(itemsInPage)
    }

    private fun completeBrowseRequest(itemsInPage: Int) {
        mediaAppendGate.onRequestSucceeded(itemsInPage)
        browseRequestInFlight = false
        activeBrowseRequestPage = null
        requestStartItemCount = 0
        if (itemsInPage == 0) {
            setLimitReached()
        }
        updateUI()
    }

    override fun makeRequest() {
        onBrowseRequestStarted()
        // All filter reads go through NavigationArgs so the exact containsKey /
        // null-versus-empty semantics are captured in production helpers and are
        // JVM-testable. The browse destination has no stable identity of its own;
        // every value stays on the legacy bundle channel until a Phase 2+ browse
        // configuration model is introduced.
        val type = NavigationArgs.resolveMediaType(requestArgs.getString(KeyUtil.arg_mediaType))
        val isAdult: Boolean? =
            if (!settings.displayAdultContent) {
                false
            } else {
                NavigationArgs.optionalBoolean(requestArgs.containsKey(KeyUtil.arg_isAdult), requestArgs.getBoolean(KeyUtil.arg_isAdult))
            }

        // Bundle values are explicit caller intent. Settings only provide fallback defaults
        // when filtering is enabled and the caller did not provide that query value.
        val season =
            NavigationArgs.optionalString(requestArgs.containsKey(KeyUtil.arg_season), requestArgs.getString(KeyUtil.arg_season))
        var format =
            NavigationArgs.optionalString(requestArgs.containsKey(KeyUtil.arg_format), requestArgs.getString(KeyUtil.arg_format))
        var seasonYear =
            NavigationArgs.optionalInt(requestArgs.containsKey(KeyUtil.arg_seasonYear), requestArgs.getInt(KeyUtil.arg_seasonYear))
        var startDateLike =
            NavigationArgs.optionalString(requestArgs.containsKey(KeyUtil.arg_startDateLike), requestArgs.getString(KeyUtil.arg_startDateLike))
        var status =
            NavigationArgs.optionalString(requestArgs.containsKey(KeyUtil.arg_status), requestArgs.getString(KeyUtil.arg_status))
        var genres: List<String>? =
            NavigationArgs.optionalStringList(requestArgs.containsKey(KeyUtil.arg_genres), requestArgs.getStringArrayList(KeyUtil.arg_genres))
        var tags: List<String>? =
            NavigationArgs.optionalStringList(requestArgs.containsKey(KeyUtil.arg_tags), requestArgs.getStringArrayList(KeyUtil.arg_tags))
        var sort =
            NavigationArgs.optionalString(requestArgs.containsKey(KeyUtil.arg_sort), requestArgs.getString(KeyUtil.arg_sort))

        if (isFilterableEnabled) {
            if (mediaBrowseUtil?.isBasicFilter != true) {
                if (CompatUtil.equals(requestArgs.getString(KeyUtil.arg_mediaType), KeyUtil.MANGA)) {
                    if (!requestArgs.containsKey(KeyUtil.arg_startDateLike)) {
                        startDateLike = String.format(Locale.getDefault(), "%d%%", settings.seasonYear)
                    }
                    if (!requestArgs.containsKey(KeyUtil.arg_format)) {
                        format = settings.mangaFormat
                    }
                } else {
                    if (!requestArgs.containsKey(KeyUtil.arg_seasonYear)) {
                        seasonYear = settings.seasonYear
                    }
                    if (!requestArgs.containsKey(KeyUtil.arg_format)) {
                        format = settings.animeFormat
                    }
                }
                if (!requestArgs.containsKey(KeyUtil.arg_status)) {
                    status = settings.mediaStatus
                }
                if (!requestArgs.containsKey(KeyUtil.arg_genres)) {
                    genres = ArrayList(GenreTagUtil.getMappedValues(settings.selectedGenres).orEmpty())
                }
                if (!requestArgs.containsKey(KeyUtil.arg_tags)) {
                    tags = ArrayList(GenreTagUtil.getMappedValues(settings.selectedTags).orEmpty())
                }
            }
            if (!requestArgs.containsKey(KeyUtil.arg_sort)) {
                sort = settings.mediaSort + settings.sortOrder
            }
        }

        mediaBrowseViewModel.load(
            type = type,
            page = pageState.currentPage,
            pageLimit = NavigationArgs.intWithDefault(requestArgs.containsKey(KeyUtil.arg_page_limit), requestArgs.getInt(KeyUtil.arg_page_limit), KeyUtil.PAGING_LIMIT),
            season = season,
            sort = sort,
            isAdult = isAdult,
            format = format,
            seasonYear = seasonYear,
            startDateLike = startDateLike,
            status = status,
            genres = genres,
            tags = tags,
        )
    }

    /** No-op: StateFlow collector above handles the response. */
    override fun onChanged(value: PageContainer<MediaBase>?) = Unit

    private fun handleSuccess(state: MediaBrowseViewModel.UiState.Success) {
        val content = state.content
        if (content.hasPageInfo()) {
            pageState.setPageInfo(content.pageInfo)
        }
        // Success contains the complete accumulated, deduplicated list, including
        // store recombinations; never append a success emission to the visible rows.
        mediaBrowseItems.value = content.pageData
        mediaBrowseRenderItems.value = state.renderItems

        val requestPage = activeBrowseRequestPage
        if (requestPage != null && requestPage in state.loadedPages) {
            val itemsInPage =
                if (requestPage <= 1) {
                    content.pageData.size
                } else {
                    (content.pageData.size - requestStartItemCount).coerceAtLeast(0)
                }
            completeBrowseRequest(itemsInPage)
        } else if (!browseRequestInFlight) {
            if (content.pageData.isEmpty()) {
                mediaAppendGate.onRequestSucceeded(itemsInPage = 0)
                setLimitReached()
            }
            updateUI()
        } else if (requestPage == 1 && content.pageData.isNotEmpty()) {
            showContent()
        }
    }
}
