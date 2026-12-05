package com.mxt.anitrend.view.sheet

import android.app.Dialog
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn

import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.sheet.BottomSheetBase
import com.mxt.anitrend.base.custom.sheet.DismissGuardBottomSheetDialog
import com.mxt.anitrend.databinding.BottomSheetComposerBinding
import com.mxt.anitrend.domain.model.FeedItemUiModel
import com.mxt.anitrend.extension.parcelable
import com.mxt.anitrend.model.entity.anilist.FeedList
import com.mxt.anitrend.model.entity.base.UserBase
import com.mxt.anitrend.navigation.model.FeedComposerScreenParam
import com.mxt.anitrend.ui.composer.ComposerContext
import com.mxt.anitrend.ui.composer.ComposerError
import com.mxt.anitrend.ui.composer.MarkdownComposer
import com.mxt.anitrend.ui.composer.toComposerParam
import com.mxt.anitrend.ui.composer.giphyMarkup
import com.mxt.anitrend.ui.composer.insertAtSelection
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.util.markdown.createRouteMarkwon
import com.mxt.anitrend.viewmodel.FeedComposerViewModel
import com.mxt.anitrend.view.sheet.BottomSheetGiphy
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel

class BottomSheetComposer : BottomSheetBase<Unit>() {
    private var binding: BottomSheetComposerBinding? = null
    private val composerState = mutableStateOf(FeedComposerViewModel.UiState())
    private val discardConfirmation = mutableStateOf(false)
    private var giphySheet: BottomSheetBase<*>? = null

    @KeyUtil.RequestType
    private var requestType: Int = 0
    private var composerParam: FeedComposerScreenParam? = null

    private val composerViewModel: FeedComposerViewModel by viewModel()
    private val settings: Settings by inject()

    companion object {
        private const val STATE_DISCARD_CONFIRMATION = "composer_discard_confirmation"

        @JvmStatic
        fun newInstance(bundle: Bundle): BottomSheetComposer = BottomSheetComposer().apply {
            arguments = bundle
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        discardConfirmation.value = savedInstanceState?.getBoolean(STATE_DISCARD_CONFIRMATION) == true
        arguments?.let { args ->
            composerParam = args.parcelable(KeyUtil.arg_model)
            requestType = args.getInt(KeyUtil.arg_request_type)
        }
        composerViewModel.initialize(composerParam, requestType)
        composerState.value = composerViewModel.state.value
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                composerViewModel.state.collect { composerState.value = it }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(STATE_DISCARD_CONFIRMATION, discardConfirmation.value)
        super.onSaveInstanceState(outState)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = DismissGuardBottomSheetDialog(requireContext(), theme, ::requestDismiss)
        binding = BottomSheetComposerBinding.inflate(layoutInflater)
        val content = requireNotNull(binding)
        dialog.setContentView(content.root)
        bindToolbarViews(content.root)
        bottomSheetCallback = null
        createBottomSheetBehavior(content.root)
        content.composerContent.apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            val markwon = createRouteMarkwon(requireActivity())
            setContent {
                val state = composerState.value
                val isMessage = state.requestType == KeyUtil.MUT_SAVE_MESSAGE_FEED
                val heading = when {
                    isMessage && state.composerParam?.feedId != null -> getString(R.string.title_composer_edit_message)
                    isMessage -> getString(R.string.title_composer_message)
                    mTitle != 0 -> getString(mTitle)
                    else -> getString(R.string.menu_title_new_activity_post)
                }
                AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                    BackHandler { requestDismiss() }
                    Column(modifier = Modifier.fillMaxSize().nestedScroll(rememberNestedScrollInteropConnection())) {
                        MarkdownComposer(
                            value = state.value,
                            onValueChange = composerViewModel::onValueChange,
                            markwon = markwon,
                            context = ComposerContext(
                                heading = heading,
                                recipient = if (isMessage) state.composerParam?.recipientName.orEmpty() else null,
                                isEditing = state.composerParam?.feedId != null,
                            ),
                            onPickGif = ::openGifPicker,
                            modifier = Modifier.weight(1f),
                            onSubmit = composerViewModel::submit,
                            isSubmitting = state.isSubmitting,
                            onCancelEdit = ::requestDismiss.takeIf { state.composerParam?.feedId != null },
                        )
                        state.error?.let { error ->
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
                    LaunchedEffect(state.submissionSucceeded) {
                        if (state.submissionSucceeded) {
                            composerViewModel.acknowledgeSubmission()
                            requestDismiss()
                        }
                    }
                    if (discardConfirmation.value) {
                        AlertDialog(
                            onDismissRequest = { discardConfirmation.value = false },
                            title = { Text(stringResource(R.string.title_composer_discard)) },
                            text = { Text(stringResource(R.string.message_composer_discard)) },
                            confirmButton = {
                                TextButton(
                                    onClick = {
                                        discardConfirmation.value = false
                                        dismiss()
                                    },
                                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                                ) {
                                    Text(stringResource(R.string.action_composer_discard))
                                }
                            },
                            dismissButton = {
                                TextButton(
                                    onClick = { discardConfirmation.value = false },
                                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                                ) {
                                    Text(stringResource(R.string.action_composer_keep_editing))
                                }
                            },
                        )
                    }
                }
            }
        }
        dialog.setCanceledOnTouchOutside(false)
        dialog.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                requestDismiss()
                true
            } else {
                false
            }
        }
        return dialog
    }

    override fun onStart() {
        val composerParam = composerViewModel.state.value.composerParam
        val isNewMessage = requestType == KeyUtil.MUT_SAVE_MESSAGE_FEED &&
            mTitle != 0 &&
            composerParam?.feedId == null
        if (isNewMessage) {
            // The complete recipient identity is already in the scrollable Compose body.
            mTitle = R.string.title_composer_message
        }
        super.onStart()
        if (requestType == KeyUtil.MUT_SAVE_MESSAGE_FEED && mTitle != 0 && !isNewMessage) {
            toolbarTitle?.text = getString(mTitle, composerParam?.recipientName.orEmpty())
        }
        toolbarState?.setOnClickListener { requestDismiss() }
    }

    private fun requestDismiss() {
        val state = composerViewModel.state.value
        if (state.isSubmitting) return
        if (state.isDirty && state.value.text.isNotBlank()) {
            discardConfirmation.value = true
        } else {
            dismiss()
        }
    }

    private fun openGifPicker() {
        val sheet = BottomSheetGiphy().apply {
            arguments = Bundle().apply {
                putInt(KeyUtil.arg_title, R.string.title_bottom_sheet_giphy)
            }
            onGiphySelected = { giphy ->
                val markup = giphyMarkup(giphy)
                if (markup != null) {
                    val current = composerViewModel.state.value.value
                    composerViewModel.onValueChange(insertAtSelection(current, markup))
                }
            }
        }
        giphySheet = sheet
        activity?.let { host -> sheet.show(host.supportFragmentManager, sheet.tag) }
    }

    override fun onDestroyView() {
        giphySheet?.closeDialog()
        giphySheet = null
        binding?.composerContent?.disposeComposition()
        binding = null
        super.onDestroyView()
    }

    class Builder : BottomSheetBuilder() {
        override fun build(): BottomSheetBase<*> = newInstance(bundle)

        fun setRequestMode(@KeyUtil.RequestType requestType: Int): Builder {
            bundle.putInt(KeyUtil.arg_request_type, requestType)
            return this
        }

        fun setUserActivity(feedList: FeedList): Builder {
            val current = bundle.parcelable<FeedComposerScreenParam>(KeyUtil.arg_model) ?: FeedComposerScreenParam()
            bundle.putParcelable(
                KeyUtil.arg_model,
                current.copy(feedId = feedList.id, draftText = feedList.text),
            )
            return this
        }

        fun setUserActivity(feedItem: FeedItemUiModel): Builder {
            val current = bundle.parcelable<FeedComposerScreenParam>(KeyUtil.arg_model) ?: FeedComposerScreenParam()
            bundle.putParcelable(KeyUtil.arg_model, feedItem.toComposerParam(current))
            return this
        }

        fun setUserModel(userModel: UserBase): Builder {
            val current = bundle.parcelable<FeedComposerScreenParam>(KeyUtil.arg_model) ?: FeedComposerScreenParam()
            bundle.putParcelable(
                KeyUtil.arg_model,
                current.copy(recipientId = userModel.id, recipientName = userModel.name),
            )
            return this
        }

        fun setComposerParam(composerParam: FeedComposerScreenParam): Builder {
            bundle.putParcelable(KeyUtil.arg_model, composerParam)
            return this
        }
    }
}
