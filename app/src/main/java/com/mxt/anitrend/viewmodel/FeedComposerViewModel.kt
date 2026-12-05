package com.mxt.anitrend.viewmodel

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mxt.anitrend.data.store.mutation.MutationResult
import com.mxt.anitrend.domain.feed.interactor.SaveFeedInteractor
import com.mxt.anitrend.navigation.model.FeedComposerScreenParam
import com.mxt.anitrend.ui.composer.ComposerAttachment
import com.mxt.anitrend.ui.composer.ComposerError
import com.mxt.anitrend.ui.composer.buildComposerSaveRequest
import com.mxt.anitrend.ui.composer.markdownForAttachment
import com.mxt.anitrend.util.KeyUtil
import io.wax911.emojify.EmojiManager
import io.wax911.emojify.parser.parseToUnicode
import io.wax911.emojify.parser.parseToHtmlHexadecimal
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Owns feed-post and message composer identity, recoverable text/selection, and save state. */
class FeedComposerViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val saveFeedInteractor: SaveFeedInteractor,
    private val emojiManager: EmojiManager,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) : ViewModel() {
    data class UiState(
        val value: TextFieldValue = TextFieldValue(),
        val requestType: Int = KeyUtil.MUT_SAVE_TEXT_FEED,
        val composerParam: FeedComposerScreenParam? = null,
        val originalValue: String = "",
        val isSubmitting: Boolean = false,
        val submissionSucceeded: Boolean = false,
        val error: ComposerError? = null,
        val sharedValue: TextFieldValue = TextFieldValue(),
        val originalSharedText: String = "",
        val subject: String? = null,
        val shareType: Int = KeyUtil.PLAIN_TYPE,
        val isInitialized: Boolean = false,
        val requestGeneration: Long = 0L,
    ) {
        val isDirty: Boolean get() = value.text != originalValue || sharedValue.text != originalSharedText
    }

    private val _state = MutableStateFlow(restoreState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun initialize(
        composerParam: FeedComposerScreenParam?,
        requestType: Int,
        sharedText: String? = null,
        subject: String? = null,
    ) {
        if (_state.value.isInitialized) return

        val decodedInitial = composerParam?.draftText
            ?.takeIf(String::isNotBlank)
            ?.let(emojiManager::parseToUnicode)
            .orEmpty()
        val sourceText = sharedText.orEmpty()
        val decodedSubject = subject
            ?.takeIf { it.isNotBlank() && it != sourceText }
            ?.let(emojiManager::parseToUnicode)
        val value = TextFieldValue(decodedSubject ?: decodedInitial)
        val sourceValue = TextFieldValue(sourceText)
        val next = UiState(
            value = value,
            requestType = requestType,
            composerParam = composerParam?.copy(draftText = decodedInitial),
            originalValue = value.text,
            originalSharedText = sourceText,
            sharedValue = sourceValue,
            subject = decodedSubject,
            isInitialized = true,
        )
        _state.value = next
        persist(next)
    }

    /** Stores in-process composition as well as text/selection; saved state omits transient IME composition. */
    fun onValueChange(value: TextFieldValue) {
        val current = _state.value
        if (current.isSubmitting) return
        val next = current.copy(value = value, error = null, submissionSucceeded = false)
        _state.value = next
        persistValue(value)
    }

    fun onSharedValueChange(value: TextFieldValue) {
        val current = _state.value
        if (current.isSubmitting) return
        val next = current.copy(sharedValue = value)
        _state.value = next
        savedStateHandle[KEY_SHARED_TEXT] = value.text
        savedStateHandle[KEY_SHARED_SELECTION_START] = value.selection.start
        savedStateHandle[KEY_SHARED_SELECTION_END] = value.selection.end
    }

    fun selectShareType(shareType: Int) {
        val current = _state.value
        if (current.isSubmitting) return
        val next = current.copy(shareType = shareType)
        _state.value = next
        savedStateHandle[KEY_SHARE_TYPE] = shareType
    }

    /** Applies the external share once as a replacement seed, never by appending to an old draft. */
    fun applySharedContent() {
        val current = _state.value
        if (current.isSubmitting) return
        val sharedText = current.sharedValue.text
        val attachment = when (current.shareType) {
            KeyUtil.LINK_TYPE -> ComposerAttachment.Link
            KeyUtil.IMAGE_TYPE -> ComposerAttachment.Image
            KeyUtil.YOUTUBE_TYPE -> ComposerAttachment.Youtube
            KeyUtil.WEBM_TYPE -> ComposerAttachment.Webm
            else -> null
        }
        val transformed = attachment?.let { markdownForAttachment(it, sharedText) } ?: sharedText
        val seeded = buildString {
            current.subject?.takeIf(String::isNotBlank)?.let { append(it) }
            if (isNotEmpty() && transformed.isNotBlank()) append('\n')
            append(transformed)
        }
        val value = TextFieldValue(seeded, selection = TextRange(seeded.length))
        onValueChange(value)
    }

    fun submit() {
        val current = _state.value
        if (current.isSubmitting) return
        if (current.value.text.isBlank()) {
            _state.value = current.copy(error = ComposerError.EmptyInput)
            return
        }

        val formattedText = emojiManager.parseToHtmlHexadecimal(current.value.text)
        val request = buildComposerSaveRequest(current.requestType, current.composerParam, formattedText)
        if (request == null) {
            _state.value = current.copy(error = ComposerError.SubmissionFailed)
            return
        }

        val generation = current.requestGeneration + 1
        _state.value = current.copy(
            isSubmitting = true,
            submissionSucceeded = false,
            error = null,
            requestGeneration = generation,
        )
        viewModelScope.launch(mainDispatcher) {
            val result = saveFeedInteractor(request)
            val latest = _state.value
            if (latest.requestGeneration != generation) return@launch
            if (result is MutationResult.Success) {
                val emptyValue = TextFieldValue()
                val succeeded = latest.copy(
                    value = emptyValue,
                    originalValue = "",
                    isSubmitting = false,
                    submissionSucceeded = true,
                    error = null,
                )
                _state.value = succeeded
                persistValue(emptyValue)
                savedStateHandle[KEY_ORIGINAL_VALUE] = ""
            } else {
                _state.value = latest.copy(
                    isSubmitting = false,
                    submissionSucceeded = false,
                    error = ComposerError.SubmissionFailed,
                )
            }
        }
    }

    fun acknowledgeSubmission() {
        val current = _state.value
        if (current.submissionSucceeded) {
            _state.value = current.copy(submissionSucceeded = false)
        }
    }

    private fun restoreState(): UiState {
        if (savedStateHandle.get<Boolean>(KEY_INITIALIZED) != true) return UiState()
        val text = savedStateHandle.get<String>(KEY_DRAFT_TEXT).orEmpty()
        val value = TextFieldValue(
            text = text,
            selection = restoredSelection(
                text.length,
                savedStateHandle.get<Int>(KEY_SELECTION_START),
                savedStateHandle.get<Int>(KEY_SELECTION_END),
            ),
        )
        val initialText = savedStateHandle.get<String>(KEY_ORIGINAL_VALUE).orEmpty()
        val hasParam = savedStateHandle.get<Boolean>(KEY_HAS_PARAM) == true
        val param = if (hasParam) {
            FeedComposerScreenParam(
                feedId = savedStateHandle.get<Long>(KEY_FEED_ID),
                draftText = initialText,
                recipientId = savedStateHandle.get<Long>(KEY_RECIPIENT_ID),
                recipientName = savedStateHandle.get<String>(KEY_RECIPIENT_NAME),
            )
        } else {
            null
        }
        val sourceText = savedStateHandle.get<String>(KEY_SHARED_TEXT).orEmpty()
        return UiState(
            value = value,
            requestType = savedStateHandle.get<Int>(KEY_REQUEST_TYPE) ?: KeyUtil.MUT_SAVE_TEXT_FEED,
            composerParam = param,
            originalValue = initialText,
            originalSharedText = savedStateHandle.get<String>(KEY_ORIGINAL_SHARED_TEXT).orEmpty(),
            sharedValue = TextFieldValue(
                text = sourceText,
                selection = restoredSelection(
                    sourceText.length,
                    savedStateHandle.get<Int>(KEY_SHARED_SELECTION_START),
                    savedStateHandle.get<Int>(KEY_SHARED_SELECTION_END),
                ),
            ),
            subject = savedStateHandle.get<String>(KEY_SUBJECT),
            shareType = savedStateHandle.get<Int>(KEY_SHARE_TYPE) ?: KeyUtil.PLAIN_TYPE,
            isInitialized = true,
        )
    }

    private fun persist(state: UiState) {
        savedStateHandle[KEY_INITIALIZED] = true
        savedStateHandle[KEY_REQUEST_TYPE] = state.requestType
        savedStateHandle[KEY_HAS_PARAM] = state.composerParam != null
        savedStateHandle[KEY_FEED_ID] = state.composerParam?.feedId
        savedStateHandle[KEY_RECIPIENT_ID] = state.composerParam?.recipientId
        savedStateHandle[KEY_RECIPIENT_NAME] = state.composerParam?.recipientName
        savedStateHandle[KEY_ORIGINAL_VALUE] = state.originalValue
        savedStateHandle[KEY_ORIGINAL_SHARED_TEXT] = state.originalSharedText
        savedStateHandle[KEY_SUBJECT] = state.subject
        savedStateHandle[KEY_SHARE_TYPE] = state.shareType
        persistValue(state.value)
        savedStateHandle[KEY_SHARED_TEXT] = state.sharedValue.text
        savedStateHandle[KEY_SHARED_SELECTION_START] = state.sharedValue.selection.start
        savedStateHandle[KEY_SHARED_SELECTION_END] = state.sharedValue.selection.end
    }

    private fun persistValue(value: TextFieldValue) {
        savedStateHandle[KEY_DRAFT_TEXT] = value.text
        savedStateHandle[KEY_SELECTION_START] = value.selection.start
        savedStateHandle[KEY_SELECTION_END] = value.selection.end
    }

    private fun restoredSelection(
        length: Int,
        start: Int?,
        end: Int?,
    ): TextRange {
        val safeStart = start?.coerceIn(0, length) ?: length
        val safeEnd = end?.coerceIn(0, length) ?: safeStart
        return TextRange(safeStart, safeEnd)
    }

    private companion object {
        const val KEY_INITIALIZED = "feed_composer.initialized"
        const val KEY_ORIGINAL_SHARED_TEXT = "feed_composer.original_shared_text"
        const val KEY_REQUEST_TYPE = "feed_composer.request_type"
        const val KEY_HAS_PARAM = "feed_composer.has_param"
        const val KEY_FEED_ID = "feed_composer.feed_id"
        const val KEY_RECIPIENT_ID = "feed_composer.recipient_id"
        const val KEY_RECIPIENT_NAME = "feed_composer.recipient_name"
        const val KEY_DRAFT_TEXT = "feed_composer.draft_text"
        const val KEY_ORIGINAL_VALUE = "feed_composer.original_value"
        const val KEY_SELECTION_START = "feed_composer.selection_start"
        const val KEY_SELECTION_END = "feed_composer.selection_end"
        const val KEY_SHARED_TEXT = "feed_composer.shared_text"
        const val KEY_SHARED_SELECTION_START = "feed_composer.shared_selection_start"
        const val KEY_SHARED_SELECTION_END = "feed_composer.shared_selection_end"
        const val KEY_SUBJECT = "feed_composer.subject"
        const val KEY_SHARE_TYPE = "feed_composer.share_type"
    }
}
