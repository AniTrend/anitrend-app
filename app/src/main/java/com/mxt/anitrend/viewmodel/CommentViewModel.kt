package com.mxt.anitrend.viewmodel

import androidx.lifecycle.ViewModel
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.mxt.anitrend.data.store.feed.FeedStore
import com.mxt.anitrend.data.store.mutation.MutationRegistry
import com.mxt.anitrend.data.store.mutation.MutationResult
import com.mxt.anitrend.data.store.mutation.OperationKey
import com.mxt.anitrend.data.store.mutation.OperationStatus
import com.mxt.anitrend.data.store.mutation.RequestSequence
import com.mxt.anitrend.domain.feed.interactor.DeleteFeedInteractor
import com.mxt.anitrend.domain.feed.interactor.DeleteReplyInteractor
import com.mxt.anitrend.domain.feed.interactor.SaveFeedInteractor
import com.mxt.anitrend.domain.feed.interactor.SaveFeedRequest
import com.mxt.anitrend.domain.feed.interactor.SaveReplyInteractor
import com.mxt.anitrend.domain.feed.interactor.SaveReplyRequest
import com.mxt.anitrend.domain.feed.model.FeedRecord
import com.mxt.anitrend.domain.like.interactor.ToggleLikeInteractor
import com.mxt.anitrend.domain.model.CommentReplyUiModel
import com.mxt.anitrend.domain.model.DeleteFeedCommand
import com.mxt.anitrend.domain.model.DeleteReplyCommand
import com.mxt.anitrend.domain.model.FeedItemUiModel
import com.mxt.anitrend.domain.model.ToggleLikeCommand
import com.mxt.anitrend.domain.model.toCommentReplyUiModel
import com.mxt.anitrend.domain.model.toFeedItemUiModel
import com.mxt.anitrend.graphql.generated.LikeableType
import com.mxt.anitrend.model.entity.giphy.Giphy
import com.mxt.anitrend.ui.composer.ComposerError
import com.mxt.anitrend.ui.composer.giphyMarkup
import com.mxt.anitrend.ui.composer.insertAtSelection
import io.wax911.emojify.EmojiManager
import io.wax911.emojify.parser.parseToUnicode
import io.wax911.emojify.parser.parseToHtmlHexadecimal
import com.mxt.anitrend.repository.FeedRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import timber.log.Timber

/**
 * Comment/reply lane ViewModel. All committed state comes from the feed store
 * as `FeedRecord` / `FeedReplyRecord`; the active state carries no reverse
 * mapped legacy entities. The fragment renders the origin and its replies in
 * one canonical list using the immutable feed and reply projections.
 */
class CommentViewModel(
    private val feedStore: FeedStore,
    private val feedRepository: FeedRepository,
    private val mutationRegistry: MutationRegistry,
    private val toggleLikeInteractor: ToggleLikeInteractor,
    private val saveReplyInteractor: SaveReplyInteractor,
    private val deleteReplyInteractor: DeleteReplyInteractor,
    private val deleteFeedInteractor: DeleteFeedInteractor,
    private val saveFeedInteractor: SaveFeedInteractor,
    private val requestSequence: RequestSequence,
    private val savedStateHandle: SavedStateHandle,
    private val emojiManager: EmojiManager,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) : ViewModel() {

    data class CommentUiState(
        val isLoading: Boolean = true,
        val feed: FeedRecord? = null,
        val currentUserId: Long? = null,
        val feedItem: FeedItemUiModel? = null,
        val replies: List<CommentReplyUiModel> = emptyList(),
        val isDeleted: Boolean = false,
        val errorMessage: String? = null,
    )

    private data class ScreenState(
        val feedId: Long? = null,
        val currentUserId: Long? = null,
        val requestToken: Long = 0L,
        val isLoading: Boolean = false,
        val errorMessage: String? = null,
    )

    enum class ComposerMode {
        Reply,
        EditFeed,
        EditReply,
    }

    data class ComposerState(
        val mode: ComposerMode = ComposerMode.Reply,
        val feedId: Long? = null,
        val replyId: Long? = null,
        val replyTo: String? = null,
        val originalText: String = "",
        val value: TextFieldValue = TextFieldValue(),
        val isSubmitting: Boolean = false,
        val error: ComposerError? = null,
        val isExpanded: Boolean = false,
        val discardConfirmation: Boolean = false,
    ) {
        val isEditing: Boolean get() = mode != ComposerMode.Reply
        val isDirty: Boolean get() = value.text != originalText
    }

    private val _composerState = MutableStateFlow(restoreComposerState())
    val composerState: StateFlow<ComposerState> = _composerState.asStateFlow()

    private var composerRequestGeneration = 0L

    private val screenState = MutableStateFlow(ScreenState())

    // Missing data is deletion only after this screen has observed the canonical entity.
    private var observedFeedId: Long? = null

    val state: StateFlow<CommentUiState> =
        screenState
            .map { it.feedId }
            .filterNotNull()
            .distinctUntilChanged()
            .flatMapLatest { feedId ->
                combine(
                    feedStore.observeFeed(feedId),
                    feedStore.observeReplies(feedId),
                    mutationRegistry.state,
                    screenState,
                ) { feed, replies, operations, screen ->
                    if (feed != null) observedFeedId = feedId
                    CommentUiState(
                        isLoading = screen.isLoading && feed == null,
                        currentUserId = screen.currentUserId,
                        feed = feed,
                        feedItem = feed?.toFeedItemUiModel(
                            isLikePending = operations[OperationKey.feedLike(feed.id)].isRunning(),
                            isDeletePending = operations[OperationKey.feedDelete(feed.id)].isRunning(),
                            currentUserId = screen.currentUserId,
                        ),
                        replies = replies.map { reply ->
                            reply.toCommentReplyUiModel(
                                isLikePending = operations[OperationKey.replyLike(reply.id)].isRunning(),
                                isDeletePending = operations[OperationKey.replyDelete(reply.id)].isRunning(),
                                currentUserId = screen.currentUserId,
                            )
                        },
                        isDeleted = observedFeedId == feedId && feed == null,
                        errorMessage = screen.errorMessage,
                    )
                }
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = CommentUiState(),
            )

    fun load(
        feedId: Long,
        currentUserId: Long? = null,
    ) {
        if (feedId <= 0L) {
            screenState.update {
                it.copy(
                    feedId = feedId,
                    currentUserId = currentUserId,
                    isLoading = false,
                    errorMessage = "Invalid feed id",
                )
            }
            return
        }

        val token = requestSequence.next()
        screenState.update {
            it.copy(
                feedId = feedId,
                currentUserId = currentUserId,
                requestToken = token,
                isLoading = true,
                errorMessage = null,
            )
        }

        viewModelScope.launch(mainDispatcher) {
            feedRepository.getFeedListReplyRecords(
                id = feedId,
                asHtml = false,
                commitToStore = true,
                readToken = token,
            ).onSuccess {
                if (screenState.value.requestToken == token) {
                    screenState.update { current ->
                        current.copy(
                            isLoading = false,
                            errorMessage = null,
                        )
                    }
                }
            }.onFailure { throwable ->
                if (screenState.value.requestToken == token) {
                    Timber.e(throwable, "CommentViewModel load failed")
                    screenState.update { current ->
                        current.copy(
                            isLoading = false,
                            errorMessage = throwable.message ?: "Failed to load activity",
                        )
                    }
                }
            }
        }
    }

    /** Starts the ordinary reply operation without replacing a restored draft for this parent. */
    fun beginReply(feedId: Long, replyTo: String?) {
        val current = composerState.value
        if (current.isSubmitting || current.feedId == feedId) return
        if (current.feedId == null && current.mode == ComposerMode.Reply) {
            updateComposerState(current.copy(feedId = feedId, replyTo = replyTo))
            return
        }
        updateComposerState(
            ComposerState(
                mode = ComposerMode.Reply,
                feedId = feedId,
                replyTo = replyTo,
                value = TextFieldValue(),
            ),
        )
    }

    /** Opens an authorized feed edit from the currently observed feed snapshot. */
    fun beginFeedEdit(feedId: Long): Boolean {
        if (composerState.value.isSubmitting) return false
        val item = state.value.feedItem?.takeIf { it.id == feedId && it.canEdit } ?: return false
        val text = emojiManager.parseToUnicode(item.feedText.orEmpty())
        updateComposerState(
            ComposerState(
                mode = ComposerMode.EditFeed,
                feedId = feedId,
                originalText = text,
                value = TextFieldValue(text, selection = TextRange(text.length)),
            ),
        )
        return true
    }

    /** Opens an authorized reply edit and keeps both the reply ID and parent feed ID. */
    fun beginReplyEdit(replyId: Long): Boolean {
        if (composerState.value.isSubmitting) return false
        val current = state.value
        val reply = current.replies.firstOrNull { it.id == replyId } ?: return false
        if (reply.userId == null || reply.userId != current.currentUserId) return false
        val feedId = current.feed?.id ?: return false
        val text = emojiManager.parseToUnicode(reply.reply.orEmpty())
        updateComposerState(
            ComposerState(
                mode = ComposerMode.EditReply,
                feedId = feedId,
                replyId = replyId,
                replyTo = reply.userName,
                originalText = text,
                value = TextFieldValue(text, selection = TextRange(text.length)),
            ),
        )
        return true
    }

    fun onComposerValueChange(value: TextFieldValue) {
        val current = composerState.value
        if (current.isSubmitting) return
        updateComposerState(current.copy(value = value, error = null))
    }

    fun setComposerExpanded(expanded: Boolean) {
        val current = composerState.value
        if (current.isSubmitting && !expanded) return
        updateComposerState(current.copy(isExpanded = expanded))
    }

    /** Requests dismissal and reports whether the dirty, nonempty-draft policy permits it. */
    fun requestComposerDismiss(): Boolean {
        val current = composerState.value
        if (current.isSubmitting) return false
        if (current.isDirty && current.value.text.isNotBlank()) {
            updateComposerState(current.copy(discardConfirmation = true))
            return false
        }
        updateComposerState(current.copy(isExpanded = false))
        return true
    }

    fun dismissDiscardConfirmation() {
        val current = composerState.value
        if (current.discardConfirmation) {
            updateComposerState(current.copy(discardConfirmation = false))
        }
    }

    fun discardComposerDraft() {
        val current = composerState.value
        if (current.isSubmitting) return
        resetToReply(current)
    }

    fun cancelComposerEdit() {
        val current = composerState.value
        if (!current.isEditing || current.isSubmitting) return
        if (current.isDirty && current.value.text.isNotBlank()) {
            updateComposerState(current.copy(discardConfirmation = true))
        } else {
            resetToReply(current)
        }
    }

    /** Formats text and submits only against the still-visible, authorized parent operation. */
    fun submitComposer() {
        val composer = composerState.value
        if (composer.isSubmitting) return
        if (composer.value.text.isBlank()) {
            updateComposerState(composer.copy(error = ComposerError.EmptyInput))
            return
        }
        val feedId = composer.feedId ?: return
        val screen = state.value
        if (screen.isDeleted || screen.feed?.id != feedId) return
        when (composer.mode) {
            ComposerMode.Reply -> Unit
            ComposerMode.EditFeed -> if (screen.feedItem?.let { it.id == feedId && it.canEdit } != true) return
            ComposerMode.EditReply -> {
                val reply = composer.replyId?.let { id -> screen.replies.firstOrNull { it.id == id } } ?: return
                if (reply.userId == null || reply.userId != screen.currentUserId) return
            }
        }

        val text = emojiManager.parseToHtmlHexadecimal(composer.value.text)
        val generation = ++composerRequestGeneration
        updateComposerState(composer.copy(isSubmitting = true, error = null))
        viewModelScope.launch(mainDispatcher) {
            val result = when (composer.mode) {
                ComposerMode.EditFeed -> editFeed(feedId, text)
                ComposerMode.EditReply -> submitReply(feedId, text, composer.replyId)
                ComposerMode.Reply -> submitReply(feedId, text)
            }
            val latest = composerState.value
            if (generation != composerRequestGeneration || latest.feedId != feedId || !latest.isSubmitting) {
                return@launch
            }
            if (result is MutationResult.Success) {
                resetToReply(latest)
            } else {
                updateComposerState(latest.copy(isSubmitting = false, error = ComposerError.SubmissionFailed))
            }
        }
    }

    fun insertGiphy(giphy: Giphy) {
        val markup = giphyMarkup(giphy) ?: return
        onComposerValueChange(insertAtSelection(composerState.value.value, markup))
    }

    fun mentionReply(replyId: Long) {
        val reply = state.value.replies.firstOrNull { it.id == replyId } ?: return
        val name = reply.userName?.takeIf(String::isNotBlank) ?: return
        onComposerValueChange(insertAtSelection(composerState.value.value, "@$name "))
    }

    private fun resetToReply(previous: ComposerState) {
        val feedId = previous.feedId ?: return
        val next = ComposerState(
            mode = ComposerMode.Reply,
            feedId = feedId,
            replyTo = state.value.feed?.user?.name ?: previous.replyTo,
            isExpanded = false,
        )
        updateComposerState(next)
    }

    private fun updateComposerState(next: ComposerState) {
        _composerState.value = next
        persistComposerState(next)
    }

    private fun restoreComposerState(): ComposerState {
        val text = savedStateHandle.get<String>(KEY_DRAFT_TEXT).orEmpty()
        val start = savedStateHandle.get<Int>(KEY_SELECTION_START)?.coerceIn(0, text.length) ?: text.length
        val end = savedStateHandle.get<Int>(KEY_SELECTION_END)?.coerceIn(0, text.length) ?: start
        val mode = savedStateHandle.get<String>(KEY_MODE)
            ?.let { runCatching { ComposerMode.valueOf(it) }.getOrNull() }
            ?: ComposerMode.Reply
        return ComposerState(
            mode = mode,
            feedId = savedStateHandle.get<Long>(KEY_FEED_ID),
            replyId = savedStateHandle.get<Long>(KEY_REPLY_ID),
            replyTo = savedStateHandle.get<String>(KEY_REPLY_TO),
            originalText = savedStateHandle.get<String>(KEY_ORIGINAL_TEXT).orEmpty(),
            value = TextFieldValue(text = text, selection = TextRange(start, end)),
            isExpanded = savedStateHandle.get<Boolean>(KEY_EXPANDED) == true,
        )
    }

    private fun persistComposerState(state: ComposerState) {
        savedStateHandle[KEY_MODE] = state.mode.name
        savedStateHandle[KEY_FEED_ID] = state.feedId
        savedStateHandle[KEY_REPLY_ID] = state.replyId
        savedStateHandle[KEY_REPLY_TO] = state.replyTo
        savedStateHandle[KEY_ORIGINAL_TEXT] = state.originalText
        savedStateHandle[KEY_DRAFT_TEXT] = state.value.text
        savedStateHandle[KEY_SELECTION_START] = state.value.selection.start
        savedStateHandle[KEY_SELECTION_END] = state.value.selection.end
        savedStateHandle[KEY_EXPANDED] = state.isExpanded
    }

    suspend fun toggleFeedLike(feedId: Long): MutationResult = if (mutationRegistry.state.value[OperationKey.feedLike(feedId)].isRunning()) {
        MutationResult.Success
    } else {
        toggleLikeInteractor(
            ToggleLikeCommand(
                id = feedId,
                likeableType = LikeableType.ACTIVITY,
            ),
        )
    }

    suspend fun toggleReplyLike(replyId: Long): MutationResult = if (mutationRegistry.state.value[OperationKey.replyLike(replyId)].isRunning()) {
        MutationResult.Success
    } else {
        toggleLikeInteractor(
            ToggleLikeCommand(
                id = replyId,
                likeableType = LikeableType.ACTIVITY_REPLY,
            ),
        )
    }

    suspend fun submitReply(
        feedId: Long,
        text: String,
        replyId: Long? = null,
    ): MutationResult = saveReplyInteractor(
        SaveReplyRequest(
            replyId = replyId,
            feedId = feedId,
            text = text,
        ),
    )

    suspend fun deleteReply(replyId: Long): MutationResult = if (mutationRegistry.state.value[OperationKey.replyDelete(replyId)].isRunning()) {
        MutationResult.Success
    } else {
        deleteReplyInteractor(DeleteReplyCommand(replyId = replyId))
    }

    suspend fun deleteFeed(feedId: Long): MutationResult = if (mutationRegistry.state.value[OperationKey.feedDelete(feedId)].isRunning()) {
        MutationResult.Success
    } else {
        deleteFeedInteractor(DeleteFeedCommand(feedId = feedId))
    }

    suspend fun editFeed(feedId: Long, text: String): MutationResult = saveFeedInteractor(
        SaveFeedRequest.Text(
            id = feedId,
            text = text,
        ),
    )

    private companion object {
        const val KEY_MODE = "comment_composer.mode"
        const val KEY_FEED_ID = "comment_composer.feed_id"
        const val KEY_REPLY_ID = "comment_composer.reply_id"
        const val KEY_REPLY_TO = "comment_composer.reply_to"
        const val KEY_ORIGINAL_TEXT = "comment_composer.original_text"
        const val KEY_DRAFT_TEXT = "comment_composer.draft_text"
        const val KEY_SELECTION_START = "comment_composer.selection_start"
        const val KEY_SELECTION_END = "comment_composer.selection_end"
        const val KEY_EXPANDED = "comment_composer.expanded"
    }

    private fun OperationStatus?.isRunning(): Boolean = this is OperationStatus.Running
}
