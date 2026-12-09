package com.mxt.anitrend.view.fragment.detail

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.fragment.FragmentBase
import com.mxt.anitrend.base.custom.view.container.CustomSwipeRefreshLayout
import com.mxt.anitrend.data.DatabaseHelper
import com.mxt.anitrend.data.mapper.toUserBase
import com.mxt.anitrend.databinding.FragmentCommentBinding
import com.mxt.anitrend.domain.model.FeedItemUiModel
import com.mxt.anitrend.model.entity.anilist.FeedList
import com.mxt.anitrend.model.entity.anilist.FeedReply
import com.mxt.anitrend.navigation.extension.navigateToMedia
import com.mxt.anitrend.navigation.extension.navigateToProfile
import com.mxt.anitrend.navigation.extension.screenParam
import com.mxt.anitrend.navigation.model.CommentScreenParam
import com.mxt.anitrend.navigation.model.MediaScreenParam
import com.mxt.anitrend.navigation.model.UserScreenParam
import com.mxt.anitrend.ui.composer.ComposerContext
import com.mxt.anitrend.ui.composer.ComposerError
import com.mxt.anitrend.ui.composer.DraftDiscardDialog
import com.mxt.anitrend.ui.composer.MarkdownComposer
import com.mxt.anitrend.ui.composer.toTextFieldValue
import com.mxt.anitrend.ui.composer.updateFrom
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.feed.CommentReplyRowCallbacks
import com.mxt.anitrend.ui.feed.CommentThreadLazyList
import com.mxt.anitrend.ui.feed.FeedRowCallbacks
import com.mxt.anitrend.ui.state.EmptyState
import com.mxt.anitrend.ui.state.ErrorState
import com.mxt.anitrend.ui.state.InlineRetrySnackbar
import com.mxt.anitrend.ui.state.LoadingState
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.util.media.MediaActionUtil
import com.mxt.anitrend.util.markdown.createRouteMarkwon
import com.mxt.anitrend.view.sheet.BottomSheetGiphy
import com.mxt.anitrend.view.sheet.BottomSheetUsers
import com.mxt.anitrend.viewmodel.CommentViewModel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel

class CommentFragment :
    FragmentBase<FeedReply, FeedList>(),
    CustomSwipeRefreshLayout.OnRefreshAndLoadListener {
    private val commentViewModel: CommentViewModel by viewModel()
    private val settings: Settings by inject()
    private val databaseHelper: DatabaseHelper by inject()

    private var _binding: FragmentCommentBinding? = null
    private val binding get() = checkNotNull(_binding)
    private val commentListState = LazyListState()
    private val commentErrorScrollState = ScrollState(0)
    private val retainedErrorScrollState = ScrollState(0)
    private val commentUiState = mutableStateOf<CommentViewModel.CommentUiState?>(null)
    private val commentComposerState = mutableStateOf<CommentViewModel.ComposerState?>(null)
    private var pendingDestinationExit = false
    private val destinationBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            handleDestinationBack()
        }
    }
    private var userActivityId: Long = 0L
    private val feedCallbacks =
        FeedRowCallbacks(
            onToggleLike = { feedId -> viewLifecycleOwner.lifecycleScope.launch { commentViewModel.toggleFeedLike(feedId) } },
            onDelete = ::deleteCurrentFeed,
            onOpenMedia = ::openFeedMedia,
            onOpenComments = {},
            onEdit = { item -> startFeedEdit(item.id) },
            onShowLikes = { item -> showFeedLikes(item.id) },
            onOpenProfile = { _, id -> openProfile(id) },
            onLongPressMedia = { _, item -> onFeedMediaLongPressed(item.id) },
        )

    private val replyCallbacks =
        CommentReplyRowCallbacks(
            onToggleLike = { replyId -> viewLifecycleOwner.lifecycleScope.launch { commentViewModel.toggleReplyLike(replyId) } },
            onDelete = ::deleteCurrentReply,
            onEdit = ::startReplyEdit,
            onMention = ::mentionReply,
            onShowLikes = ::showReplyLikes,
            onOpenProfile = { _, id -> openProfile(id) },
        )

    companion object {
        private const val KEY_PENDING_DESTINATION_EXIT = "comment.pending_destination_exit"

        @JvmStatic
        fun newInstance(params: Bundle): CommentFragment = CommentFragment().apply {
            arguments = params
        }

        /** Legacy compatibility read for callers that still provide arg_id. */
        fun fromBundle(bundle: Bundle?): Long = bundle?.getLong(KeyUtil.arg_id) ?: 0L
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingDestinationExit = savedInstanceState?.getBoolean(KEY_PENDING_DESTINATION_EXIT) == true
        userActivityId = arguments?.screenParam<CommentScreenParam>()?.feedId ?: fromBundle(arguments)
        setInflateMenu(R.menu.custom_menu)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_PENDING_DESTINATION_EXIT, pendingDestinationExit)
    }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentCommentBinding.inflate(inflater, container, false)
        binding.refreshLayout.setOnRefreshAndLoadListener(this)
        binding.refreshLayout.setPermitLoad(false)
        binding.refreshLayout.scrollBoundary = { direction ->
            val state = commentUiState.value
            val initialError = state?.feedItem == null && state?.errorMessage != null
            when (direction) {
                -1 -> if (initialError) {
                    commentErrorScrollState.canScrollBackward
                } else {
                    commentListState.canScrollBackward ||
                        (state?.errorMessage != null && retainedErrorScrollState.canScrollBackward)
                }
                1 -> if (initialError) {
                    commentErrorScrollState.canScrollForward
                } else {
                    commentListState.canScrollForward ||
                        (state?.errorMessage != null && retainedErrorScrollState.canScrollForward)
                }
                else -> false
            }
        }
        commentUiState.value = commentViewModel.state.value
        syncComposerState(commentViewModel.composerState.value)
        binding.commentList.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        binding.commentComposer.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        val markwon = createRouteMarkwon(requireActivity())
        binding.commentList.setContent {
            val nestedScrollInterop = rememberNestedScrollInteropConnection()
            AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                val state = commentUiState.value
                when {
                    state == null || (state.feedItem == null && state.isLoading) -> {
                        LoadingState(modifier = Modifier.fillMaxSize())
                    }
                    state.feedItem == null && state.errorMessage != null -> {
                        ErrorState(
                            message = state.errorMessage,
                            onRetry = ::onRefresh,
                            modifier = Modifier.fillMaxSize().verticalScroll(commentErrorScrollState),
                        )
                    }
                    state.feedItem == null -> {
                        EmptyState(
                            title = stringResource(R.string.layout_empty_response),
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    else -> {
                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val maxErrorHeight = maxHeight * 0.5f
                            Column(modifier = Modifier.fillMaxSize()) {
                                state.errorMessage?.let { error ->
                                    LaunchedEffect(error) { retainedErrorScrollState.scrollTo(0) }
                                    Box(
                                        modifier = Modifier.fillMaxWidth()
                                            .heightIn(max = maxErrorHeight)
                                            .verticalScroll(retainedErrorScrollState),
                                    ) {
                                        InlineRetrySnackbar(
                                            message = error,
                                            onRetry = ::onRefresh,
                                            modifier = Modifier.fillMaxWidth().padding(8.dp),
                                        )
                                    }
                                }
                                CommentThreadLazyList(
                                    feed = state.feedItem,
                                    replies = state.replies,
                                    currentUserId = state.currentUserId,
                                    listState = commentListState,
                                    feedCallbacks = feedCallbacks,
                                    replyCallbacks = replyCallbacks,
                                    markwon = markwon,
                                    modifier = Modifier.weight(1f).nestedScroll(nestedScrollInterop),
                                )
                            }
                        }
                    }
                }
            }
        }
        binding.commentComposer.setContent {
            val draft = commentComposerState.value ?: return@setContent
            val currentDraft by rememberUpdatedState(draft)
            // Operation keys prevent a new reply/edit from inheriting the previous IME composition.
            val composerTextFieldState = key(draft.mode, draft.feedId, draft.replyId) {
                rememberTextFieldState(
                    initialText = draft.value.text,
                    initialSelection = draft.value.selection,
                )
            }
            val composerValue = composerTextFieldState.toTextFieldValue()
            val lastOwnerValue = remember(composerTextFieldState) { mutableStateOf<TextFieldValue?>(null) }
            SideEffect {
                val ownerValue = draft.value
                if (lastOwnerValue.value == null || ownerValue != lastOwnerValue.value) {
                    composerTextFieldState.updateFrom(ownerValue)
                    lastOwnerValue.value = ownerValue
                } else if (composerValue != ownerValue) {
                    lastOwnerValue.value = composerValue
                    onComposerValueChange(composerValue)
                }
            }
            val modalSheetState = rememberModalBottomSheetState(
                skipPartiallyExpanded = true,
                confirmValueChange = { target ->
                    if (target == SheetValue.Hidden && currentDraft.isSubmitting) {
                        false
                    } else if (target == SheetValue.Hidden && currentDraft.isDirty && currentDraft.value.text.isNotBlank()) {
                        requestExpandedComposerDismiss()
                        false
                    } else {
                        true
                    }
                },
            )
            // Restoration must outlive the transient discard dialog.
            val sheetScope = rememberCoroutineScope()
            AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                Column(
                    modifier = Modifier.fillMaxWidth().imePadding().padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    MarkdownComposer(
                        value = draft.value,
                        onValueChange = ::onComposerValueChange,
                        markwon = markwon,
                        context = ComposerContext(
                            heading = when (draft.mode) {
                                CommentViewModel.ComposerMode.Reply -> stringResource(R.string.title_composer_reply)
                                CommentViewModel.ComposerMode.EditFeed -> stringResource(R.string.edit_status_title)
                                CommentViewModel.ComposerMode.EditReply -> stringResource(R.string.title_composer_edit_reply)
                            },
                            replyTo = draft.replyTo,
                            isEditing = draft.isEditing,
                        ),
                        onPickGif = ::openGiphyPicker,
                        modifier = Modifier.fillMaxWidth(),
                        onSubmit = ::submitComposer,
                        isSubmitting = draft.isSubmitting,
                        onCancelEdit = ::cancelComposerEdit.takeIf { draft.isEditing },
                        onExpand = ::expandComposer,
                        inline = true,
                        editorState = composerTextFieldState,
                    )
                    draft.error?.let { error ->
                        Text(
                            text = stringResource(
                                when (error) {
                                    ComposerError.EmptyInput -> R.string.warning_empty_input
                                    ComposerError.SubmissionFailed -> R.string.text_error_request
                                },
                            ),
                            color = androidx.compose.material3.MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                if (draft.isExpanded) {
                    ModalBottomSheet(
                        onDismissRequest = ::requestExpandedComposerDismiss,
                        sheetState = modalSheetState,
                    ) {
                        MarkdownComposer(
                            value = draft.value,
                            onValueChange = ::onComposerValueChange,
                            markwon = markwon,
                            context = ComposerContext(
                                heading = when (draft.mode) {
                                    CommentViewModel.ComposerMode.Reply -> stringResource(R.string.title_composer_reply)
                                    CommentViewModel.ComposerMode.EditFeed -> stringResource(R.string.edit_status_title)
                                    CommentViewModel.ComposerMode.EditReply -> stringResource(R.string.title_composer_edit_reply)
                                },
                                replyTo = draft.replyTo,
                                isEditing = draft.isEditing,
                            ),
                            onPickGif = ::openGiphyPicker,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 720.dp),
                            onSubmit = ::submitComposer,
                            isSubmitting = draft.isSubmitting,
                            onCancelEdit = ::cancelComposerEdit.takeIf { draft.isEditing },
                            inline = false,
                            editorState = composerTextFieldState,
                        )
                        draft.error?.let { error ->
                            val message = when (error) {
                                ComposerError.EmptyInput -> R.string.warning_empty_input
                                ComposerError.SubmissionFailed -> R.string.text_error_request
                            }
                            Text(
                                text = stringResource(message),
                                color = androidx.compose.material3.MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
                if (draft.discardConfirmation) {
                    val keepEditing: () -> Unit = {
                        dismissDiscardConfirmation()
                        if (currentDraft.isExpanded) {
                            sheetScope.launch { modalSheetState.show() }
                        }
                    }
                    DraftDiscardDialog(
                        onKeepEditing = keepEditing,
                        onDiscard = ::discardComposerDraft,
                    )
                }
            }
        }
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, destinationBackCallback)
        syncComposerState(commentViewModel.composerState.value)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { commentViewModel.state.collect(::renderState) }
                launch {
                    commentViewModel.composerState.collect(::syncComposerState)
                }
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onCreateOptionsMenu(
        menu: Menu,
        inflater: MenuInflater,
    ) {
        @Suppress("DEPRECATION")
        super.onCreateOptionsMenu(menu, inflater)
        menu.findItem(R.id.action_favourite)?.isVisible = false
    }

    @Deprecated("Deprecated in Java")
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_share -> {
                val siteUrl = currentState().feed?.siteUrl
                if (!siteUrl.isNullOrBlank()) {
                    startActivity(
                        Intent.createChooser(
                            Intent(Intent.ACTION_SEND).apply {
                                putExtra(Intent.EXTRA_TEXT, siteUrl)
                                type = "text/plain"
                            },
                            getString(R.string.abc_shareactionprovider_share_with),
                        ),
                    )
                } else {
                    context?.let {
                        Toast.makeText(it, R.string.text_activity_loading, Toast.LENGTH_SHORT).show()
                    }
                }
                return true
            }
        }
        @Suppress("DEPRECATION")
        return super.onOptionsItemSelected(item)
    }

    override fun onStart() {
        super.onStart()
        if (currentState().feed == null) {
            onRefresh()
        } else {
            updateUI()
        }
    }

    override fun updateUI() {
        renderState(currentState())
    }

    override fun makeRequest() {
        commentViewModel.load(userActivityId, databaseHelper.currentUser?.id)
    }

    override fun onRefresh() {
        binding.refreshLayout.setLoading(false)
        makeRequest()
    }

    override fun onLoad() = Unit

    override fun showError(error: String) {
        val current = _binding ?: return
        finishRefreshIndicators(current)
        commentUiState.value = (commentUiState.value ?: currentState()).copy(
            isLoading = false,
            errorMessage = error,
        )
    }

    override fun showEmpty(message: String) {
        val current = _binding ?: return
        finishRefreshIndicators(current)
        commentUiState.value = (commentUiState.value ?: currentState()).copy(
            isLoading = false,
            errorMessage = message,
        )
    }

    override fun onDestroyView() {
        _binding?.apply {
            refreshLayout.setOnRefreshAndLoadListener(null)
            refreshLayout.scrollBoundary = null
            commentList.disposeComposition()
            commentComposer.disposeComposition()
        }
        _binding = null
        super.onDestroyView()
    }

    override fun onChanged(value: FeedList?) = Unit

    private fun onComposerValueChange(value: TextFieldValue) {
        commentViewModel.onComposerValueChange(value)
        syncComposerState()
    }

    private fun cancelComposerEdit() {
        pendingDestinationExit = false
        commentViewModel.cancelComposerEdit()
        syncComposerState()
    }

    private fun expandComposer() {
        pendingDestinationExit = false
        commentViewModel.setComposerExpanded(true)
        syncComposerState()
    }

    private fun submitComposer() {
        commentViewModel.submitComposer()
        syncComposerState()
    }

    private fun requestExpandedComposerDismiss() {
        pendingDestinationExit = false
        commentViewModel.requestComposerDismiss()
        syncComposerState()
    }

    private fun handleDestinationBack() {
        val canLeave = commentViewModel.requestComposerDismiss()
        val state = commentViewModel.composerState.value
        syncComposerState(state)
        if (canLeave) {
            pendingDestinationExit = false
            delegateBackToActivity(state)
        } else if (!state.isSubmitting) {
            pendingDestinationExit = true
        }
    }

    private fun dismissDiscardConfirmation() {
        pendingDestinationExit = false
        commentViewModel.dismissDiscardConfirmation()
        syncComposerState()
    }

    private fun discardComposerDraft() {
        val shouldLeave = pendingDestinationExit && !commentViewModel.composerState.value.isSubmitting
        pendingDestinationExit = false
        commentViewModel.discardComposerDraft()
        val state = commentViewModel.composerState.value
        syncComposerState(state)
        if (shouldLeave) {
            delegateBackToActivity(state)
        }
    }

    private fun delegateBackToActivity(state: CommentViewModel.ComposerState) {
        destinationBackCallback.isEnabled = false
        requireActivity().onBackPressedDispatcher.onBackPressed()
        syncComposerState(state)
    }

    private fun syncComposerState(state: CommentViewModel.ComposerState = commentViewModel.composerState.value) {
        commentComposerState.value = state
        destinationBackCallback.isEnabled = !state.isExpanded && (state.isDirty || state.isSubmitting)
    }

    private fun renderState(state: CommentViewModel.CommentUiState) {
        commentUiState.value = state
        if (state.feed != null && commentViewModel.composerState.value.feedId != state.feed.id) {
            commentViewModel.beginReply(state.feed.id, state.feed.user?.name)
            syncComposerState()
        }
        if (!state.isLoading) _binding?.let(::finishRefreshIndicators)
        if (state.isDeleted) {
            runCatching { findNavController().navigateUp() }.getOrElse { activity?.finish() }
        }
    }

    private fun startFeedEdit(feedId: Long) {
        resolveCurrentFeedItem(feedId)?.takeIf { it.canEdit } ?: return
        commentViewModel.beginFeedEdit(feedId)
        syncComposerState()
    }

    private fun startReplyEdit(replyId: Long) {
        commentViewModel.beginReplyEdit(replyId)
        syncComposerState()
    }

    private fun mentionReply(replyId: Long) {
        commentViewModel.mentionReply(replyId)
        syncComposerState()
    }

    private fun openGiphyPicker() {
        mBottomSheet =
            BottomSheetGiphy().apply {
                arguments = Bundle().apply {
                    putInt(KeyUtil.arg_title, R.string.title_bottom_sheet_giphy)
                }
                onGiphySelected = { giphy ->
                    commentViewModel.insertGiphy(giphy)
                    syncComposerState()
                }
            }
        showBottomSheet()
    }

    private fun deleteCurrentReply(replyId: Long) {
        val state = currentState()
        val reply = state.replies.firstOrNull { it.id == replyId } ?: return
        if (reply.userId == null || reply.userId != state.currentUserId || reply.isDeletePending) return
        viewLifecycleOwner.lifecycleScope.launch { commentViewModel.deleteReply(replyId) }
    }

    private fun showReplyLikes(replyId: Long) {
        val reply = currentState().replies.firstOrNull { it.id == replyId } ?: return
        val likes = reply.likes.map { it.toUserBase() }
        if (likes.isNotEmpty()) {
            mBottomSheet = BottomSheetUsers.Builder()
                .setModel(likes)
                .setOnUserClick(::navigateToProfile)
                .setTitle(R.string.title_bottom_sheet_likes)
                .build()
            showBottomSheet()
        } else {
            activity?.let { Toast.makeText(it, R.string.text_no_likes, Toast.LENGTH_SHORT).show() }
        }
    }

    private fun showFeedLikes(feedId: Long) {
        val likes = resolveCurrentFeedItem(feedId)?.likes.orEmpty().map { it.toUserBase() }
        if (likes.isNotEmpty()) {
            mBottomSheet = BottomSheetUsers.Builder()
                .setModel(likes)
                .setOnUserClick(::navigateToProfile)
                .setTitle(R.string.title_bottom_sheet_likes)
                .build()
            showBottomSheet()
        } else {
            activity?.let { Toast.makeText(it, R.string.text_no_likes, Toast.LENGTH_SHORT).show() }
        }
    }

    private fun openFeedMedia(
        target: View,
        feedItem: FeedItemUiModel,
    ) {
        val current = resolveCurrentFeedItem(feedItem.id) ?: return
        val mediaId = current.mediaId ?: return
        navigateToMedia(MediaScreenParam(mediaId, current.mediaType))
    }

    private fun openProfile(userId: Long) {
        navigateToProfile(UserScreenParam(userId))
    }

    private fun deleteCurrentFeed(feedId: Long) {
        val feedItem = resolveCurrentFeedItem(feedId) ?: return
        if (feedItem.canDelete && !feedItem.isDeletePending) {
            viewLifecycleOwner.lifecycleScope.launch { commentViewModel.deleteFeed(feedId) }
        }
    }

    private fun onFeedMediaLongPressed(feedId: Long): Boolean {
        if (!settings.isAuthenticated) {
            context?.let {
                Toast.makeText(it, R.string.info_login_req, Toast.LENGTH_SHORT).show()
            }
            return false
        }
        val mediaId = resolveCurrentFeedItem(feedId)?.mediaId ?: return false
        val host = activity ?: return false
        mediaActionUtil = MediaActionUtil.Builder().setId(mediaId).build(host)
        mediaActionUtil.startSeriesAction()
        return true
    }

    private fun currentState(): CommentViewModel.CommentUiState = commentViewModel.state.value

    private fun resolveCurrentFeedItem(feedId: Long): FeedItemUiModel? = currentState().feedItem?.takeIf { it.id == feedId }

    private fun finishRefreshIndicators(current: FragmentCommentBinding) {
        if (current.refreshLayout.isRefreshing()) current.refreshLayout.setRefreshing(false)
        if (current.refreshLayout.isLoading()) current.refreshLayout.setLoading(false)
    }
}
