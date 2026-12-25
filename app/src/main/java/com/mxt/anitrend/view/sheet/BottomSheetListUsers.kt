package com.mxt.anitrend.view.sheet

import android.app.Dialog
import android.os.Bundle
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.sheet.BottomSheetBase
import com.mxt.anitrend.data.DatabaseHelper
import com.mxt.anitrend.data.store.mutation.MutationResult
import com.mxt.anitrend.data.store.user.UserStore
import com.mxt.anitrend.databinding.BottomSheetListBinding
import com.mxt.anitrend.domain.model.UserRecord
import com.mxt.anitrend.model.entity.base.UserBase
import com.mxt.anitrend.model.entity.container.body.PageContainer
import com.mxt.anitrend.navigation.extension.screenParam
import com.mxt.anitrend.navigation.extension.screenParamKey
import com.mxt.anitrend.navigation.model.UserListScreenParam
import com.mxt.anitrend.navigation.model.UserScreenParam
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.paging.LoadStateFooter
import com.mxt.anitrend.ui.paging.LoadStateFooterUiState
import com.mxt.anitrend.ui.state.EmptyState
import com.mxt.anitrend.ui.state.ErrorState
import com.mxt.anitrend.ui.state.LoadingState
import com.mxt.anitrend.ui.user.UserList
import com.mxt.anitrend.ui.user.UserRowUiState
import com.mxt.anitrend.util.KeyUtil

import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.viewmodel.UserListViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import timber.log.Timber

private const val USER_LIST_VISIBLE_THRESHOLD = 9

/** Bottom sheet displaying a paged list of users. */
class BottomSheetListUsers : BottomSheetBase<PageContainer<UserBase>>() {
    @VisibleForTesting
    internal val userListState = LazyGridState()

    @VisibleForTesting
    internal val userItems = mutableStateOf(emptyList<UserRowUiState>())
    private var isLoading by mutableStateOf(true)
    private var appendError by mutableStateOf(false)
    private var initialError by mutableStateOf<String?>(null)
    private var appendErrorMessage by mutableStateOf<String?>(null)
    private var hasMore = true
    private var activeQuery: UserListViewModel.Query? = null
    private var activeRequest: UserListViewModel.RequestIdentity? = null
    private var lastAppliedRequestId: Long? = null
    private var requestedPage = 1
    private var searchText by mutableStateOf("")

    private var count: Int = 0
    private var userId: Long = 0
    private var onUserClick: ((UserScreenParam) -> Unit)? = null

    @KeyUtil.RequestType
    private var requestType: Int = 0

    private val databaseHelper: DatabaseHelper by inject()
    private val userStore: UserStore by inject()
    private val userListViewModel: UserListViewModel by viewModel()
    private val settings: Settings by inject()

    /** Factory and argument helpers for the user list sheet. */
    companion object {
        private const val STATE_SEARCH_QUERY = "user_list_search_query"

        /** Creates a user list sheet with the supplied arguments. */
        @JvmStatic
        fun newInstance(bundle: Bundle): BottomSheetListUsers = BottomSheetListUsers().apply {
            arguments = bundle
        }

        /**
         * Resolves the user-list identity from the sheet arguments.
         *
         * The typed [UserListScreenParam] takes precedence only when valid (positive
         * user id); otherwise the legacy [KeyUtil.arg_userId] / [KeyUtil.arg_request_type]
         * extras are bridged with their exact raw values (absent resolves to 0,
         * explicit zero or negative ids pass through, mirroring the pre-refactor
         * getter). The model count stays on the legacy channel (toolbar presentation).
         */
        fun fromBundle(bundle: Bundle?): UserListScreenParam? = resolve(
            typed = bundle?.screenParam<UserListScreenParam>(),
            legacyUserId = bundle?.getLong(KeyUtil.arg_userId) ?: 0L,
            legacyRequestType = bundle?.getInt(KeyUtil.arg_request_type) ?: 0,
        )

        @VisibleForTesting
        internal fun resolve(typed: UserListScreenParam?, legacyUserId: Long, legacyRequestType: Int): UserListScreenParam? {
            typed?.let { param ->
                if (param.userId > 0) return param
                // Typed param present but invalid: fall through to the exact raw legacy values.
            }
            return UserListScreenParam(userId = legacyUserId, requestType = legacyRequestType)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fromBundle(arguments)?.let { args ->
            userId = args.userId
            requestType = args.requestType
        }
        count = arguments?.getInt(KeyUtil.arg_model) ?: 0
        activeQuery = currentQuery()
        searchText = savedInstanceState?.getString(STATE_SEARCH_QUERY).orEmpty()
        searchQuery = searchText
        observeUserStore()
        observeViewModelState()
    }

    /** Dispatches follow work from the ViewModel; UserStore alone commits displayed state. */
    private fun toggleFollow(userId: Long) {
        val operation = userListViewModel.toggleFollow(userId) ?: return
        lifecycleScope.launch {
            reportFollowFailure(operation.await()) { message ->
                context?.let {
                    Toast.makeText(it, message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    /** Tracks committed follow changes for users currently represented by the list. */
    private fun observeUserStore() {
        lifecycleScope.launch {
            userStore.state.collect { state ->
                state.usersById.values.forEach(::rebindUserIfPresent)
            }
        }
    }

    private fun rebindUserIfPresent(record: UserRecord) {
        val rows = userItems.value
        val index = rows.indexOfFirst { it.model.id == record.id }
        if (index < 0) return
        val updatedState = rows[index].withCommittedFollowState(record) ?: return
        userItems.value =
            rows.mapIndexed { position, item ->
                if (position == index) updatedState else item
            }
    }

    private fun rebindPendingFollowIds(pendingIds: Set<Long>) {
        var changed = false
        val updated = userItems.value.map { item ->
            val isFollowPending = item.model.id in pendingIds
            if (item.isFollowPending == isFollowPending) return@map item
            changed = true
            item.copy(isFollowPending = isFollowPending)
        }
        if (changed) userItems.value = updated
    }

    /**
     * Renders the ViewModel's terminal states into the dialog's content.
     *
     * This dialog attaches its content in [onCreateDialog] via `dialog.setContentView`
     * and never creates a fragment view, so [onViewCreated] (and with it
     * `viewLifecycleOwner`) never runs. Collection therefore starts on the fragment
     * lifecycle from [onCreate]: [repeatOnLifecycle] begins collecting exactly when the
     * dialog is started and cancels when it is dismissed, so a terminal state is
     * rendered while the dialog is visible, a dismissed dialog never renders a late
     * response, and no collector outlives the fragment.
     */
    private fun observeViewModelState() {
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    userListViewModel.pendingFollowIds.collect(::rebindPendingFollowIds)
                }
                userListViewModel.state.collect { state ->
                    when (state) {
                        UserListViewModel.UiState.Idle -> Unit
                        is UserListViewModel.UiState.Loading -> {
                            if (!isActiveRequest(state.request)) return@collect
                            requestedPage = state.request.page
                            isLoading = true
                            initialError = null
                            appendError = false
                        }
                        is UserListViewModel.UiState.Success -> {
                            if (!isActiveRequest(state.request)) return@collect
                            // StateFlow replays the last success after STOP/START. Do
                            // not append that same page to the accumulated grid twice.
                            if (lastAppliedRequestId == state.request.requestId) return@collect
                            lastAppliedRequestId = state.request.requestId
                            requestedPage = state.request.page
                            onChanged(state)
                        }
                        is UserListViewModel.UiState.Error -> {
                            if (!isActiveRequest(state.request)) return@collect
                            requestedPage = state.request.page
                            showError(state.message)
                        }
                    }
                }
            }
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState)
        val binding = BottomSheetListBinding.inflate(layoutInflater)
        dialog.setContentView(binding.root)
        binding.userListComposeView.apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                val nestedScrollInterop = rememberNestedScrollInteropConnection()
                LaunchedEffect(userListState) {
                    snapshotFlow {
                        val layoutInfo = userListState.layoutInfo
                        layoutInfo.visibleItemsInfo.lastOrNull()?.index?.let { lastVisibleIndex ->
                            layoutInfo.totalItemsCount to lastVisibleIndex
                        }
                    }.distinctUntilChanged().collect { visibleRange ->
                        if (
                            visibleRange != null &&
                            visibleRange.first - visibleRange.second - 1 <= USER_LIST_VISIBLE_THRESHOLD
                        ) {
                            onLoadMore()
                        }
                    }
                }
                AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Column(Modifier.fillMaxSize()) {
                            UserSheetHeader(
                                title = getString(mTitle, count),
                                query = searchText,
                                onQueryChange = { value ->
                                    searchText = value
                                    searchQuery = value
                                },
                                onSearch = {
                                    searchQuery = searchText
                                    onRefresh()
                                },
                                onClose = { closeDialog() },
                            )
                            Box(
                                Modifier.fillMaxWidth().weight(1f).nestedScroll(nestedScrollInterop),
                            ) {
                                when {
                                    isLoading && userItems.value.isEmpty() ->
                                        LoadingState(
                                            modifier = Modifier.fillMaxSize(),
                                            placeholder = { UserListLoadingPlaceholder() },
                                        )
                                    initialError != null && userItems.value.isEmpty() ->
                                        ErrorState(
                                            message = initialError.orEmpty(),
                                            onRetry = ::onRefresh,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    userItems.value.isEmpty() ->
                                        EmptyState(
                                            title = stringResource(R.string.layout_empty_response),
                                            actionLabel = stringResource(R.string.try_again),
                                            onAction = ::onRefresh,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    else ->
                                        Column(Modifier.fillMaxSize()) {
                                            UserList(
                                                modifier = Modifier.weight(1f),
                                                items = userItems.value,
                                                listState = userListState,
                                                currentUser = databaseHelper.currentUser,
                                                onUserClick = { userId ->
                                                    onUserClick?.let { openUser ->
                                                        openUser(UserScreenParam(userId))
                                                        dismiss()
                                                    }
                                                },
                                                onToggleFollow = ::toggleFollow,
                                            )
                                            appendErrorMessage?.let { message ->
                                                Text(
                                                    text = message,
                                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                                    color = MaterialTheme.colorScheme.error,
                                                )
                                            }
                                            if (isLoading || appendError) {
                                                LoadStateFooter(
                                                    state = LoadStateFooterUiState(
                                                        showLoading = isLoading,
                                                        showRetry = appendError,
                                                    ),
                                                    onRetry = ::retryFailedRequest,
                                                )
                                            }
                                        }
                                }
                            }
                        }
                    }
                }
            }
        }
        createBottomSheetBehavior(binding.root)
        return dialog
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_SEARCH_QUERY, searchText)
        super.onSaveInstanceState(outState)
    }

    override fun onStart() {
        super.onStart()
        if (userItems.value.isEmpty()) {
            onRefresh()
        } else {
            updateUI()
        }
    }

    private fun updateUI() {
        isLoading = false
        initialError = null
        appendError = false
        appendErrorMessage = null
    }

    private fun onRefresh() {
        presenter.onRefreshPage()
        hasMore = true
        isLoading = true
        initialError = null
        appendError = false
        appendErrorMessage = null
        makeRequest()
    }

    private fun onLoadMore() {
        if (isLoading || !hasMore) return
        presenter.currentPage++
        isLoading = true
        makeRequest()
    }

    /** Loads the current user list page according to the configured request type. */
    fun makeRequest() {
        isLoading = true
        initialError = null
        appendError = false
        appendErrorMessage = null
        val page = presenter.currentPage
        requestedPage = page
        val query = currentQuery()
        if (query == null) {
            Timber.w("Unknown requestType: %s in BottomSheetListUsers", requestType)
            activeQuery = null
            activeRequest = null
            showError(getString(R.string.text_unknown_error))
            return
        }
        activeQuery = query
        userListViewModel.load(query = query, page = page) { request ->
            activeQuery = request.query
            activeRequest = request
            requestedPage = request.page
        }
    }

    private fun isActiveRequest(request: UserListViewModel.RequestIdentity): Boolean = request == activeRequest && request.query == activeQuery

    private fun currentQuery(): UserListViewModel.Query? {
        val listType = when (requestType) {
            KeyUtil.USER_FOLLOWERS_REQ -> UserListViewModel.ListType.FOLLOWERS
            KeyUtil.USER_FOLLOWING_REQ -> UserListViewModel.ListType.FOLLOWING
            else -> return null
        }
        return UserListViewModel.Query(
            userId = userId,
            listType = listType,
            perPage = KeyUtil.PAGING_LIMIT,
        )
    }

    private fun retryFailedRequest() {
        if (requestedPage <= 1) {
            onRefresh()
        } else {
            isLoading = true
            makeRequest()
        }
    }

    private fun UserBase.toUserRowUiState(canonicalUsersById: Map<Long, UserRecord>): UserRowUiState = UserRowUiState(
        model = this,
        name = name,
        avatar = avatar,
        isFollowing = canonicalUsersById[id]?.isFollowing ?: isFollowing,
    )

    private fun onPostProcessed(page: Int, content: List<UserBase>?) {
        isLoading = false
        initialError = null
        appendError = false
        appendErrorMessage = null
        val canonicalUsersById = userStore.state.value.usersById
        val mapped = content.orEmpty().map { it.toUserRowUiState(canonicalUsersById) }
        if (page <= 1) {
            // Refresh/retry re-requests page 1; rows must be replaced even by an
            // empty result, or stale rows (and later duplicate keys) survive the
            // refresh and the empty surface never shows.
            userItems.value = mapped
        } else if (mapped.isNotEmpty()) {
            val existing = userItems.value.mapTo(mutableSetOf()) { it.model.id }
            userItems.value = userItems.value + mapped.filter { it.model.id !in existing }
        }
        rebindPendingFollowIds(userListViewModel.pendingFollowIds.value)
        if (mapped.isEmpty()) hasMore = false
    }

    private fun onChanged(state: UserListViewModel.UiState.Success) {
        val container = state.container
        if (container.hasPageInfo()) {
            presenter.setPageInfo(container.pageInfo)
            hasMore = container.pageInfo.hasNextPage()
        } else {
            hasMore = true
        }
        onPostProcessed(state.request.page, container.pageData)
    }

    override fun showError(error: String) {
        super.showError(error)
        isLoading = false
        if (userItems.value.isEmpty()) {
            initialError = error
            appendError = false
            appendErrorMessage = null
        } else {
            initialError = null
            appendError = true
            appendErrorMessage = error
        }
    }

    override fun showEmpty(message: String) {
        super.showEmpty(message)
        isLoading = false
        initialError = null
        appendError = false
        appendErrorMessage = null
    }

    /** Builds a user list sheet and configures its navigation callback. */
    class Builder : BottomSheetBuilder() {
        private var onUserClick: ((UserScreenParam) -> Unit)? = null

        override fun build(): BottomSheetBase<*> {
            // Typed identity write at the production entry point, derived from the
            // legacy setters; the legacy keys are retained for pre-migration readers.
            bundle.putParcelable(
                screenParamKey<UserListScreenParam>(),
                UserListScreenParam(
                    userId = bundle.getLong(KeyUtil.arg_userId, 0L),
                    requestType = bundle.getInt(KeyUtil.arg_request_type, 0),
                ),
            )
            return newInstance(bundle).also { instance ->
                instance.onUserClick = onUserClick
            }
        }

        /** Sets the callback invoked when a user is selected. */
        fun setOnUserClick(listener: (UserScreenParam) -> Unit): Builder {
            onUserClick = listener
            return this
        }

        /** Sets the user id whose followers or following are loaded. */
        fun setUserId(userId: Long): Builder {
            bundle.putLong(KeyUtil.arg_userId, userId)
            return this
        }

        /** Sets the count displayed in the sheet title. */
        fun setModelCount(count: Int): Builder {
            bundle.putInt(KeyUtil.arg_model, count)
            return this
        }

        /** Sets whether followers or following should be requested. */
        fun setRequestType(
            @KeyUtil.RequestType requestType: Int,
        ): Builder {
            bundle.putInt(KeyUtil.arg_request_type, requestType)
            return this
        }
    }
}

@Composable
internal fun UserSheetHeader(
    title: String,
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onClose: () -> Unit,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                modifier = Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
            IconButton(onClick = onClose) {
                Icon(
                    painter = painterResource(R.drawable.ic_close_grey_600_24dp),
                    contentDescription = stringResource(R.string.Dismiss),
                )
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            placeholder = { Text(stringResource(R.string.action_search)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = {
                    onSearch()
                    keyboardController?.hide()
                },
            ),
            trailingIcon = {
                if (query.isNotEmpty()) {
                    TextButton(onClick = { onQueryChange("") }) {
                        Text(stringResource(R.string.dialog_button_clear))
                    }
                }
            },
        )
        HorizontalDivider()
    }
}

@Composable
private fun UserListLoadingPlaceholder() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        repeat(6) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(48.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.medium),
                )
                Spacer(Modifier.width(16.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(0.68f)
                            .height(18.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.extraSmall),
                    )
                    Box(
                        Modifier
                            .fillMaxWidth(0.42f)
                            .height(14.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.extraSmall),
                    )
                }
            }
        }
    }
}

/**
 * Returns an immutable row projection converged to a committed store record.
 */
internal fun UserRowUiState.withCommittedFollowState(record: UserRecord?): UserRowUiState? {
    if (record == null || record.id != model.id || isFollowing == record.isFollowing) return null
    return copy(isFollowing = record.isFollowing)
}

/**
 * Surfaces a failed follow mutation through the sheet's notification convention.
 *
 * A successful mutation commits to [com.mxt.anitrend.data.store.user.UserStore] and
 * converges the displayed rows via [BottomSheetListUsers.observeUserStore], so only
 * failures need explicit reporting here: a failed mutation commits nothing and would
 * otherwise stay silent unless the current owner displays its result. Success results are
 * intentionally not surfaced.
 */
@VisibleForTesting
internal fun reportFollowFailure(
    result: MutationResult,
    notify: (String) -> Unit,
) {
    if (result is MutationResult.Failure) {
        notify(result.message)
    }
}
