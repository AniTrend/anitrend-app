package com.mxt.anitrend.view.fragment.detail

import android.content.Intent
import android.os.Bundle
import android.view.InputDevice
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn

import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.areAnyPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.app.ShareCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.mxt.anitrend.util.CompatUtil
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.mxt.anitrend.R
import com.mxt.anitrend.databinding.ActivityShareContentBinding
import com.mxt.anitrend.model.entity.giphy.Giphy
import com.mxt.anitrend.ui.composer.ComposerContext
import com.mxt.anitrend.ui.composer.ComposerError
import com.mxt.anitrend.ui.composer.DraftDiscardDialog
import com.mxt.anitrend.ui.composer.MarkdownComposer
import com.mxt.anitrend.ui.composer.giphyMarkup
import com.mxt.anitrend.ui.composer.insertAtSelection
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.util.markdown.createRouteMarkwon
import com.mxt.anitrend.view.sheet.BottomSheetGiphy
import com.mxt.anitrend.viewmodel.FeedComposerViewModel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlin.math.abs
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel

/** Destination for composing a post from shared text or a shared subject. */
class SharedContentFragment : androidx.fragment.app.Fragment() {
    private var _binding: ActivityShareContentBinding? = null
    private val binding get() = requireNotNull(_binding)

    private var bottomSheetBehavior: BottomSheetBehavior<*>? = null
    private val composerState = mutableStateOf(FeedComposerViewModel.UiState())
    private val discardConfirmation = mutableStateOf(false)
    private var giphySheet: BottomSheetGiphy? = null

    private val composerViewModel: FeedComposerViewModel by viewModel()
    private val settings: Settings by inject()

    private val bottomSheetCallback = object : BottomSheetBehavior.BottomSheetCallback() {
        override fun onStateChanged(bottomSheet: View, newState: Int) {
            if (
                newState != BottomSheetBehavior.STATE_HIDDEN &&
                newState != BottomSheetBehavior.STATE_COLLAPSED
            ) {
                return
            }
            val state = composerViewModel.state.value
            when {
                state.isSubmitting -> bottomSheetBehavior?.state = BottomSheetBehavior.STATE_EXPANDED
                !state.isDirty || (state.value.text.isBlank() && state.sharedValue.text.isBlank()) -> popShareSheet()
                else -> {
                    bottomSheetBehavior?.state = BottomSheetBehavior.STATE_EXPANDED
                    discardConfirmation.value = true
                }
            }
        }

        override fun onSlide(bottomSheet: View, slideOffset: Float) = Unit
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = ActivityShareContentBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val behavior = BottomSheetBehavior.from(binding.designBottomSheet)
        bottomSheetBehavior = behavior
        behavior.peekHeight = CompatUtil.dipToPx(KeyUtil.PEEK_HEIGHT)
        behavior.setSkipCollapsed(true)
        behavior.addBottomSheetCallback(bottomSheetCallback)
        behavior.state = BottomSheetBehavior.STATE_EXPANDED

        val reader = ShareCompat.IntentReader(requireActivity())
        val sharedText = arguments?.getString(ARG_SHARED_TEXT) ?: reader.text?.toString()
        val subject = arguments?.getString(ARG_SHARED_SUBJECT) ?: reader.subject?.toString()
        composerViewModel.initialize(
            composerParam = null,
            requestType = KeyUtil.MUT_SAVE_TEXT_FEED,
            sharedText = sharedText,
            subject = subject,
        )
        composerState.value = composerViewModel.state.value
        savedInstanceState?.let {
            discardConfirmation.value =
                it.getBoolean(STATE_DISCARD_CONFIRMATION) &&
                composerState.value.isDirty
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                composerViewModel.state.collect { composerState.value = it }
            }
        }

        binding.designBottomSheet.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        val markwon = createRouteMarkwon(requireActivity())
        binding.designBottomSheet.setContent {
            val state = composerState.value
            val hostWindowFocused = LocalWindowInfo.current.isWindowFocused
            val restoreKeyboardFocus = remember { mutableStateOf(false) }
            LaunchedEffect(restoreKeyboardFocus.value, hostWindowFocused) {
                if (restoreKeyboardFocus.value && hostWindowFocused) {
                    val host = binding.designBottomSheet
                    // A recreated host can regain its window without a focused Compose child.
                    if (!host.isInTouchMode && !host.hasFocus()) host.requestFocus()
                    restoreKeyboardFocus.value = false
                }
            }
            AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                BackHandler { requestDismiss() }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = MaterialTheme.shapes.extraLarge,
                ) {
                    SharedContentComposer(
                        state = state,
                        markwon = markwon,
                        isSubmitting = state.isSubmitting,
                        onSharedValueChange = composerViewModel::onSharedValueChange,
                        onShareTypeChange = composerViewModel::selectShareType,
                        onApplySharedContent = composerViewModel::applySharedContent,
                        onValueChange = composerViewModel::onValueChange,
                        onPickGif = ::openGifPicker,
                        onSubmit = composerViewModel::submit,
                        onDismiss = ::requestDismiss,
                    )
                }
                LaunchedEffect(state.submissionSucceeded) {
                    if (state.submissionSucceeded) {
                        composerViewModel.acknowledgeSubmission()
                        popShareSheet()
                    }
                }
                if (discardConfirmation.value) {
                    DraftDiscardDialog(
                        onKeepEditing = {
                            restoreKeyboardFocus.value = !binding.designBottomSheet.isInTouchMode
                            discardConfirmation.value = false
                            bottomSheetBehavior?.state = BottomSheetBehavior.STATE_EXPANDED
                        },
                        onDiscard = {
                            discardConfirmation.value = false
                            popShareSheet()
                        },
                    )
                }
            }
        }
    }

    override fun onViewStateRestored(savedInstanceState: Bundle?) {
        super.onViewStateRestored(savedInstanceState)
        bottomSheetBehavior?.state = BottomSheetBehavior.STATE_EXPANDED
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_DISCARD_CONFIRMATION, discardConfirmation.value)
    }

    private fun requestDismiss() {
        val state = composerViewModel.state.value
        if (state.isSubmitting) return
        if (state.isDirty && (state.value.text.isNotBlank() || state.sharedValue.text.isNotBlank())) {
            bottomSheetBehavior?.state = BottomSheetBehavior.STATE_EXPANDED
            discardConfirmation.value = true
        } else {
            popShareSheet()
        }
    }

    private fun popShareSheet() {
        runCatching { findNavController().popBackStack() }
    }

    private fun openGifPicker() {
        val sheet = BottomSheetGiphy().also { picker ->
            picker.onGiphySelected = { giphy: Giphy ->
                val markup = giphyMarkup(giphy)
                if (markup != null) {
                    val value = composerViewModel.state.value.value
                    composerViewModel.onValueChange(insertAtSelection(value, markup))
                }
            }
        }
        giphySheet = sheet
        sheet.show(childFragmentManager, BottomSheetGiphy::class.java.simpleName)
    }

    override fun onDestroyView() {
        bottomSheetBehavior?.removeBottomSheetCallback(bottomSheetCallback)
        bottomSheetBehavior = null
        giphySheet?.closeDialog()
        giphySheet = null
        binding.designBottomSheet.disposeComposition()
        _binding = null
        super.onDestroyView()
    }

    /** Bundle keys and factories for shared content arguments. */
    companion object {
        const val ARG_SHARED_TEXT = "shared_text"
        const val ARG_SHARED_SUBJECT = "shared_subject"
        private const val STATE_DISCARD_CONFIRMATION = "discard_confirmation"

        fun arguments(intent: Intent): Bundle = arguments(
            sharedText = intent.getStringExtra(Intent.EXTRA_TEXT),
            subject = intent.getStringExtra(Intent.EXTRA_SUBJECT),
        )

        fun arguments(
            sharedText: String?,
            subject: String?,
        ): Bundle = Bundle().apply {
            sharedText?.let { putString(ARG_SHARED_TEXT, it) }
            subject?.let { putString(ARG_SHARED_SUBJECT, it) }
        }
    }
}

@Composable
private fun SharedContentComposer(
    state: FeedComposerViewModel.UiState,
    markwon: io.noties.markwon.Markwon,
    isSubmitting: Boolean,
    onSharedValueChange: (androidx.compose.ui.text.input.TextFieldValue) -> Unit,
    onShareTypeChange: (Int) -> Unit,
    onApplySharedContent: () -> Unit,
    onValueChange: (androidx.compose.ui.text.input.TextFieldValue) -> Unit,
    onPickGif: () -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val shareTypes = stringArrayResource(R.array.post_share_types)
    val nativeInterop = rememberNestedScrollInteropConnection()
    val directDragActive = remember { mutableStateOf(false) }
    val nestedScrollInterop = remember(nativeInterop, directDragActive) {
        object : NestedScrollConnection by nativeInterop {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset = if (source == NestedScrollSource.UserInput && !directDragActive.value) {
                Offset.Zero
            } else {
                nativeInterop.onPreScroll(available, source)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset = if (source == NestedScrollSource.UserInput && !directDragActive.value) {
                Offset.Zero
            } else {
                nativeInterop.onPostScroll(consumed, available, source)
            }
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 360.dp, max = 760.dp)
            .imePadding()
            .pointerInput(directDragActive) {
                awaitPointerEventScope {
                    var activePointer: PointerId? = null
                    var verticalDistance = 0f
                    var dragging = false
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            // Older Android versions can report a trackpad pan as a fake finger press.
                            val indirectPointer = event.motionEvent?.let { motion ->
                                !event.buttons.areAnyPressed &&
                                    (
                                        motion.isFromSource(InputDevice.SOURCE_MOUSE) ||
                                            motion.isFromSource(InputDevice.SOURCE_TOUCHPAD)
                                        )
                            } == true
                            if (
                                indirectPointer ||
                                event.type == PointerEventType.Scroll ||
                                event.type == PointerEventType.PanStart ||
                                event.type == PointerEventType.PanMove ||
                                event.type == PointerEventType.PanEnd
                            ) {
                                activePointer = null
                                verticalDistance = 0f
                                dragging = false
                                directDragActive.value = false
                                continue
                            }
                            val pointer = event.changes.firstOrNull { it.id == activePointer && it.pressed }
                                ?: event.changes.firstOrNull { it.pressed }
                            if (pointer == null) {
                                activePointer = null
                                verticalDistance = 0f
                                dragging = false
                            } else if (pointer.id != activePointer) {
                                activePointer = pointer.id
                                verticalDistance = 0f
                                dragging = false
                            } else {
                                verticalDistance += pointer.position.y - pointer.previousPosition.y
                                if (abs(verticalDistance) >= viewConfiguration.touchSlop) dragging = true
                            }
                            // Focus relocation and indirect scrolling are UserInput, but are not sheet drags.
                            directDragActive.value = dragging
                        }
                    } finally {
                        directDragActive.value = false
                    }
                }
            }
            .nestedScroll(nestedScrollInterop)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.menu_title_new_activity_post),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
            )
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Text(stringResource(R.string.Close))
            }
        }
        MarkdownComposer(
            value = state.value,
            onValueChange = onValueChange,
            markwon = markwon,
            context = ComposerContext(
                heading = stringResource(R.string.menu_title_new_activity_post),
            ),
            onPickGif = onPickGif,
            modifier = Modifier.fillMaxWidth().weight(1f),
            onSubmit = onSubmit,
            isSubmitting = isSubmitting,
            inline = false,
            contentBeforeEditor = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.sheet_share_body), style = MaterialTheme.typography.labelLarge)
                    OutlinedTextField(
                        value = state.sharedValue,
                        onValueChange = onSharedValueChange,
                        enabled = !isSubmitting,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(stringResource(R.string.sheet_share_hint)) },
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = ImeAction.Done),
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(shareTypes.size) { index ->
                            FilterChip(
                                selected = state.shareType == index,
                                enabled = !isSubmitting,
                                onClick = { onShareTypeChange(index) },
                                label = { Text(shareTypes[index]) },
                                leadingIcon = if (state.shareType == index) {
                                    { Icon(painterResource(R.drawable.ic_done_all_grey_600_24dp), contentDescription = null) }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                    Button(
                        onClick = onApplySharedContent,
                        enabled = !isSubmitting,
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Text(stringResource(R.string.Apply))
                    }
                    Text(stringResource(R.string.sheet_share_title), style = MaterialTheme.typography.labelLarge)
                }
            },
        )
        state.error?.let { error ->
            val message = when (error) {
                ComposerError.EmptyInput -> R.string.warning_empty_input
                ComposerError.SubmissionFailed -> R.string.text_error_request
            }
            Text(stringResource(message), color = MaterialTheme.colorScheme.error)
        }
    }
}
