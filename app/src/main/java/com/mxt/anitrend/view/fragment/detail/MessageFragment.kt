package com.mxt.anitrend.view.fragment.detail

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mxt.anitrend.R
import com.mxt.anitrend.model.entity.base.UserBase
import com.mxt.anitrend.repository.UserRepository
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.view.SingleChoiceFilterChips
import com.mxt.anitrend.view.fragment.list.FeedListFragment
import com.mxt.anitrend.view.sheet.BottomSheetComposer
import com.mxt.anitrend.viewmodel.MessageFeedViewModel
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel

/**
 * Created by max on 2018/03/24.
 * Unified message screen. Inbox and outbox are mutually exclusive screen state,
 * not separate navigation destinations.
 */
@Suppress("TooManyFunctions") // Lifecycle, navigation, and message actions stay centralized.
class MessageFragment : FeedListFragment() {
    private var userId: Long = 0
    private var messageType by mutableIntStateOf(KeyUtil.MESSAGE_TYPE_INBOX)

    private val routeSettings: Settings by inject()
    private val userRepository: UserRepository by inject()
    private val messageFeedViewModel: MessageFeedViewModel by viewModel()

    /** Saved-state keys for the message destination. */
    companion object {
        private const val STATE_MESSAGE_TYPE = "message.section"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        isMenuDisabled = true
        super.onCreate(savedInstanceState)
        userId = userRepository.cachedCurrentUser?.id ?: 0L
        messageType = savedInstanceState?.getInt(STATE_MESSAGE_TYPE) ?: KeyUtil.MESSAGE_TYPE_INBOX
        isFeed = false
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(STATE_MESSAGE_TYPE, messageType)
        super.onSaveInstanceState(outState)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val listContent = requireNotNull(super.onCreateView(inflater, container, savedInstanceState))
        val sectionOptions = listOf(KeyUtil.MESSAGE_TYPE_INBOX, KeyUtil.MESSAGE_TYPE_OUTBOX)
        val sectionChips = ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AniTrendTheme(theme = routeSettings.theme) {
                    SingleChoiceFilterChips(
                        options = sectionOptions,
                        selected = messageType,
                        label = { type ->
                            stringResource(
                                if (type == KeyUtil.MESSAGE_TYPE_INBOX) {
                                    R.string.messages_page_title_inbox
                                } else {
                                    R.string.messages_page_title_outbox
                                },
                            )
                        },
                        onSelected = ::selectMessageType,
                    )
                }
            }
        }
        return LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            addView(
                sectionChips,
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
            )
            addView(
                listContent,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f),
            )
        }
    }

    private fun selectMessageType(selectedType: Int) {
        if (messageType == selectedType) return
        messageType = selectedType
        clearRenderedFeedItems()
        showLoading()
        onRefresh()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                messageFeedViewModel.state.collect { state ->
                    when (state) {
                        is MessageFeedViewModel.UiState.Loading -> {
                            // Loading is handled by swipeRefreshLayout in the base class
                        }
                        is MessageFeedViewModel.UiState.Success -> {
                            handleSuccess(
                                items = state.items,
                                pageInfo = state.pageInfo,
                                requestedPage = state.requestedPage,
                                isLoading = state.isLoading,
                            )
                        }
                        is MessageFeedViewModel.UiState.Error -> {
                            showError(state.message)
                        }
                    }
                }
            }
        }
    }

    override fun makeRequest() {
        val args = arguments
        prepareFeedRequest()
        messageFeedViewModel.load(
            userId = userId,
            page = pageState.currentPage,
            pageLimit = args?.getInt(KeyUtil.arg_page_limit, KeyUtil.PAGING_LIMIT) ?: KeyUtil.PAGING_LIMIT,
            messageType = messageType,
            currentUserId = currentUserId(),
        )
    }

    override fun onToggleLike(feedId: Long) {
        messageFeedViewModel.toggleLike(feedId)
    }

    override fun onDeleteFeed(feedId: Long) {
        messageFeedViewModel.deleteFeed(feedId)
    }

    override fun editFeed(feedId: Long) {
        val feedItem = currentRenderedFeedItems().firstOrNull { it.id == feedId && it.canEdit } ?: return
        val recipientId = feedItem.recipientId ?: return
        val recipient = UserBase(name = feedItem.recipientName).apply { id = recipientId }
        mBottomSheet =
            BottomSheetComposer
                .Builder()
                .setUserActivity(feedItem)
                .setRequestMode(KeyUtil.MUT_SAVE_MESSAGE_FEED)
                .setUserModel(recipient)
                .setTitle(R.string.edit_status_title)
                .build()
        showBottomSheet()
    }
}
