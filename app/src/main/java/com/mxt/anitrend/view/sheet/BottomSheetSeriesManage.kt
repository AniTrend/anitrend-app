package com.mxt.anitrend.view.sheet

import android.app.Dialog
import android.content.res.ColorStateList
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDragHandleView
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.sheet.DismissGuardBottomSheetDialog
import com.mxt.anitrend.domain.model.MediaListDraft
import com.mxt.anitrend.domain.model.toDraft
import com.mxt.anitrend.domain.model.toSaveMediaListEntryCommand
import com.mxt.anitrend.model.entity.anilist.meta.FuzzyDate
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.ui.composer.ComposerContext
import com.mxt.anitrend.ui.composer.MarkdownComposer
import com.mxt.anitrend.ui.composer.giphyMarkup
import com.mxt.anitrend.ui.composer.insertAtSelection
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.medialist.FuzzyDateField
import com.mxt.anitrend.ui.medialist.MediaListNumericControl
import com.mxt.anitrend.ui.state.ErrorState
import com.mxt.anitrend.util.KeyUtil

import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.util.date.DateUtil
import com.mxt.anitrend.util.markdown.createRouteMarkwon
import com.mxt.anitrend.util.media.MediaUtil
import com.mxt.anitrend.viewmodel.MediaListMutationViewModel
import io.noties.markwon.Markwon
import io.wax911.emojify.EmojiManager
import io.wax911.emojify.parser.parseToHtmlHexadecimal
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.activityViewModel
import java.text.DecimalFormatSymbols
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

/** Compose editor for a current user's media-list entry. */
class BottomSheetSeriesManage : BottomSheetDialogFragment() {

    private val mediaListMutationViewModel: MediaListMutationViewModel by activityViewModel()
    private val settings: Settings by inject()
    private val emojiManager: EmojiManager by inject()
    private val routeMarkwon: Markwon by lazy(LazyThreadSafetyMode.NONE) {
        createRouteMarkwon(requireContext())
    }

    private var mediaId: Long = 0L
    private var mediaType: String? = null
    private var composeViewId: Int? = null
    private var manageForm by mutableStateOf<ManageFormState?>(null)
    private var expectedManageRequest by mutableStateOf<MediaListMutationViewModel.ManageTargetRequest?>(null)
    private var discardConfirmationVisible by mutableStateOf(false)
    private var deleteConfirmationVisible by mutableStateOf(false)
    private var mutationPending by mutableStateOf(false)
    private var formErrorResource by mutableStateOf<Int?>(null)
    private var lastMutationKind: MutationKind = MutationKind.SAVE
    private var lastHandledOutcomeVersion: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mediaId = requireArguments().getLong(ARG_MEDIA_ID, 0L).also { check(it > 0L) }
        mediaType = requireArguments().getString(ARG_MEDIA_TYPE)
        manageForm = savedInstanceState?.let(::restoreManageForm)
        composeViewId = savedInstanceState?.getInt(STATE_COMPOSE_VIEW_ID)?.takeIf { it > 0 }
        discardConfirmationVisible = savedInstanceState?.getBoolean(STATE_DISCARD_CONFIRMATION) == true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        manageForm?.let { outState.putManageForm(it) }
        outState.putBoolean(STATE_DISCARD_CONFIRMATION, discardConfirmationVisible)
        composeViewId?.let { outState.putInt(STATE_COMPOSE_VIEW_ID, it) }
        super.onSaveInstanceState(outState)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        mediaListMutationViewModel.reset(mediaId)
        expectedManageRequest = mediaListMutationViewModel.loadManageTarget(mediaId, mediaType)

        val dialog = DismissGuardBottomSheetDialog(requireContext(), theme, ::requestDismiss).apply {
            setCancelable(false)
            setCanceledOnTouchOutside(false)
        }
        val content = ComposeView(requireContext()).apply {
            id = composeViewId ?: android.view.View.generateViewId().also { composeViewId = it }
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) { ManageSheetContent() }
            }
        }
        dialog.setContentView(content)
        dialog.behavior.apply {
            state = BottomSheetBehavior.STATE_EXPANDED
            skipCollapsed = true
            isHideable = true
        }
        return dialog
    }

    @Composable
    private fun ManageSheetContent() {
        BackHandler(enabled = true, onBack = ::requestDismiss)
        val target by mediaListMutationViewModel.manageTarget.collectAsStateWithLifecycle()
        val stateRequest = target.requestOrNull()
        val expectedRequest = expectedManageRequest
        val targetMatches = expectedRequest == null || stateRequest == null || stateRequest == expectedRequest
        val visibleTarget = if (targetMatches) target else MediaListMutationViewModel.ManageTargetState.Idle
        val loadedTarget = visibleTarget as? MediaListMutationViewModel.ManageTargetState.Loaded
        val entryId = loadedTarget?.mediaBase?.mediaListEntry?.id?.takeIf { it > 0L }
        val mutation by remember(mediaId, entryId) {
            mediaListMutationViewModel.observeTarget(mediaId, entryId)
        }.collectAsStateWithLifecycle(initialValue = MediaListMutationViewModel.TargetState())

        LaunchedEffect(target, expectedManageRequest) {
            val resolvedRequest = target.requestOrNull()
            if (expectedManageRequest != null && resolvedRequest != null && resolvedRequest != expectedManageRequest) {
                dismiss()
                return@LaunchedEffect
            }
            when (target) {
                is MediaListMutationViewModel.ManageTargetState.Loaded -> {
                    val loaded = target as MediaListMutationViewModel.ManageTargetState.Loaded
                    val existingForm = manageForm
                    manageForm = when {
                        existingForm == null || !existingForm.matches(loaded.request) -> createManageForm(loaded)
                        existingForm.request.generation != loaded.request.generation -> existingForm.copy(request = loaded.request)
                        else -> existingForm
                    }
                    formErrorResource = null
                }
                is MediaListMutationViewModel.ManageTargetState.Failure -> {
                    if (manageForm?.matches((target as MediaListMutationViewModel.ManageTargetState.Failure).request) != true) {
                        manageForm = null
                    }
                }
                else -> Unit
            }
        }

        LaunchedEffect(mutation.isSaveRunning, mutation.isDeleteRunning) {
            mutationPending = mutation.isSaveRunning || mutation.isDeleteRunning
        }
        LaunchedEffect(mutation.outcomeVersion) {
            if (mutation.outcomeVersion == 0 || mutation.outcomeVersion == lastHandledOutcomeVersion) return@LaunchedEffect
            lastHandledOutcomeVersion = mutation.outcomeVersion
            when {
                mutation.completedAction != null -> {
                    context?.let { safeContext ->
                        Toast.makeText(safeContext, R.string.text_changes_saved, android.widget.Toast.LENGTH_SHORT).show()
                    }
                    dismiss()
                }
                else -> notifyMutationFailed()
            }
        }
        val mutationErrorMessage = if (mutation.outcomeVersion > 0 && mutation.completedAction == null) {
            mutation.errorMessage?.takeIf(String::isNotBlank) ?: stringResource(R.string.text_error_request)
        } else {
            mutation.errorMessage?.takeIf(String::isNotBlank)
        }

        val loaded = loadedTarget
        val currentForm = manageForm?.takeIf { form -> loaded != null && form.matches(loaded.request) }
        val options = mediaListMutationViewModel.currentUserMediaListOptions
            ?.let { listOptions -> if (isAnime(loaded?.mediaBase)) listOptions.animeList else listOptions.mangaList }
        val customListNames = options?.customLists.orEmpty().filter(String::isNotEmpty)
        val advancedScoreNames = options?.advancedScoring.orEmpty()
            .filter(String::isNotEmpty)
            .takeIf { options?.isAdvancedScoringEnabled == true }
            .orEmpty()
        val canManage = loaded?.request?.accountId?.let(mediaListMutationViewModel::isCurrentManageAccount) == true &&
            settings.isAuthenticated

        Surface(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val handleColor = MaterialTheme.colorScheme.outlineVariant.toArgb()
                    AndroidView(
                        factory = { BottomSheetDragHandleView(it) },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        update = { it.imageTintList = ColorStateList.valueOf(handleColor) },
                    )
                    Text(
                        text = loaded?.let { MediaUtil.getMediaTitle(it.mediaBase) }.orEmpty(),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (loaded != null) {
                        Text(
                            text = stringResource(
                                if (entryId == null) R.string.sheet_title_add else R.string.sheet_title_edit,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                HorizontalDivider()

                when (visibleTarget) {
                    is MediaListMutationViewModel.ManageTargetState.Loading,
                    MediaListMutationViewModel.ManageTargetState.Idle,
                    -> {
                        Box(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                    is MediaListMutationViewModel.ManageTargetState.Failure -> {
                        val failure = visibleTarget as MediaListMutationViewModel.ManageTargetState.Failure
                        ErrorState(
                            message = failure.message?.takeIf(String::isNotBlank) ?: stringResource(R.string.text_error_request),
                            onRetry = ::retryManageTarget,
                            modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                        )
                    }
                    is MediaListMutationViewModel.ManageTargetState.Loaded -> {
                        if (currentForm == null) {
                            Box(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator()
                            }
                        } else if (!canManage) {
                            Column(
                                modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = stringResource(R.string.info_login_req),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        } else {
                            ManageSheetForm(
                                mediaBase = loaded!!.mediaBase,
                                form = currentForm,
                                statusLabels = stringArrayResource(R.array.media_list_status).toList(),
                                customLists = customListNames,
                                advancedScores = advancedScoreNames,
                                canDelete = entryId != null,
                                isPending = mutationPending,
                                errorMessage = mutationErrorMessage,
                                formErrorResource = formErrorResource,
                                markwon = routeMarkwon,
                                onFormChange = { proposed ->
                                    manageForm = stageManageFormChange(manageForm, proposed, mutationPending)
                                },
                                onCancel = ::requestDismiss,
                                onSave = { handleSave(loaded!!.mediaBase, customListNames, advancedScoreNames) },
                                onDelete = { deleteConfirmationVisible = true },
                                onRetry = { retryMutation(loaded!!.mediaBase, customListNames, advancedScoreNames) },
                                onPickGif = { value -> if (!mutationPending) openNotesGifPicker(value) },
                            )
                        }
                    }
                }

                if (loaded == null || currentForm == null || !canManage) {
                    HorizontalDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = ::requestDismiss) {
                            Text(stringResource(R.string.Cancel))
                        }
                    }
                }
            }
        }

        val activeLoaded = loadedTarget
        if (discardConfirmationVisible) {
            AlertDialog(
                onDismissRequest = { discardConfirmationVisible = false },
                title = { Text(stringResource(R.string.title_media_list_manage_discard)) },
                text = { Text(stringResource(R.string.message_media_list_manage_discard)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            discardConfirmationVisible = false
                            manageForm = null
                            dismiss()
                        },
                    ) {
                        Text(stringResource(R.string.action_media_list_manage_discard))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { discardConfirmationVisible = false }) {
                        Text(stringResource(R.string.action_media_list_manage_keep_editing))
                    }
                },
            )
        }
        if (deleteConfirmationVisible && activeLoaded != null) {
            AlertDialog(
                onDismissRequest = { deleteConfirmationVisible = false },
                title = { Text(stringResource(R.string.action_remove)) },
                text = { Text(stringResource(R.string.dialog_remove_entry_message)) },
                confirmButton = {
                    TextButton(
                        enabled = !mutationPending,
                        onClick = {
                            deleteConfirmationVisible = false
                            handleDelete(activeLoaded.mediaBase, activeLoaded.request.accountId)
                        },
                    ) {
                        Text(stringResource(R.string.action_remove), color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { deleteConfirmationVisible = false }) {
                        Text(stringResource(R.string.Cancel))
                    }
                },
            )
        }
    }

    private fun createManageForm(
        loaded: MediaListMutationViewModel.ManageTargetState.Loaded,
    ): ManageFormState {
        val initialDraft = loaded.mediaBase.mediaListEntry?.toDraft() ?: emptyMediaListDraft()
        val scoreFormat = mediaListMutationViewModel.currentUserMediaListOptions?.scoreFormat ?: KeyUtil.POINT_100
        val scoreSpec = manageScoreFormat(scoreFormat)
        val initialNotes = decodeNotesIfEncoded(initialDraft.notes).orEmpty()
        return ManageFormState(
            request = loaded.request,
            initialDraft = initialDraft,
            draft = initialDraft,
            scoreFormat = scoreFormat,
            statusWarningResource = null,
            scoreValue = TextFieldValue(formatManageScore(initialDraft.score, scoreSpec)),
            progressValue = TextFieldValue(initialDraft.progress.toString()),
            volumesValue = TextFieldValue(initialDraft.progressVolumes.toString()),
            repeatValue = TextFieldValue(initialDraft.repeat.toString()),
            notesValue = TextFieldValue(initialNotes, TextRange(initialNotes.length)),
        )
    }

    private fun handleSave(
        mediaBase: MediaBase,
        availableCustomLists: List<String>,
        advancedScoreCategories: List<String>,
    ) {
        val form = manageForm ?: return
        if (mutationPending) return
        val expectedAccountId = form.request.accountId
        if (!settings.isAuthenticated ||
            expectedAccountId == null ||
            !mediaListMutationViewModel.isCurrentManageAccount(expectedAccountId)
        ) {
            formErrorResource = R.string.info_login_req
            return
        }
        val progress = form.draft.progress
        val repeat = form.draft.repeat
        val validation = validateManageForm(progress, repeat)
        if (!validation.isValid) {
            formErrorResource = validation.errorResId ?: R.string.text_error_request
            return
        }

        val isAnime = isAnime(mediaBase)
        val statusIndex = MEDIA_LIST_STATUSES.indexOf(form.draft.status ?: KeyUtil.PLANNING).let { index ->
            if (index >= 0) index else MEDIA_LIST_STATUSES.indexOf(KeyUtil.PLANNING)
        }
        val typeOptions = mediaListMutationViewModel.currentUserMediaListOptions
            ?.let { if (isAnime) it.animeList else it.mangaList }
        val advancedScores = advancedScoreCategories.takeIf {
            typeOptions?.isAdvancedScoringEnabled == true && it.isNotEmpty()
        }?.associateWith { category ->
            form.draft.advancedScores?.get(category)?.coerceIn(0f, 100f) ?: 0f
        }
        val customLists = if (availableCustomLists.isNotEmpty()) {
            form.draft.customLists.orEmpty().filter { it in availableCustomLists }
        } else {
            null
        }
        val notes = emojiManager.parseToHtmlHexadecimal(form.notesValue.text)
        val updatedDraft = buildMediaListFromForm(
            draft = form.draft,
            statusIndex = statusIndex,
            statuses = MEDIA_LIST_STATUSES,
            progress = progress,
            repeat = repeat,
            score = form.draft.score,
            progressVolumes = if (isAnime) 0 else form.draft.progressVolumes,
            isAnime = isAnime,
            startedAt = form.draft.startedAt,
            completedAt = form.draft.completedAt,
            isHidden = form.draft.isHidden,
            isHiddenFromStatusLists = form.draft.isHiddenFromStatusLists,
            priority = form.draft.priority.coerceIn(0, 255),
            notes = notes,
            advancedScores = advancedScores,
            customLists = customLists,
        )
        manageForm = form.copy(draft = updatedDraft)
        formErrorResource = null
        lastMutationKind = MutationKind.SAVE
        val entryId = mediaBase.mediaListEntry?.id?.takeIf { it > 0L }
        val command = updatedDraft.toSaveMediaListEntryCommand(mediaId = mediaBase.id, entryId = entryId)
        mutationPending = true
        notifyMutationStarted(mediaBase.id)
        if (!mediaListMutationViewModel.save(command, expectedAccountId)) {
            mutationPending = false
            notifyMutationFailed()
            formErrorResource = R.string.text_error_request
        }
    }

    private fun handleDelete(
        mediaBase: MediaBase,
        expectedAccountId: Long?,
    ) {
        if (mutationPending) return
        val accountId = expectedAccountId
        if (!settings.isAuthenticated ||
            accountId == null ||
            !mediaListMutationViewModel.isCurrentManageAccount(accountId)
        ) {
            formErrorResource = R.string.info_login_req
            return
        }
        val entryId = mediaBase.mediaListEntry?.id?.takeIf { it > 0L } ?: return
        formErrorResource = null
        lastMutationKind = MutationKind.DELETE
        mutationPending = true
        notifyMutationStarted(mediaBase.id)
        if (!mediaListMutationViewModel.delete(entryId = entryId, mediaId = mediaBase.id, expectedAccountId = accountId)) {
            mutationPending = false
            notifyMutationFailed()
            formErrorResource = R.string.text_error_request
        }
    }

    private fun retryMutation(
        mediaBase: MediaBase,
        availableCustomLists: List<String>,
        advancedScoreCategories: List<String>,
    ) {
        when (lastMutationKind) {
            MutationKind.SAVE -> handleSave(mediaBase, availableCustomLists, advancedScoreCategories)
            MutationKind.DELETE -> handleDelete(mediaBase, manageForm?.request?.accountId)
        }
    }

    private fun openNotesGifPicker(value: TextFieldValue) {
        if (mutationPending || parentFragmentManager.findFragmentByTag(GIPHY_PICKER_TAG) != null) return
        BottomSheetGiphy().apply {
            onGiphySelected = { giphy ->
                val insertion = giphyMarkup(giphy)
                if (insertion != null && !mutationPending) {
                    val updatedValue = insertAtSelection(value, insertion)
                    manageForm = manageForm?.let { form ->
                        stageManageFormChange(form, form.updateNotes(updatedValue), mutationPending)
                    }
                }
            }
        }.show(parentFragmentManager, GIPHY_PICKER_TAG)
    }

    private fun notifyMutationStarted(id: Long) {
        parentFragmentManager.setFragmentResult(
            MEDIA_LIST_MUTATION_STARTED_RESULT_KEY,
            Bundle().apply { putLong(MEDIA_LIST_MUTATION_STARTED_MEDIA_ID, id) },
        )
    }

    private fun notifyMutationFailed() {
        parentFragmentManager.setFragmentResult(
            MEDIA_LIST_MUTATION_FAILED_RESULT_KEY,
            Bundle().apply { putLong(MEDIA_LIST_MUTATION_FAILED_MEDIA_ID, mediaId) },
        )
    }

    private fun retryManageTarget() {
        expectedManageRequest = mediaListMutationViewModel.loadManageTarget(mediaId, mediaType)
    }

    private fun requestDismiss() {
        if (mutationPending) return
        if (manageForm?.requiresDiscardConfirmation() == true) {
            discardConfirmationVisible = true
        } else {
            dismiss()
        }
    }

    companion object {
        internal const val ARG_MEDIA_ID = "arg_media_id"
        internal const val ARG_MEDIA_TYPE = "arg_media_type"
        internal const val MEDIA_LIST_MUTATION_STARTED_RESULT_KEY = "media_list_mutation_started"
        internal const val MEDIA_LIST_MUTATION_STARTED_MEDIA_ID = "media_list_mutation_started_media_id"
        internal const val MEDIA_LIST_MUTATION_FAILED_RESULT_KEY = "media_list_mutation_failed"
        internal const val MEDIA_LIST_MUTATION_FAILED_MEDIA_ID = "media_list_mutation_failed_media_id"

        private const val STATE_FORM_PRESENT = "state_manage_form_present"
        private const val STATE_DISCARD_CONFIRMATION = "state_manage_discard_confirmation"
        private const val GIPHY_PICKER_TAG = "manage_notes_giphy_picker"
        private const val STATE_COMPOSE_VIEW_ID = "state_manage_compose_view_id"

        fun newInstance(mediaId: Long, mediaType: String?): BottomSheetSeriesManage = BottomSheetSeriesManage().apply {
            require(mediaId > 0L)
            arguments = Bundle().apply {
                putLong(ARG_MEDIA_ID, mediaId)
                putString(ARG_MEDIA_TYPE, mediaType)
            }
        }
    }

    private fun restoreManageForm(state: Bundle): ManageFormState? {
        if (!state.getBoolean(STATE_FORM_PRESENT)) return null
        val accountId = if (state.getBoolean("form.account_present")) state.getLong("form.account_id") else null
        val request = MediaListMutationViewModel.ManageTargetRequest(
            mediaId = state.getLong("form.media_id"),
            mediaType = state.getString("form.media_type"),
            accountId = accountId,
            generation = state.getLong("form.generation"),
        )
        return ManageFormState(
            request = request,
            initialDraft = state.getManageDraft("form.initial"),
            draft = state.getManageDraft("form.current"),
            scoreFormat = state.getString("form.score_format") ?: KeyUtil.POINT_100,
            statusWarningResource = state.getInt("form.warning").takeIf { it != 0 },
            scoreValue = state.getTextFieldValue("form.score"),
            progressValue = state.getTextFieldValue("form.progress"),
            volumesValue = state.getTextFieldValue("form.volumes"),
            repeatValue = state.getTextFieldValue("form.repeat"),
            notesValue = state.getTextFieldValue("form.notes"),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ManageSheetForm(
    mediaBase: MediaBase,
    form: ManageFormState,
    statusLabels: List<String>,
    customLists: List<String>,
    advancedScores: List<String>,
    canDelete: Boolean,
    isPending: Boolean,
    errorMessage: String?,
    formErrorResource: Int?,
    markwon: Markwon,
    onFormChange: (ManageFormState) -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onRetry: () -> Unit,
    onPickGif: (TextFieldValue) -> Unit,
) {
    val isAnime = isAnime(mediaBase)
    val progressMaximum = if (isAnime) mediaBase.episodes else mediaBase.chapters
    val volumesMaximum = mediaBase.volumes
    val scoreFormat = manageScoreFormat(form.scoreFormat)
    val statuses = MEDIA_LIST_STATUSES
    // The expanded composer uses weighted content; bound its height inside the form's LazyColumn item.
    val notesComposerMaxHeight = (LocalConfiguration.current.screenHeightDp.dp * 0.9f).coerceAtLeast(360.dp)
    val selectedStatus = form.draft.status ?: KeyUtil.PLANNING
    val state = rememberLazyListState()
    var datePicker by remember { mutableStateOf<DateField?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().nestedScroll(rememberWindowFocusedNestedScrollInteropConnection()),
            state = state,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            item(key = "status-score") {
                FormSection(title = stringResource(R.string.section_status_score)) {
                    Text(
                        text = stringResource(R.string.dialog_title_status),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(statuses, key = { _, status -> status }) { index, status ->
                            val selected = status == selectedStatus
                            val label = statusLabels.getOrNull(index).orEmpty()
                            FilterChip(
                                selected = selected,
                                enabled = !isPending,
                                onClick = {
                                    val effect = computeStatusSelectionEffects(index, statuses, mediaBase, isAnime)
                                        ?: return@FilterChip
                                    var updated = form.copy(
                                        draft = form.draft.copy(status = effect.newStatus),
                                        statusWarningResource = effect.warningResId,
                                    )
                                    effect.autoFillProgress?.let { total ->
                                        updated = updated.withProgress(total)
                                    }
                                    effect.autoFillVolumes?.let { total ->
                                        updated = updated.withVolumes(total)
                                    }
                                    onFormChange(updated)
                                },
                                label = { Text(label) },
                                leadingIcon = if (selected) {
                                    {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_done_all_grey_600_24dp),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        )
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                    form.statusWarningResource?.let { warning ->
                        Text(
                            text = stringResource(warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Text(
                        text = stringResource(R.string.dialog_title_score),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    MediaListNumericControl(
                        enabled = !isPending,
                        value = form.scoreValue,
                        maximumLabel = formatScoreMaximum(scoreFormat),
                        keyboardType = if (scoreFormat.supportsDecimalInput) KeyboardType.Decimal else KeyboardType.Number,
                        onValueChange = { value -> onFormChange(form.withScore(value)) },
                        onDecrement = {
                            onFormChange(form.withScoreStep(-scoreFormat.step, scoreFormat))
                        },
                        onIncrement = {
                            onFormChange(form.withScoreStep(scoreFormat.step, scoreFormat))
                        },
                    )
                }
            }

            item(key = "progress") {
                FormSection(title = stringResource(R.string.section_progress)) {
                    FormFieldLabel(stringResource(if (isAnime) R.string.dialog_title_episodes else R.string.dialog_title_chapters_read))
                    MediaListNumericControl(
                        enabled = !isPending,
                        value = form.progressValue,
                        maximumLabel = progressMaximum.takeIf { it > 0 }?.let { "/ $it" },
                        keyboardType = KeyboardType.Number,
                        onValueChange = { value ->
                            onFormChange(form.withProgressInput(value, progressMaximum))
                        },
                        onDecrement = {
                            onFormChange(form.withProgress((form.draft.progress - 1).coerceAtLeast(0)))
                        },
                        onIncrement = {
                            if (progressMaximum <= 0 || form.draft.progress < progressMaximum) {
                                onFormChange(form.withProgress(form.draft.progress + 1))
                            }
                        },
                    )
                    if (!isAnime) {
                        FormFieldLabel(stringResource(R.string.dialog_title_volumes_read))
                        MediaListNumericControl(
                            enabled = !isPending,
                            value = form.volumesValue,
                            maximumLabel = volumesMaximum.takeIf { it > 0 }?.let { "/ $it" },
                            keyboardType = KeyboardType.Number,
                            onValueChange = { value -> onFormChange(form.withVolumesInput(value, volumesMaximum)) },
                            onDecrement = {
                                onFormChange(form.withVolumes((form.draft.progressVolumes - 1).coerceAtLeast(0)))
                            },
                            onIncrement = {
                                if (volumesMaximum <= 0 || form.draft.progressVolumes < volumesMaximum) {
                                    onFormChange(form.withVolumes(form.draft.progressVolumes + 1))
                                }
                            },
                        )
                    }
                    FormFieldLabel(stringResource(if (isAnime) R.string.dialog_title_rewatched else R.string.dialog_title_reread))
                    MediaListNumericControl(
                        enabled = !isPending,
                        value = form.repeatValue,
                        maximumLabel = null,
                        keyboardType = KeyboardType.Number,
                        onValueChange = { value -> onFormChange(form.withRepeatInput(value)) },
                        onDecrement = { onFormChange(form.withRepeat((form.draft.repeat - 1).coerceAtLeast(0))) },
                        onIncrement = { onFormChange(form.withRepeat(form.draft.repeat + 1)) },
                    )
                }
            }

            item(key = "dates") {
                FormSection(title = stringResource(R.string.section_dates)) {
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        if (maxWidth < 460.dp) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                DateInput(
                                    enabled = !isPending,
                                    label = stringResource(R.string.dialog_title_started_at),
                                    date = form.draft.startedAt,
                                    onClick = { datePicker = DateField.STARTED },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                DateInput(
                                    enabled = !isPending,
                                    label = stringResource(R.string.dialog_title_completed_at),
                                    date = form.draft.completedAt,
                                    onClick = { datePicker = DateField.COMPLETED },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                DateInput(
                                    enabled = !isPending,
                                    label = stringResource(R.string.dialog_title_started_at),
                                    date = form.draft.startedAt,
                                    onClick = { datePicker = DateField.STARTED },
                                    modifier = Modifier.weight(1f),
                                )
                                DateInput(
                                    enabled = !isPending,
                                    label = stringResource(R.string.dialog_title_completed_at),
                                    date = form.draft.completedAt,
                                    onClick = { datePicker = DateField.COMPLETED },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            item(key = "privacy-priority") {
                FormSection(title = stringResource(R.string.section_privacy_priority)) {
                    ToggleField(
                        label = stringResource(R.string.dialog_title_private),
                        checked = form.draft.isHidden,
                        enabled = !isPending,
                        onCheckedChange = { checked -> onFormChange(form.copy(draft = form.draft.copy(isHidden = checked))) },
                    )
                    ToggleField(
                        label = stringResource(R.string.dialog_title_hidden_from_status_lists),
                        checked = form.draft.isHiddenFromStatusLists,
                        enabled = !isPending,
                        onCheckedChange = { checked ->
                            onFormChange(form.copy(draft = form.draft.copy(isHiddenFromStatusLists = checked)))
                        },
                    )
                    Text(
                        text = stringResource(R.string.hidden_from_status_lists_summary),
                        modifier = Modifier.padding(start = 16.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FormFieldLabel(stringResource(R.string.dialog_title_priority))
                    Slider(
                        value = form.draft.priority.toFloat().coerceIn(0f, 255f),
                        enabled = !isPending,
                        onValueChange = { value ->
                            onFormChange(form.copy(draft = form.draft.copy(priority = value.roundToInt().coerceIn(0, 255))))
                        },
                        valueRange = 0f..255f,
                        steps = 254,
                    )
                    Text(
                        text = stringResource(R.string.priority_value, form.draft.priority.coerceIn(0, 255)),
                        modifier = Modifier.align(Alignment.End),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item(key = "notes") {
                FormSection(title = stringResource(R.string.dialog_title_notes)) {
                    MarkdownComposer(
                        value = form.notesValue,
                        onValueChange = { value -> onFormChange(form.updateNotes(value)) },
                        markwon = markwon,
                        context = ComposerContext(heading = stringResource(R.string.dialog_title_notes)),
                        onPickGif = { onPickGif(form.notesValue) },
                        modifier = Modifier.fillMaxWidth().heightIn(max = notesComposerMaxHeight),
                        onSubmit = null,
                        isSubmitting = isPending,
                        onCancelEdit = null,
                        onExpand = null,
                        inline = false,
                    )
                }
            }

            if (customLists.isNotEmpty()) {
                item(key = "custom-lists") {
                    FormSection(title = stringResource(R.string.dialog_title_custom_lists)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            customLists.forEach { name ->
                                val selected = name in form.draft.customLists.orEmpty()
                                FilterChip(
                                    enabled = !isPending,
                                    selected = selected,
                                    onClick = {
                                        val selectedLists = form.draft.customLists.orEmpty().toMutableSet()
                                        if (selected) selectedLists.remove(name) else selectedLists.add(name)
                                        onFormChange(form.copy(draft = form.draft.copy(customLists = selectedLists.toList())))
                                    },
                                    label = { Text(name) },
                                    leadingIcon = if (selected) {
                                        {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_done_all_grey_600_24dp),
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                    }
                }
            }

            if (advancedScores.isNotEmpty()) {
                item(key = "advanced-scores") {
                    FormSection(title = stringResource(R.string.dialog_title_advanced_scores)) {
                        advancedScores.forEach { category ->
                            val value = form.draft.advancedScores?.get(category)?.coerceIn(0f, 100f) ?: 0f
                            Text(
                                text = category,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Slider(
                                enabled = !isPending,
                                value = value,
                                onValueChange = { score ->
                                    val completeScores = advancedScores.associateWith { key ->
                                        if (key == category) {
                                            score.roundToInt().toFloat()
                                        } else {
                                            form.draft.advancedScores?.get(key)?.coerceIn(0f, 100f) ?: 0f
                                        }
                                    }
                                    onFormChange(form.copy(draft = form.draft.copy(advancedScores = completeScores)))
                                },
                                valueRange = 0f..100f,
                                steps = 99,
                            )
                            Text(
                                text = value.roundToInt().toString(),
                                modifier = Modifier.align(Alignment.End),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item(key = "form-errors") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    formErrorResource?.let { error ->
                        Text(
                            text = stringResource(error),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    errorMessage?.takeIf(String::isNotBlank)?.let { error ->
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                        TextButton(onClick = onRetry, enabled = !isPending) {
                            Text(stringResource(R.string.Retry))
                        }
                    }
                }
            }
        }

        HorizontalDivider()
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextButton(
                onClick = onCancel,
                enabled = !isPending,
            ) {
                Text(stringResource(R.string.Cancel))
            }
            if (canDelete) {
                TextButton(
                    onClick = onDelete,
                    enabled = !isPending,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.action_remove))
                }
            }
            Button(
                onClick = onSave,
                enabled = !isPending,
            ) {
                if (isPending) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(if (canDelete) R.string.action_save else R.string.action_add_to_list))
                }
            }
        }
    }

    if (datePicker != null) {
        val selectedDate = when (datePicker) {
            DateField.STARTED -> form.draft.startedAt
            DateField.COMPLETED -> form.draft.completedAt
            null -> null
        }
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = fuzzyDatePickerSeedMillis(selectedDate))
        val pickerTitle = stringResource(
            if (datePicker == DateField.STARTED) R.string.dialog_title_started_at else R.string.dialog_title_completed_at,
        )
        DatePickerDialog(
            onDismissRequest = { datePicker = null },
            confirmButton = {
                TextButton(
                    enabled = !isPending && pickerState.selectedDateMillis != null,
                    onClick = {
                        val millis = pickerState.selectedDateMillis ?: return@TextButton
                        val date = fuzzyDateFromPickerMillis(millis)
                        val updated = when (datePicker) {
                            DateField.STARTED -> form.copy(draft = form.draft.copy(startedAt = date))
                            DateField.COMPLETED -> form.copy(draft = form.draft.copy(completedAt = date))
                            null -> form
                        }
                        onFormChange(updated)
                        datePicker = null
                    },
                ) {
                    Text(stringResource(R.string.Apply))
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        enabled = !isPending,
                        onClick = {
                            val clearedDate = FuzzyDate(day = 0, month = 0, year = 0)
                            val updated = when (datePicker) {
                                DateField.STARTED -> form.copy(draft = form.draft.copy(startedAt = clearedDate))
                                DateField.COMPLETED -> form.copy(draft = form.draft.copy(completedAt = clearedDate))
                                null -> form
                            }
                            onFormChange(updated)
                            datePicker = null
                        },
                    ) {
                        Text(stringResource(R.string.dialog_button_clear))
                    }
                    TextButton(onClick = { datePicker = null }) {
                        Text(stringResource(R.string.Cancel))
                    }
                }
            },
        ) {
            DatePicker(
                state = pickerState,
                title = {
                    Text(
                        text = pickerTitle,
                        modifier = Modifier.padding(start = 24.dp, top = 16.dp, end = 12.dp),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            )
        }
    }
}

@Composable
private fun rememberWindowFocusedNestedScrollInteropConnection(): NestedScrollConnection {
    val hostView = LocalView.current
    val nativeConnection = rememberNestedScrollInteropConnection()
    return remember(hostView, nativeConnection) {
        // A child dialog leaves focus/viewport animations running in this inactive host.
        // Native consumption moves its sheet instead of the content and keeps that animation alive.
        // Post-fling stays delegated so native nested scrolling still ends after focus loss.
        object : NestedScrollConnection by nativeConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset = if (hostView.hasWindowFocus()) nativeConnection.onPreScroll(available, source) else Offset.Zero

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset = if (hostView.hasWindowFocus()) nativeConnection.onPostScroll(consumed, available, source) else Offset.Zero

            override suspend fun onPreFling(available: Velocity): Velocity = if (hostView.hasWindowFocus()) nativeConnection.onPreFling(available) else Velocity.Zero
        }
    }
}

@Composable
private fun FormSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        content()
    }
}

@Composable
private fun ColumnScope.FormFieldLabel(label: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ToggleField(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@Composable
private fun DateInput(
    label: String,
    date: FuzzyDate?,
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val value = DateUtil.convertDate(date) ?: stringResource(R.string.TBA)
        FuzzyDateField(
            value = value,
            contentDescription = "$label, $value",
            onClick = onClick,
            enabled = enabled,
        )
    }
}

private enum class DateField { STARTED, COMPLETED }

private fun MediaListMutationViewModel.ManageTargetState.requestOrNull(): MediaListMutationViewModel.ManageTargetRequest? = when (this) {
    MediaListMutationViewModel.ManageTargetState.Idle -> null
    is MediaListMutationViewModel.ManageTargetState.Loading -> request
    is MediaListMutationViewModel.ManageTargetState.Loaded -> request
    is MediaListMutationViewModel.ManageTargetState.Failure -> request
}

private enum class MutationKind { SAVE, DELETE }

internal data class ManageFormState(
    val request: MediaListMutationViewModel.ManageTargetRequest,
    val initialDraft: MediaListDraft,
    val draft: MediaListDraft,
    val scoreFormat: String,
    val statusWarningResource: Int?,
    val scoreValue: TextFieldValue,
    val progressValue: TextFieldValue,
    val volumesValue: TextFieldValue,
    val repeatValue: TextFieldValue,
    val notesValue: TextFieldValue,
) {
    fun matches(request: MediaListMutationViewModel.ManageTargetRequest): Boolean = this.request.mediaId == request.mediaId &&
        this.request.mediaType == request.mediaType &&
        this.request.accountId == request.accountId

    fun requiresDiscardConfirmation(): Boolean = !isSameManageDraft(initialDraft, draft) && (initialDraft.hasManageContent() || draft.hasManageContent())

    fun updateNotes(value: TextFieldValue): ManageFormState = if (value.text == notesValue.text) {
        copy(notesValue = value)
    } else {
        copy(notesValue = value, draft = draft.copy(notes = value.text))
    }

    fun withProgress(value: Int): ManageFormState {
        val bounded = value.coerceAtLeast(0)
        val text = bounded.toString()
        return copy(progressValue = TextFieldValue(text, TextRange(text.length)), draft = draft.copy(progress = bounded))
    }

    fun withProgressInput(value: TextFieldValue, maximum: Int): ManageFormState {
        val updated = updateIntegerField(value, progressValue, draft.progress, maximum)
        return copy(progressValue = updated.text, draft = draft.copy(progress = updated.value))
    }

    fun withVolumes(value: Int): ManageFormState {
        val bounded = value.coerceAtLeast(0)
        val text = bounded.toString()
        return copy(volumesValue = TextFieldValue(text, TextRange(text.length)), draft = draft.copy(progressVolumes = bounded))
    }

    fun withVolumesInput(value: TextFieldValue, maximum: Int): ManageFormState {
        val updated = updateIntegerField(value, volumesValue, draft.progressVolumes, maximum)
        return copy(volumesValue = updated.text, draft = draft.copy(progressVolumes = updated.value))
    }

    fun withRepeat(value: Int): ManageFormState {
        val bounded = value.coerceAtLeast(0)
        val text = bounded.toString()
        return copy(repeatValue = TextFieldValue(text, TextRange(text.length)), draft = draft.copy(repeat = bounded))
    }

    fun withRepeatInput(value: TextFieldValue): ManageFormState {
        val updated = updateIntegerField(value, repeatValue, draft.repeat, maximum = 0)
        return copy(repeatValue = updated.text, draft = draft.copy(repeat = updated.value))
    }

    fun withScore(value: TextFieldValue): ManageFormState {
        val specification = manageScoreFormat(scoreFormat)
        val decimalSeparator = DecimalFormatSymbols.getInstance(Locale.getDefault()).decimalSeparator
        if (value.text.any { !it.isDigit() && !(specification.supportsDecimalInput && it == decimalSeparator) }) return this
        if (value.text.isEmpty()) {
            return copy(scoreValue = value, draft = draft.copy(score = 0f))
        }
        val parsed = value.text.replace(decimalSeparator, '.').toFloatOrNull()
        if (parsed == null) return copy(scoreValue = value)
        val normalized = if (specification.supportsDecimalInput && parsed > specification.maximum) parsed / 10f else parsed
        if (normalized !in 0f..specification.maximum) {
            val reverted = formatManageScore(draft.score, specification)
            return copy(scoreValue = TextFieldValue(reverted, TextRange(reverted.length)))
        }
        val normalizedText = if (normalized != parsed) {
            val text = formatManageScore(normalized, specification)
            TextFieldValue(text, TextRange(text.length))
        } else {
            value
        }
        return copy(scoreValue = normalizedText, draft = draft.copy(score = normalized))
    }

    fun withScoreStep(delta: Float, specification: ManageScoreFormat): ManageFormState {
        val candidate = draft.score + delta
        if (candidate !in 0f..specification.maximum) return this
        val next = if (specification.supportsDecimalInput) (candidate * 10f).roundToInt() / 10f else candidate
        val text = formatManageScore(next, specification)
        return copy(scoreValue = TextFieldValue(text, TextRange(text.length)), draft = draft.copy(score = next))
    }
}

internal fun stageManageFormChange(
    current: ManageFormState?,
    proposed: ManageFormState,
    isPending: Boolean,
): ManageFormState? = if (current == null || isPending) current else proposed

private data class IntegerFieldValue(val text: TextFieldValue, val value: Int)

private fun updateIntegerField(
    input: TextFieldValue,
    currentText: TextFieldValue,
    currentValue: Int,
    maximum: Int,
): IntegerFieldValue {
    if (!input.text.all(Char::isDigit)) return IntegerFieldValue(currentText, currentValue)
    val parsed = input.text.toIntOrNull() ?: 0
    if (maximum > 0 && parsed > maximum) {
        val reverted = currentValue.toString()
        return IntegerFieldValue(TextFieldValue(reverted, TextRange(reverted.length)), currentValue)
    }
    return IntegerFieldValue(input, parsed)
}

private fun isAnime(mediaBase: MediaBase?): Boolean = mediaBase?.type == null || mediaBase.type == KeyUtil.ANIME

private val MEDIA_LIST_STATUSES = arrayOf(
    KeyUtil.CURRENT,
    KeyUtil.PLANNING,
    KeyUtil.COMPLETED,
    KeyUtil.DROPPED,
    KeyUtil.PAUSED,
    KeyUtil.REPEATING,
)

private fun emptyMediaListDraft() = MediaListDraft(
    status = null,
    score = 0f,
    scoreRaw = null,
    progress = 0,
    progressVolumes = 0,
    repeat = 0,
    priority = 0,
    isHidden = false,
    isHiddenFromStatusLists = false,
    notes = null,
    advancedScores = null,
    customLists = null,
    startedAt = null,
    completedAt = null,
)

private fun isSameManageDraft(first: MediaListDraft, second: MediaListDraft): Boolean = first.status == second.status &&
    first.score == second.score &&
    first.scoreRaw == second.scoreRaw &&
    first.progress == second.progress &&
    first.progressVolumes == second.progressVolumes &&
    first.repeat == second.repeat &&
    first.priority == second.priority &&
    first.isHidden == second.isHidden &&
    first.isHiddenFromStatusLists == second.isHiddenFromStatusLists &&
    first.notes == second.notes &&
    first.advancedScores == second.advancedScores &&
    first.customLists == second.customLists &&
    sameFuzzyDate(first.startedAt, second.startedAt) &&
    sameFuzzyDate(first.completedAt, second.completedAt)

private fun sameFuzzyDate(first: FuzzyDate?, second: FuzzyDate?): Boolean = first?.year == second?.year && first?.month == second?.month && first?.day == second?.day

private fun MediaListDraft.hasManageContent(): Boolean = status != null ||
    score != 0f ||
    progress != 0 ||
    progressVolumes != 0 ||
    repeat != 0 ||
    priority != 0 ||
    isHidden ||
    isHiddenFromStatusLists ||
    !notes.isNullOrBlank() ||
    !advancedScores.isNullOrEmpty() ||
    !customLists.isNullOrEmpty() ||
    startedAt?.isValidDate == true ||
    completedAt?.isValidDate == true

private fun formatManageScore(score: Float, specification: ManageScoreFormat): String = if (specification.supportsDecimalInput) {
    String.format(Locale.getDefault(), "%.1f", score)
} else {
    String.format(Locale.getDefault(), "%d", score.toInt())
}

private fun formatScoreMaximum(specification: ManageScoreFormat): String = if (specification.supportsDecimalInput) {
    String.format(Locale.getDefault(), "/ %.1f", specification.maximum)
} else {
    String.format(Locale.getDefault(), "/ %d", specification.maximum.toInt())
}

private fun fuzzyDatePickerSeedMillis(date: FuzzyDate?): Long = fuzzyDatePickerSeedMillis(date, Calendar.getInstance())

internal fun fuzzyDatePickerSeedMillis(date: FuzzyDate?, now: Calendar): Long {
    val year = date?.year?.takeIf { it > 0 } ?: now.get(Calendar.YEAR)
    val month = date?.month?.takeIf { it in 1..12 } ?: now.get(Calendar.MONTH) + 1
    val day = date?.day?.takeIf { it in 1..31 } ?: now.get(Calendar.DAY_OF_MONTH)
    val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
    utc.clear()
    utc.set(Calendar.YEAR, year)
    utc.set(Calendar.MONTH, month - 1)
    utc.set(Calendar.DAY_OF_MONTH, 1)
    val finalDay = day.coerceIn(1, utc.getActualMaximum(Calendar.DAY_OF_MONTH))
    utc.set(Calendar.DAY_OF_MONTH, finalDay)
    utc.set(Calendar.HOUR_OF_DAY, 12)
    return utc.timeInMillis
}

internal fun fuzzyDateFromPickerMillis(millis: Long): FuzzyDate {
    val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = millis }
    return FuzzyDate(
        day = utc.get(Calendar.DAY_OF_MONTH),
        month = utc.get(Calendar.MONTH) + 1,
        year = utc.get(Calendar.YEAR),
    )
}

private fun Bundle.putManageForm(form: ManageFormState) {
    putBoolean("state_manage_form_present", true)
    putLong("form.media_id", form.request.mediaId)
    putString("form.media_type", form.request.mediaType)
    putBoolean("form.account_present", form.request.accountId != null)
    putLong("form.account_id", form.request.accountId ?: 0L)
    putLong("form.generation", form.request.generation)
    putString("form.score_format", form.scoreFormat)
    putInt("form.warning", form.statusWarningResource ?: 0)
    putManageDraft("form.initial", form.initialDraft)
    putManageDraft("form.current", form.draft)
    putTextFieldValue("form.score", form.scoreValue)
    putTextFieldValue("form.progress", form.progressValue)
    putTextFieldValue("form.volumes", form.volumesValue)
    putTextFieldValue("form.repeat", form.repeatValue)
    putTextFieldValue("form.notes", form.notesValue)
}

private fun Bundle.putManageDraft(prefix: String, draft: MediaListDraft) {
    putString("$prefix.status", draft.status)
    putFloat("$prefix.score", draft.score)
    putBoolean("$prefix.score_raw_present", draft.scoreRaw != null)
    putInt("$prefix.score_raw", draft.scoreRaw ?: 0)
    putInt("$prefix.progress", draft.progress)
    putInt("$prefix.volumes", draft.progressVolumes)
    putInt("$prefix.repeat", draft.repeat)
    putInt("$prefix.priority", draft.priority)
    putBoolean("$prefix.private", draft.isHidden)
    putBoolean("$prefix.hidden", draft.isHiddenFromStatusLists)
    putBoolean("$prefix.notes_present", draft.notes != null)
    putString("$prefix.notes", draft.notes)
    putBoolean("$prefix.custom_present", draft.customLists != null)
    putStringArrayList("$prefix.custom", draft.customLists?.let(::ArrayList))
    putBoolean("$prefix.advanced_present", draft.advancedScores != null)
    putStringArrayList("$prefix.advanced_keys", draft.advancedScores?.keys?.let(::ArrayList))
    putFloatArray("$prefix.advanced_values", draft.advancedScores?.values?.toFloatArray())
    putFuzzyDate("$prefix.started", draft.startedAt)
    putFuzzyDate("$prefix.completed", draft.completedAt)
}

private fun Bundle.getManageDraft(prefix: String): MediaListDraft {
    val customLists = if (getBoolean("$prefix.custom_present")) {
        getStringArrayList("$prefix.custom").orEmpty().toList()
    } else {
        null
    }
    val advancedScores = if (getBoolean("$prefix.advanced_present")) {
        val keys = getStringArrayList("$prefix.advanced_keys").orEmpty()
        val values = getFloatArray("$prefix.advanced_values") ?: floatArrayOf()
        keys.take(values.size).mapIndexed { index, key -> key to values[index] }.toMap()
    } else {
        null
    }
    return MediaListDraft(
        status = getString("$prefix.status"),
        score = getFloat("$prefix.score"),
        scoreRaw = getInt("$prefix.score_raw").takeIf { getBoolean("$prefix.score_raw_present") },
        progress = getInt("$prefix.progress"),
        progressVolumes = getInt("$prefix.volumes"),
        repeat = getInt("$prefix.repeat"),
        priority = getInt("$prefix.priority"),
        isHidden = getBoolean("$prefix.private"),
        isHiddenFromStatusLists = getBoolean("$prefix.hidden"),
        notes = getString("$prefix.notes").takeIf { getBoolean("$prefix.notes_present") },
        advancedScores = advancedScores,
        customLists = customLists,
        startedAt = getFuzzyDate("$prefix.started"),
        completedAt = getFuzzyDate("$prefix.completed"),
    )
}

private fun Bundle.putFuzzyDate(prefix: String, date: FuzzyDate?) {
    putBoolean("$prefix.present", date != null)
    putInt("$prefix.year", date?.year ?: 0)
    putInt("$prefix.month", date?.month ?: 0)
    putInt("$prefix.day", date?.day ?: 0)
}

private fun Bundle.getFuzzyDate(prefix: String): FuzzyDate? = if (getBoolean("$prefix.present")) {
    FuzzyDate(
        day = getInt("$prefix.day"),
        month = getInt("$prefix.month"),
        year = getInt("$prefix.year"),
    )
} else {
    null
}

private fun Bundle.putTextFieldValue(prefix: String, value: TextFieldValue) {
    putString("$prefix.text", value.text)
    putInt("$prefix.selection_start", value.selection.start)
    putInt("$prefix.selection_end", value.selection.end)
}

private fun Bundle.getTextFieldValue(prefix: String): TextFieldValue {
    val text = getString("$prefix.text").orEmpty()
    val start = getInt("$prefix.selection_start").coerceIn(0, text.length)
    val end = getInt("$prefix.selection_end").coerceIn(0, text.length)
    return TextFieldValue(text, TextRange(start, end))
}

private fun FuzzyDate.isValidDate(): Boolean = year > 0 || month > 0 || day > 0
