package com.mxt.anitrend.view.fragment.list

import android.content.SharedPreferences
import android.os.Bundle
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.fragment.FragmentBaseList
import com.mxt.anitrend.data.mapper.toPageInfo
import com.mxt.anitrend.domain.medialist.model.MediaListCollectionPageResult
import com.mxt.anitrend.domain.medialist.model.MediaListRecord
import com.mxt.anitrend.domain.model.MediaListItemUiModel
import com.mxt.anitrend.domain.model.buildIncrementMediaProgressCommand
import com.mxt.anitrend.extension.parcelable
import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.navigation.extension.NavigationArgs
import com.mxt.anitrend.navigation.extension.navigateToMedia
import com.mxt.anitrend.navigation.extension.screenParam
import com.mxt.anitrend.navigation.model.MediaScreenParam
import com.mxt.anitrend.navigation.model.UserScreenParam
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.format.EnumLabels
import com.mxt.anitrend.ui.medialist.MediaListGrid
import com.mxt.anitrend.util.CompatUtil
import com.mxt.anitrend.util.KeyUtil

import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.util.graphql.GraphUtil
import com.mxt.anitrend.util.media.MediaActionUtil
import com.mxt.anitrend.util.media.MediaListUtil
import com.mxt.anitrend.view.sheet.BottomSheetMediaFilter
import com.mxt.anitrend.view.sheet.BottomSheetSeriesManage
import com.mxt.anitrend.view.sheet.MediaFilterSheetResult
import com.mxt.anitrend.view.SingleChoiceFilterChips
import com.mxt.anitrend.viewmodel.MediaListDisplayState
import com.mxt.anitrend.viewmodel.MediaListMutationViewModel
import com.mxt.anitrend.viewmodel.MediaListViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import java.util.UUID

/**
 * Created by max on 2017/12/18.
 * media list fragment
 *
 * Route origin of the media list destination. [MediaListOrigin.ROOT] is the
 * drawer My Anime/My Manga contract; every other producer (profile stats,
 * user-list deep links, media-list shortcuts, the ROUTE_MEDIA_LIST ingress)
 * pushes the destination with [MediaListOrigin.PUSHED] so caller-back
 * semantics survive (NFR-002).
 */
enum class MediaListOrigin { ROOT, PUSHED }

internal data class MediaListScreenIdentity(
    val userId: Long,
    val userName: String?,
    val mediaType: String?,
    val origin: MediaListOrigin,
)

internal val mediaListStatusFilterOptions: List<String?> =
    listOf(null) + KeyUtil.MediaListStatusValues.toList()

open class MediaListFragment : FragmentBaseList<MediaListItemUiModel, MediaListCollectionPageResult>() {

    protected var userId: Long = 0
    protected var userName: String? = null

    @KeyUtil.MediaType
    protected var mediaType: String? = null
    protected var statusIn by mutableStateOf<String?>(null)

    private var isUnifiedDestination = false

    private val settings: Settings by inject()

    private val mediaListViewModel: MediaListViewModel by viewModel()
    private val mediaListMutationViewModel: MediaListMutationViewModel by viewModel()

    protected open val display: StateFlow<MediaListDisplayState?>
        get() = mediaListViewModel.display

    protected open fun onSearchQueryChanged(searchQuery: String?) {
        mediaListViewModel.onSearchQueryChanged(searchQuery)
    }

    /** Distinguishes which filter an open sheet result belongs to. */
    private enum class MediaListFilterKind { SORT, ORDER }

    private var pendingFilter: MediaListFilterKind? = null
    private var pendingFilterRequestId: String? = null

    private val renderedItems = mutableStateOf(emptyList<MediaListItemUiModel>())
    private val scoreFormat = mutableStateOf<String?>(null)
    private val mediaListState = LazyGridState()
    private lateinit var screenIdentity: MediaListScreenIdentity
    private var savedViewportToRestore: SavedMediaListViewport? = null
    private var latestEntries: List<MediaListRecord> = emptyList()
    private var pendingViewportAnchor: PendingViewportAnchor? = null
    private val pendingViewportRestore = mutableStateOf<PendingViewportAnchor?>(null)

    private data class PendingViewportAnchor(
        val anchorMediaId: Long,
        val offset: Int,
        val targetMediaId: Long,
        val targetBaselineRevision: Long,
        val predecessorMediaIds: List<Long>,
    )

    private data class SavedMediaListViewport(
        val index: Int,
        val offset: Int,
    )

    companion object {
        private const val STATE_PENDING_FILTER = "state_pending_filter"
        private const val STATE_PENDING_REQUEST_ID = "state_pending_request_id"
        private const val STATE_STATUS = "state_media_list_status"
        private const val STATE_IDENTITY_USER_ID = "state_media_list_user_id"
        private const val STATE_IDENTITY_USER_NAME = "state_media_list_user_name"
        private const val STATE_IDENTITY_MEDIA_TYPE = "state_media_list_type"
        private const val STATE_IDENTITY_ORIGIN = "state_media_list_origin"
        private const val STATE_SCROLL_INDEX = "state_media_list_scroll_index"
        private const val STATE_SCROLL_OFFSET = "state_media_list_scroll_offset"
        private const val FILTER_SHEET_TAG = "media_filter_sheet"

        /**
         * Legacy unified-destination flag written for root and pushed routes
         * alike. It gates the status filter menu visibility and is NOT the
         * route-origin contract; see [MediaListOrigin] and [ARG_MEDIA_LIST_ORIGIN].
         */
        const val ARG_UNIFIED_DESTINATION = "navigation_media_list_unified"

        /**
         * Wire key for the route-origin contract ([MediaListOrigin]). Written by
         * the destination helpers and read by the host's top-level/back policy.
         * Absent or unknown values resolve to [MediaListOrigin.PUSHED].
         */
        const val ARG_MEDIA_LIST_ORIGIN = "navigation_media_list_origin"

        @JvmStatic
        fun newInstance(params: Bundle): MediaListFragment {
            val args = Bundle(params)
            return MediaListFragment().apply {
                arguments = args
            }
        }

        /**
         * The typed user parameter is preferred. Legacy wire extras remain supported
         * for the top-level pager compatibility path and restored older intents.
         */
        fun fromBundle(bundle: Bundle?): UserScreenParam? = resolve(
            typed = bundle?.screenParam<UserScreenParam>(),
            legacyId = bundle?.getLong(KeyUtil.arg_id) ?: 0L,
            legacyName = bundle?.getString(KeyUtil.arg_userName),
        )

        @VisibleForTesting
        internal fun resolve(
            typed: UserScreenParam?,
            legacyId: Long,
            legacyName: String?,
        ): UserScreenParam = typed ?: UserScreenParam(userId = legacyId, initialName = legacyName)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getString(STATE_PENDING_FILTER)?.let { name ->
            pendingFilter = runCatching { MediaListFilterKind.valueOf(name) }.getOrNull()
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
        requireActivity().supportFragmentManager.setFragmentResultListener(
            BottomSheetSeriesManage.MEDIA_LIST_MUTATION_STARTED_RESULT_KEY,
            this,
        ) { _, bundle ->
            bundle.getLong(BottomSheetSeriesManage.MEDIA_LIST_MUTATION_STARTED_MEDIA_ID)
                .takeIf { it > 0L }
                ?.let(::captureViewportAnchor)
        }
        requireActivity().supportFragmentManager.setFragmentResultListener(
            BottomSheetSeriesManage.MEDIA_LIST_MUTATION_FAILED_RESULT_KEY,
            this,
        ) { _, bundle ->
            val mediaId = bundle.getLong(BottomSheetSeriesManage.MEDIA_LIST_MUTATION_FAILED_MEDIA_ID)
            if (pendingViewportAnchor?.targetMediaId == mediaId) {
                pendingViewportAnchor = null
                pendingViewportRestore.value = null
            }
        }
        fromBundle(arguments)?.let { args ->
            userId = args.userId
            userName = args.initialName
        }
        isUnifiedDestination = arguments?.getBoolean(ARG_UNIFIED_DESTINATION) == true
        mediaType = arguments?.getString(KeyUtil.arg_mediaType)
        screenIdentity = currentScreenIdentity()
        val restoredState = savedInstanceState?.takeIf { isUnifiedDestination && matchesSavedIdentity(it) }
        statusIn = if (restoredState?.containsKey(STATE_STATUS) == true) {
            restoredState.getString(STATE_STATUS)
        } else {
            arguments?.getString(KeyUtil.arg_statusIn)
        }
        savedViewportToRestore = restoredState
            ?.takeIf { it.containsKey(STATE_SCROLL_INDEX) && it.containsKey(STATE_SCROLL_OFFSET) }
            ?.let { SavedMediaListViewport(it.getInt(STATE_SCROLL_INDEX), it.getInt(STATE_SCROLL_OFFSET)) }

        isFilterableEnabled = true
        isPager = false
    }

    private fun currentScreenIdentity() = MediaListScreenIdentity(
        userId = userId,
        userName = userName.takeIf { userId == 0L },
        mediaType = mediaType,
        origin = NavigationArgs.resolveMediaListOrigin(arguments?.getString(ARG_MEDIA_LIST_ORIGIN)),
    )

    private fun matchesSavedIdentity(state: Bundle): Boolean = state.containsKey(STATE_IDENTITY_USER_ID) &&
        state.containsKey(STATE_IDENTITY_USER_NAME) &&
        state.containsKey(STATE_IDENTITY_MEDIA_TYPE) &&
        state.containsKey(STATE_IDENTITY_ORIGIN) &&
        state.getLong(STATE_IDENTITY_USER_ID) == screenIdentity.userId &&
        state.getString(STATE_IDENTITY_USER_NAME) == screenIdentity.userName &&
        state.getString(STATE_IDENTITY_MEDIA_TYPE) == screenIdentity.mediaType &&
        state.getString(STATE_IDENTITY_ORIGIN) == screenIdentity.origin.name

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        attachMediaListComposeHost()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    display.collect { snapshot ->
                        if (snapshot != null) {
                            scoreFormat.value = snapshot.scoreFormat
                            submitStateList(snapshot.rows, snapshot.entries)
                            if (snapshot.rows.isEmpty()) {
                                showEmpty(getString(R.string.layout_empty_response))
                            } else {
                                updateUI()
                            }
                        }
                    }
                }
                launch {
                    mediaListViewModel.state.collect { state ->
                        when (state) {
                            is MediaListViewModel.UiState.Loading -> {
                                // Compose renders initial loading; the refresh host keeps loaded rows visible.
                            }
                            is MediaListViewModel.UiState.Success -> {
                                state.pageInfo?.let { pageState.setPageInfo(it.toPageInfo()) }
                            }
                            is MediaListViewModel.UiState.Error -> {
                                showError(state.message)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun attachMediaListComposeHost() {
        listComposeView.setContent {
            val preferences = com.mxt.anitrend.ui.preferences.observedUiPreferences()
            AniTrendTheme(theme = preferences.theme) {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (isUnifiedDestination) {
                        SingleChoiceFilterChips(
                            options = mediaListStatusFilterOptions,
                            selected = statusIn,
                            label = { status ->
                                if (status == null) {
                                    stringResource(R.string.media_status_all)
                                } else {
                                    stringResource(EnumLabels.mediaListStatus(status) ?: EnumLabels.unknown)
                                }
                            },
                            onSelected = ::selectStatusFilter,
                        )
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        ListSurfaceContent {
                            val items = renderedItems.value
                            val restoreAnchor = pendingViewportRestore.value
                            Box(modifier = Modifier.fillMaxSize()) {
                                MediaListGrid(
                                    items = items,
                                    style = preferences.listViewStyle,
                                    scoreFormat = scoreFormat.value,
                                    modifier = Modifier.fillMaxSize(),
                                    listState = mediaListState,
                                    onIncrement = ::incrementMediaProgress,
                                    onIncrementBusy = ::showIncrementBusy,
                                    onIncrementLimit = ::showIncrementLimit,
                                    onOpenMedia = ::openMedia,
                                    onOpenManage = ::openManage,
                                )
                                val savedViewport = savedViewportToRestore
                                LaunchedEffect(items, restoreAnchor, savedViewport) {
                                    if (restoreAnchor != null) {
                                        savedViewportToRestore = null
                                        restoreViewportAnchor(restoreAnchor)
                                    } else if (savedViewport != null && items.isNotEmpty()) {
                                        mediaListState.scrollToItem(
                                            savedViewport.index.coerceIn(0, items.lastIndex),
                                            savedViewport.offset,
                                        )
                                        savedViewportToRestore = null
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        swipeRefreshLayout.scrollBoundary = { direction ->
            if (direction < 0) mediaListState.canScrollBackward else mediaListState.canScrollForward
        }
    }

    private fun showIncrementBusy() {
        val context = context ?: return
        Toast.makeText(context, R.string.busy_please_wait, Toast.LENGTH_SHORT).show()
    }

    private fun showIncrementLimit() {
        val context = context ?: return
        Toast.makeText(
            context,
            if (mediaType == KeyUtil.ANIME) {
                R.string.text_unable_to_increment_episodes
            } else {
                R.string.text_unable_to_increment_chapters
            },
            Toast.LENGTH_SHORT,
        ).show()
    }

    override fun onDestroyView() {
        swipeRefreshLayout.scrollBoundary = null
        super.onDestroyView()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_PENDING_FILTER, pendingFilter?.name)
        outState.putString(STATE_PENDING_REQUEST_ID, pendingFilterRequestId)
        if (isUnifiedDestination) {
            outState.putString(STATE_STATUS, statusIn)
            outState.putLong(STATE_IDENTITY_USER_ID, screenIdentity.userId)
            outState.putString(STATE_IDENTITY_USER_NAME, screenIdentity.userName)
            outState.putString(STATE_IDENTITY_MEDIA_TYPE, screenIdentity.mediaType)
            outState.putString(STATE_IDENTITY_ORIGIN, screenIdentity.origin.name)
            outState.putInt(STATE_SCROLL_INDEX, mediaListState.firstVisibleItemIndex)
            outState.putInt(STATE_SCROLL_OFFSET, mediaListState.firstVisibleItemScrollOffset)
        }
    }

    private fun applyFilterResult(result: MediaFilterSheetResult) {
        val active = pendingFilter ?: return
        if (!shouldAcceptFilterResult(active.name, pendingFilterRequestId, result)) return
        pendingFilter = null
        pendingFilterRequestId = null
        if (result.action == MediaFilterSheetResult.ACTION_CANCEL) return
        val selectedIndex = result.selectedIndices.firstOrNull() ?: -1
        when (active) {
            MediaListFilterKind.SORT -> {
                val (changed, value) = resolveSingleFilterValue(
                    result.action,
                    selectedIndex,
                    KeyUtil.MediaListSortType,
                    KeyUtil.PROGRESS,
                )
                if (changed && value != null) settings.mediaListSort = value
            }
            MediaListFilterKind.ORDER -> {
                val (changed, value) = resolveSingleFilterValue(
                    result.action,
                    selectedIndex,
                    mediaFilterSortOrders,
                    KeyUtil.DESC,
                )
                if (changed && value != null) settings.saveSortOrder(value)
            }
        }
    }

    private fun showFilterSheet(
        kind: MediaListFilterKind,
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

    fun applySearchQuery(searchQuery: String?) {
        onSearchQueryChanged(searchQuery)
    }

    @Deprecated("Deprecated in Java")
    override fun onCreateOptionsMenu(
        menu: Menu,
        inflater: MenuInflater,
    ) {
        @Suppress("DEPRECATION")
        super.onCreateOptionsMenu(menu, inflater)
        menu.findItem(R.id.action_genre).isVisible = false
        menu.findItem(R.id.action_tag).isVisible = false
        menu.findItem(R.id.action_type).isVisible = false
        menu.findItem(R.id.action_year).isVisible = false
        menu.findItem(R.id.action_status).isVisible = false
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        val ctx = context ?: return super.onOptionsItemSelected(item)
        when (item.itemId) {
            R.id.action_sort -> {
                showFilterSheet(
                    MediaListFilterKind.SORT,
                    R.string.app_filter_sort,
                    KeyUtil.MediaListSortType.map { value ->
                        ctx.getString(EnumLabels.sort(value) ?: EnumLabels.unknown)
                    },
                    listOf(CompatUtil.getIndexOf(KeyUtil.MediaListSortType, settings.mediaListSort)),
                    multiSelect = false,
                )
                return true
            }
            R.id.action_order -> {
                showFilterSheet(
                    MediaListFilterKind.ORDER,
                    R.string.app_filter_order,
                    CompatUtil.getStringList(ctx, R.array.order_by_types),
                    listOf(CompatUtil.getIndexOf(mediaFilterSortOrders, settings.sortOrder)),
                    multiSelect = false,
                )
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    private fun selectStatusFilter(value: String?) {
        if (statusIn == value) return
        statusIn = value
        pendingViewportAnchor = null
        pendingViewportRestore.value = null
        savedViewportToRestore = null
        clearListContent()
        submitStateList(emptyList(), emptyList())
        viewLifecycleOwner.lifecycleScope.launch { mediaListState.scrollToItem(0) }
        onRefresh()
    }

    override fun updateUI() {
        // The filtered display snapshot owns the content/empty decision.
        // This method ends refresh/loading and reveals the successful list surface.
        if (swipeRefreshLayout.isRefreshing()) {
            swipeRefreshLayout.setRefreshing(false)
        } else if (swipeRefreshLayout.isLoading()) {
            swipeRefreshLayout.setLoading(false)
        }
        showContent()
    }

    override fun makeRequest() {
        mediaListViewModel.load(userId, userName, mediaType, statusIn)
    }

    override fun onSharedPreferenceChanged(
        sharedPreferences: SharedPreferences,
        key: String?,
    ) {
        if (key != null && isFilterableEnabled && GraphUtil.isKeyFilter(key)) {
            val mediaListSort = settings.mediaListSort ?: KeyUtil.PROGRESS
            if (CompatUtil.equals(key, Settings._mediaListSort) && MediaListUtil.isTitleSort(mediaListSort)) {
                swipeRefreshLayout.setRefreshing(true)
                mediaListViewModel.onSortPreferenceChanged()
            } else {
                clearListContent()
                submitStateList(emptyList(), emptyList())
                onRefresh()
            }
        }
    }

    /** No-op: StateFlow collector above handles the response. */
    override fun onChanged(value: MediaListCollectionPageResult?) = Unit

    protected fun submitStateList(
        rendered: List<MediaListItemUiModel>,
        entries: List<MediaListRecord>? = null,
    ) {
        if (entries != null) {
            latestEntries = entries
        }
        renderedItems.value = rendered
        pendingViewportAnchor?.takeIf(::isMutationApplied)?.let { anchor ->
            pendingViewportRestore.value = anchor
        }
    }

    private fun captureViewportAnchor(targetMediaId: Long) {
        val position = mediaListState.firstVisibleItemIndex
        val item = renderedItems.value.getOrNull(position) ?: return
        pendingViewportAnchor = PendingViewportAnchor(
            anchorMediaId = item.mediaId,
            offset = mediaListState.firstVisibleItemScrollOffset,
            targetMediaId = targetMediaId,
            targetBaselineRevision = latestEntries.firstOrNull { it.mediaId == targetMediaId }?.revision ?: Long.MIN_VALUE,
            predecessorMediaIds = renderedItems.value.take(position).asReversed().map(MediaListItemUiModel::mediaId),
        )
    }

    private fun isMutationApplied(anchor: PendingViewportAnchor): Boolean {
        val targetEntry = latestEntries.firstOrNull { it.mediaId == anchor.targetMediaId }
        return targetEntry == null || targetEntry.revision > anchor.targetBaselineRevision
    }

    private suspend fun restoreViewportAnchor(anchor: PendingViewportAnchor) {
        if (pendingViewportAnchor != anchor || !isMutationApplied(anchor)) return
        val itemPosition = sequenceOf(anchor.anchorMediaId)
            .plus(anchor.predecessorMediaIds.asSequence())
            .map { mediaId -> renderedItems.value.indexOfFirst { it.mediaId == mediaId } }
            .firstOrNull { it >= 0 }
        mediaListState.scrollToItem(itemPosition ?: 0, if (itemPosition == null) 0 else anchor.offset)
        pendingViewportAnchor = null
        pendingViewportRestore.value = null
    }

    override fun onStart() {
        super.onStart()
        if (latestEntries.isEmpty()) {
            showLoading()
            onRefresh()
        } else {
            updateUI()
        }
    }

    private fun openMedia(item: MediaListItemUiModel) {
        navigateToMedia(MediaScreenParam(item.mediaId, item.mediaType))
    }

    private fun openManage(item: MediaListItemUiModel) {
        if (!settings.isAuthenticated) {
            context?.let {
                Toast.makeText(it, R.string.info_login_req, Toast.LENGTH_SHORT).show()
            }
            return
        }

        val host = activity ?: return
        mediaActionUtil =
            MediaActionUtil
                .Builder()
                .setId(item.mediaId)
                .build(host)
        mediaActionUtil.startSeriesAction()
    }

    protected open fun incrementMediaProgress(item: MediaListItemUiModel) {
        val entry = latestEntries.firstOrNull { record ->
            record.id == item.id || record.mediaId == item.mediaId
        } ?: return
        dispatchIncrement(entry)
    }

    /**
     * Dispatches an increment mutation through the shared mutation path.
     * Subclasses that resolve entries from their own ViewModel state (for
     * example the Airing list) reuse this dispatch instead of duplicating it.
     */
    protected fun dispatchIncrement(entry: MediaListRecord) {
        captureViewportAnchor(entry.mediaId)
        mediaListMutationViewModel.increment(buildIncrementMediaProgressCommand(entry))
    }
}
