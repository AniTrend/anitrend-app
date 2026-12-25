package com.mxt.anitrend.view.fragment.detail

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.fragment.FragmentBaseList
import com.mxt.anitrend.data.mapper.toPageInfo
import com.mxt.anitrend.domain.model.NotificationItemUiModel
import com.mxt.anitrend.domain.model.NotificationPageResult
import com.mxt.anitrend.domain.model.NotificationRecord
import com.mxt.anitrend.domain.model.commentActivityId
import com.mxt.anitrend.navigation.extension.navigateToComment
import com.mxt.anitrend.navigation.extension.navigateToMedia
import com.mxt.anitrend.navigation.extension.navigateToProfile
import com.mxt.anitrend.navigation.model.CommentScreenParam
import com.mxt.anitrend.navigation.model.MediaScreenParam
import com.mxt.anitrend.navigation.model.UserScreenParam
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.media.ManualGridAppendGate
import com.mxt.anitrend.ui.notification.NotificationList
import com.mxt.anitrend.util.CompatUtil
import com.mxt.anitrend.util.KeyUtil

import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.util.media.MediaActionUtil
import com.mxt.anitrend.viewmodel.NotificationViewModel
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel

/**
 * Created by max on 2017/12/06.
 * NotificationFragment
 *
 * The ViewModel owns immutable paging snapshots and notification read-state
 * projection. The fragment renders those rows and forwards actions to the owner;
 * it does not access ObjectBox or update cached user data directly.
 */

class NotificationFragment : FragmentBaseList<NotificationItemUiModel, NotificationPageResult>() {

    private val settings: Settings by inject()

    private val notificationViewModel: NotificationViewModel by viewModel()

    private val items = mutableStateOf(emptyList<NotificationItemUiModel>())
    private val notificationListState = LazyGridState()
    private val appendGate = ManualGridAppendGate()

    /** Configures the notification menu. */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        isPager = true
        setInflateMenu(R.menu.notification_menu)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        listComposeView.setContent {
            AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                ListSurfaceContent {
                    NotificationList(
                        items = items.value,
                        listState = notificationListState,
                        onRowClick = ::onNotificationRowClick,
                        onAvatarClick = ::onNotificationAvatarClick,
                        onRowLongClick = ::onNotificationLongClick,
                        onLoadMore = ::onComposeLoadMore,
                    )
                }
            }
        }
        swipeRefreshLayout.scrollBoundary = { direction ->
            if (direction < 0) notificationListState.canScrollBackward else notificationListState.canScrollForward
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                notificationViewModel.state.collect { state ->
                    when (state) {
                        is NotificationViewModel.UiState.Loading -> {
                            applySnapshot(state.snapshot)
                            state.request?.let { request ->
                                pageState.currentPage = request.page
                                pageState.currentOffset = (request.page - 1) * KeyUtil.PAGING_LIMIT
                                if (request.page > 1) appendGate.onRequestStarted()
                            }
                            if (items.value.isEmpty()) showLoading() else showContent()
                        }
                        is NotificationViewModel.UiState.Success -> handleSuccess(state)
                        is NotificationViewModel.UiState.Error -> handleError(state)
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        @Suppress("DEPRECATION")
        if (!isMenuDisabled) {
            setHasOptionsMenu(true)
        }
        val state = notificationViewModel.state.value
        when (state) {
            is NotificationViewModel.UiState.Loading -> {
                applySnapshot(state.snapshot)
                state.request?.let { request ->
                    pageState.currentPage = request.page
                    pageState.currentOffset = (request.page - 1) * KeyUtil.PAGING_LIMIT
                    if (request.page > 1) appendGate.onRequestStarted()
                }
                if (items.value.isEmpty()) {
                    showLoading()
                    if (state.request == null) onRefresh()
                } else {
                    showContent()
                }
            }
            is NotificationViewModel.UiState.Success -> {
                appendGate.onRequestSucceeded(state.snapshot.lastPageUniqueCount)
                updateUI()
            }
            is NotificationViewModel.UiState.Error -> handleError(state)
        }
    }

    override fun onResume() {
        super.onResume()
        notificationViewModel.refreshReadState()
    }

    /**
     * Is automatically called in the @onStart Method if overridden in list implementation
     */
    override fun updateUI() {
        if (swipeRefreshLayout.isRefreshing()) {
            swipeRefreshLayout.setRefreshing(false)
        } else if (swipeRefreshLayout.isLoading()) {
            swipeRefreshLayout.setLoading(false)
        }
        if (items.value.isNotEmpty()) {
            showContent()
        } else {
            showEmpty(getString(R.string.layout_empty_response))
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        @Suppress("DEPRECATION")
        super.onCreateOptionsMenu(menu, inflater)
        menu.findItem(R.id.action_mark_all).isVisible = true
    }

    @Deprecated("Deprecated in Java")
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == R.id.action_mark_all) {
            if (items.value.isNotEmpty()) {
                notificationViewModel.markAllAsRead()
            } else {
                context?.also {
                    Toast.makeText(it, R.string.text_activity_loading, Toast.LENGTH_SHORT).show()
                }
            }
            return true
        }
        @Suppress("DEPRECATION")
        return super.onOptionsItemSelected(item)
    }
    override fun makeRequest() {
        val page = pageState.currentPage
        pageState.currentOffset = (page - 1) * KeyUtil.PAGING_LIMIT
        if (page > 1) appendGate.onRequestStarted()
        notificationViewModel.load(page = page, isRefresh = false)
    }

    override fun onRefresh() {
        isLimit = false
        pageState.onRefreshPage()
        appendGate.onRequestSucceeded(itemsInPage = 1)
        if (items.value.isEmpty()) showLoading()
        notificationViewModel.load(page = 1, isRefresh = true)
    }

    private fun onComposeLoadMore() {
        val state = notificationViewModel.state.value
        if (
            state is NotificationViewModel.UiState.Loading ||
            state is NotificationViewModel.UiState.Error ||
            !state.snapshot.hasMore ||
            !appendGate.canRequestNextPage
        ) {
            return
        }
        val page = state.snapshot.nextPage
        pageState.currentPage = page
        pageState.currentOffset = (page - 1) * KeyUtil.PAGING_LIMIT
        appendGate.onRequestStarted()
        swipeRefreshLayout.setLoading(true)
        notificationViewModel.load(page = page, isRefresh = false)
    }

    private fun handleSuccess(state: NotificationViewModel.UiState.Success) {
        applySnapshot(state.snapshot)
        appendGate.onRequestSucceeded(state.snapshot.lastPageUniqueCount)
        if (items.value.isEmpty()) {
            setLimitReached()
            showEmpty(getString(R.string.layout_empty_response))
        } else {
            updateUI()
        }
    }

    private fun handleError(state: NotificationViewModel.UiState.Error) {
        applySnapshot(state.snapshot)
        pageState.currentPage = state.request.page
        pageState.currentOffset = (state.request.page - 1) * KeyUtil.PAGING_LIMIT
        if (state.request.page > 1) appendGate.onRequestFailed()
        showError(state.message)
    }

    private fun applySnapshot(snapshot: NotificationViewModel.Snapshot) {
        pageState.setPageInfo(snapshot.pageInfo?.toPageInfo())
        if (snapshot.lastLoadedPage > 0) {
            pageState.currentPage = snapshot.lastLoadedPage
            pageState.currentOffset = (snapshot.lastLoadedPage - 1) * KeyUtil.PAGING_LIMIT
        }
        items.value = snapshot.notifications
    }

    /** No-op: StateFlow collector above handles the response. */
    override fun onChanged(value: NotificationPageResult?) = Unit

    private fun onNotificationRowClick(item: NotificationItemUiModel) {
        notificationViewModel.markAsRead(item.id)
        dispatchNotificationTarget(item, avatarClicked = false)
    }

    private fun onNotificationAvatarClick(item: NotificationItemUiModel) {
        notificationViewModel.markAsRead(item.id)
        dispatchNotificationTarget(item, avatarClicked = true)
    }

    private fun dispatchNotificationTarget(item: NotificationItemUiModel, avatarClicked: Boolean) {
        val host = activity ?: return
        val record = item.record
        val intent: Intent
        if (avatarClicked &&
            !CompatUtil.equals(record.type, KeyUtil.AIRING) &&
            !CompatUtil.equals(record.type, KeyUtil.RELATED_MEDIA_ADDITION) &&
            !CompatUtil.equals(record.type, KeyUtil.MEDIA_DATA_CHANGE) &&
            !CompatUtil.equals(record.type, KeyUtil.MEDIA_DELETION) &&
            !CompatUtil.equals(record.type, KeyUtil.MEDIA_MERGE)
        ) {
            navigateToProfile(UserScreenParam(record.user?.id ?: 0L))
        } else {
            when (record.type) {
                KeyUtil.ACTIVITY_MESSAGE -> {
                    openCommentDestination(record)
                }
                KeyUtil.FOLLOWING -> {
                    navigateToProfile(UserScreenParam(record.user?.id ?: 0L))
                }
                KeyUtil.ACTIVITY_MENTION -> {
                    openCommentDestination(record)
                }
                KeyUtil.AIRING,
                KeyUtil.RELATED_MEDIA_ADDITION,
                KeyUtil.MEDIA_DATA_CHANGE,
                KeyUtil.MEDIA_DELETION,
                KeyUtil.MEDIA_MERGE,
                -> {
                    if (record.media != null) {
                        navigateToMedia(MediaScreenParam(record.media.id, record.media.type))
                    }
                }
                KeyUtil.ACTIVITY_LIKE -> {
                    openCommentDestination(record)
                }
                KeyUtil.ACTIVITY_REPLY, KeyUtil.ACTIVITY_REPLY_SUBSCRIBED -> {
                    openCommentDestination(record)
                }
                KeyUtil.ACTIVITY_REPLY_LIKE -> {
                    openCommentDestination(record)
                }
                KeyUtil.THREAD_SUBSCRIBED,
                KeyUtil.THREAD_LIKE,
                -> {
                    intent = Intent(Intent.ACTION_VIEW)
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    intent.data = Uri.parse(
                        "https://anilist.co/forum/thread/${record.threadId ?: 0L}",
                    )
                    startActivity(intent)
                }
                KeyUtil.THREAD_COMMENT_MENTION,
                KeyUtil.THREAD_COMMENT_REPLY,
                KeyUtil.THREAD_COMMENT_LIKE,
                -> {
                    intent = Intent(Intent.ACTION_VIEW)
                    intent.data = Uri.parse(
                        "https://anilist.co/forum/thread/${record.threadId ?: 0L}/comment/${record.commentId ?: 0L}",
                    )
                    startActivity(intent)
                }
            }
        }
    }

    private fun openCommentDestination(record: NotificationRecord) {
        // A null activity id means the referenced activity was deleted; the comment
        // screen cannot recover from a missing id, so show the message and stay put.
        val activityId = record.commentActivityId()
        if (activityId == null) {
            context?.also {
                Toast.makeText(it, R.string.text_activity_loading, Toast.LENGTH_SHORT).show()
            }
            return
        }
        navigateToComment(CommentScreenParam(activityId))
    }

    private fun onNotificationLongClick(item: NotificationItemUiModel) {
        val record = item.record
        if (CompatUtil.equals(record.type, KeyUtil.AIRING)) {
            notificationViewModel.markAsRead(item.id)
            record.media?.also {
                if (settings.isAuthenticated) {
                    val host = activity ?: return
                    mediaActionUtil = MediaActionUtil.Builder()
                        .setId(it.id).build(host)
                    mediaActionUtil.startSeriesAction()
                }
            }
        }
    }

    companion object {

        fun newInstance(): NotificationFragment = NotificationFragment()
    }
}
