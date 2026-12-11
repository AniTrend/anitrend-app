package com.mxt.anitrend.view.sheet

import android.app.Dialog
import android.content.DialogInterface
import android.os.Bundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.util.Settings
import org.koin.android.ext.android.inject

/**
 * Compose selection sheet for Discover and media-list filters.
 *
 * The sheet owns only draft selection state. Hosts listen for [RESULT_KEY] on the sheet's
 * FragmentManager and apply [MediaFilterSheetResult] only after APPLY or RESET. Dismissal emits
 * CANCEL, so a host never has to inspect views to tell a committed change from a canceled one.
 * [selectedIndices] uses the same positions as the supplied [options], preserving existing
 * single-choice and checklist mapping behavior.
 */
class BottomSheetMediaFilter : BottomSheetDialogFragment() {

    private val settings: Settings by inject()
    private lateinit var options: ArrayList<String>
    private lateinit var requestId: String
    private var titleResource: Int = 0
    private var composeViewId: Int? = null
    private var isMultiSelect: Boolean = false
    private var draft by mutableStateOf(MediaFilterSheetDraft())
    private var draftInitialized = false
    private var resultSent = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.let {
            draft = MediaFilterSheetDraft(
                selectedIndices = it.getIntArray(STATE_SELECTED_INDICES)?.toList().orEmpty(),
                resetRequested = it.getBoolean(STATE_RESET_REQUESTED),
            )
            draftInitialized = true
            resultSent = it.getBoolean(STATE_RESULT_SENT)
            composeViewId = it.getInt(STATE_COMPOSE_VIEW_ID).takeIf { id -> id > 0 }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putIntArray(STATE_SELECTED_INDICES, draft.selectedIndices.toIntArray())
        outState.putBoolean(STATE_RESET_REQUESTED, draft.resetRequested)
        outState.putBoolean(STATE_RESULT_SENT, resultSent)
        composeViewId?.let { outState.putInt(STATE_COMPOSE_VIEW_ID, it) }
        super.onSaveInstanceState(outState)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        initializeArguments()
        val dialog = BottomSheetDialog(requireContext(), theme)
        val content = ComposeView(requireContext()).apply {
            id = composeViewId ?: android.view.View.generateViewId().also { composeViewId = it }
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                    FilterSheetContent(
                        titleResource = titleResource,
                        options = options,
                        isMultiSelect = isMultiSelect,
                        draft = draft,
                        onDraftChange = { draft = it },
                        onReset = { draft = draft.reset() },
                        onCancel = ::dismiss,
                        onApply = ::applyDraft,
                    )
                }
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

    private fun initializeArguments() {
        val arguments = requireArguments()
        options = ArrayList(arguments.getStringArrayList(ARG_OPTIONS).orEmpty())
        requestId = arguments.getString(ARG_REQUEST_ID).orEmpty()
        titleResource = arguments.getInt(ARG_TITLE)
        isMultiSelect = arguments.getBoolean(ARG_MULTI_SELECT)
        if (!draftInitialized) {
            draft = if (isMultiSelect) {
                MediaFilterSheetDraft(
                    selectedIndices = arguments.getIntArray(ARG_SELECTED_INDICES)?.toList().orEmpty(),
                )
            } else {
                MediaFilterSheetDraft(
                    selectedIndices = arguments.getInt(ARG_SELECTED_INDEX)
                        .takeIf { it >= 0 }
                        ?.let(::listOf)
                        .orEmpty(),
                )
            }
            draftInitialized = true
        }
        draft = draft.copy(selectedIndices = draft.selectedIndices.filter { it in options.indices }.distinct().sorted())
    }

    private fun applyDraft() {
        val indices = if (draft.resetRequested) {
            intArrayOf()
        } else {
            draft.selectedIndices.filter { it in options.indices }.toIntArray()
        }
        sendResult(
            MediaFilterSheetResult(
                requestId = requestId,
                action = draft.action(),
                selectedIndices = indices,
                selectedValues = ArrayList(indices.map(options::get)),
            ),
        )
        dismiss()
    }

    override fun onDismiss(dialog: DialogInterface) {
        if (!resultSent) sendResult(MediaFilterSheetResult(requestId, MediaFilterSheetResult.ACTION_CANCEL))
        super.onDismiss(dialog)
    }

    private fun sendResult(result: MediaFilterSheetResult) {
        if (resultSent) return
        resultSent = true
        parentFragmentManager.setFragmentResult(
            RESULT_KEY,
            Bundle().apply { putParcelable(RESULT_BUNDLE_KEY, result) },
        )
    }

    /**
     * FragmentManager result channel and sheet factory contract.
     *
     * Hosts register a result listener on [RESULT_KEY] and receive a
     * [MediaFilterSheetResult] parcel under [RESULT_BUNDLE_KEY]. [newInstance]
     * keeps the caller's option labels and selection indices and pairs the
     * emitted result with the opaque [requestId] invocation token.
     */
    companion object {
        const val RESULT_KEY = "media_filter_sheet_result"
        const val RESULT_BUNDLE_KEY = "media_filter_sheet_result_value"

        private const val ARG_TITLE = "arg_title"
        private const val ARG_REQUEST_ID = "arg_request_id"
        private const val ARG_OPTIONS = "arg_options"
        private const val ARG_SELECTED_INDICES = "arg_selected_indices"
        private const val ARG_SELECTED_INDEX = "arg_selected_index"
        private const val ARG_MULTI_SELECT = "arg_multi_select"
        private const val STATE_SELECTED_INDICES = "state_selected_indices"
        private const val STATE_RESET_REQUESTED = "state_reset_requested"
        private const val STATE_RESULT_SENT = "state_result_sent"
        private const val STATE_COMPOSE_VIEW_ID = "state_filter_compose_view_id"

        /**
         * Creates a sheet while keeping the caller's existing option labels and selection indices.
         * [requestId] lets a host associate the result with the exact invocation it opened.
         */
        fun newInstance(
            title: Int,
            options: List<String>,
            selectedIndices: Collection<Int> = emptyList(),
            multiSelect: Boolean,
            requestId: String = DEFAULT_REQUEST_ID,
        ): BottomSheetMediaFilter = BottomSheetMediaFilter().apply {
            arguments = Bundle().apply {
                putInt(ARG_TITLE, title)
                putString(ARG_REQUEST_ID, requestId)
                putStringArrayList(ARG_OPTIONS, ArrayList(options))
                putBoolean(ARG_MULTI_SELECT, multiSelect)
                if (multiSelect) {
                    putIntArray(ARG_SELECTED_INDICES, selectedIndices.toIntArray())
                } else {
                    putInt(ARG_SELECTED_INDEX, selectedIndices.firstOrNull() ?: -1)
                }
            }
        }

        private const val DEFAULT_REQUEST_ID = ""
    }
}

@OptIn(ExperimentalLayoutApi::class)
@androidx.compose.runtime.Composable
private fun FilterSheetContent(
    titleResource: Int,
    options: List<String>,
    isMultiSelect: Boolean,
    draft: MediaFilterSheetDraft,
    onDraftChange: (MediaFilterSheetDraft) -> Unit,
    onReset: () -> Unit,
    onCancel: () -> Unit,
    onApply: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(titleResource),
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 480.dp)
                    .nestedScroll(rememberNestedScrollInteropConnection()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                itemsIndexed(options, key = { index, _ -> index }) { index, label ->
                    val selected = index in draft.selectedIndices
                    if (isMultiSelect) {
                        FilterChip(
                            selected = selected,
                            onClick = {
                                val indices = if (selected) {
                                    draft.selectedIndices - index
                                } else {
                                    draft.selectedIndices + index
                                }
                                onDraftChange(draft.select(indices))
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
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = selected,
                                    onClick = { onDraftChange(draft.select(listOf(index))) },
                                    role = Role.RadioButton,
                                )
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = null,
                            )
                            Text(
                                text = label,
                                modifier = Modifier.padding(start = 12.dp),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    onClick = onReset,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.Reset))
                }
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.Cancel))
                }
                Button(
                    onClick = onApply,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.Apply))
                }
            }
        }
    }
}
