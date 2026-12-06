package com.mxt.anitrend.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.designsystem.AniTrendLayout
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.viewmodel.AccountSettingsUiState

internal data class AccountSettingsChoiceOptions(
    val profileColorLabels: List<String>,
    val profileColorValues: List<String>,
    val scoreFormatLabels: List<String>,
    val scoreFormatValues: List<String>,
    val titleLanguageLabels: List<String>,
    val titleLanguageValues: List<String>,
    val rowOrderLabels: List<String>,
    val rowOrderValues: List<String>,
    val rowOrderFallbackLabel: String,
)

@Composable
internal fun AccountSettingsScreen(
    state: AccountSettingsUiState,
    adultContentAllowed: Boolean,
    choices: AccountSettingsChoiceOptions,
    saveSuccessVersion: Int,
    showDiscardConfirmation: Boolean,
    onAboutChange: (String) -> Unit,
    onProfileColorSelected: (String) -> Unit,
    onScoreFormatSelected: (String) -> Unit,
    onTitleLanguageSelected: (String) -> Unit,
    onRowOrderSelected: (String) -> Unit,
    onAiringNotificationsChanged: (Boolean) -> Unit,
    onAdultContentChanged: (Boolean) -> Unit,
    onSave: () -> Unit,
    onRetry: () -> Unit,
    onRequestClose: () -> Unit,
    onDismissDiscard: () -> Unit,
    onDiscardAndClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var lastHandledSaveSuccessVersion by remember {
        mutableIntStateOf(saveSuccessVersion)
    }
    val savedMessage = stringResource(R.string.text_changes_saved)

    LaunchedEffect(saveSuccessVersion) {
        if (lastHandledSaveSuccessVersion != saveSuccessVersion) {
            snackbarHostState.showSnackbar(savedMessage)
            lastHandledSaveSuccessVersion = saveSuccessVersion
        }
    }

    val isBusy = state.isLoading || state.isSaving
    val isEditable = !isBusy

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) { contentPadding ->
        Column(
            modifier =
            Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .imePadding()
                .background(MaterialTheme.colorScheme.surfaceContainerLowest),
        ) {
            Box(
                modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                LazyColumn(
                    modifier =
                    Modifier
                        .widthIn(max = AniTrendLayout.contentMaxWidth)
                        .fillMaxSize()
                        .align(Alignment.TopCenter),
                    contentPadding = PaddingValues(
                        horizontal = AniTrendLayout.screenInset,
                        vertical = AniTrendLayout.screenInset,
                    ),
                    verticalArrangement = Arrangement.spacedBy(AniTrendLayout.sectionSpacing),
                    userScrollEnabled = !isBusy,
                ) {
                    item(key = "account-profile") {
                        AccountSettingsSection(title = stringResource(R.string.account_section_profile)) {
                            OutlinedTextField(
                                value = state.about,
                                onValueChange = onAboutChange,
                                modifier = Modifier.fillMaxWidth(),
                                enabled = isEditable,
                                label = { Text(text = stringResource(R.string.account_title_about)) },
                                supportingText = { Text(text = stringResource(R.string.account_helper_about)) },
                                minLines = 3,
                                maxLines = 5,
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences,
                                    keyboardType = KeyboardType.Text,
                                ),
                            )
                            Spacer(modifier = Modifier.height(AniTrendLayout.relatedSpacing))
                            SettingsDivider()
                            AccountChoiceRow(
                                titleRes = R.string.account_title_profile_color,
                                summaryRes = R.string.account_summary_profile_color,
                                labels = choices.profileColorLabels,
                                values = choices.profileColorValues,
                                value = state.profileColor,
                                enabled = isEditable,
                                onSelected = onProfileColorSelected,
                            )
                        }
                    }
                    item(key = "account-list-content") {
                        AccountSettingsSection(title = stringResource(R.string.account_section_lists_content)) {
                            AccountChoiceRow(
                                titleRes = R.string.pref_title_score_format,
                                labels = choices.scoreFormatLabels,
                                values = choices.scoreFormatValues,
                                value = state.scoreFormat,
                                enabled = isEditable,
                                onSelected = onScoreFormatSelected,
                            )
                            SettingsDivider()
                            AccountChoiceRow(
                                titleRes = R.string.pref_title_title_language,
                                labels = choices.titleLanguageLabels,
                                values = choices.titleLanguageValues,
                                value = state.titleLanguage,
                                enabled = isEditable,
                                onSelected = onTitleLanguageSelected,
                            )
                            SettingsDivider()
                            AccountChoiceRow(
                                titleRes = R.string.account_title_row_order,
                                summaryRes = R.string.account_summary_row_order,
                                labels = choices.rowOrderLabels,
                                values = choices.rowOrderValues,
                                value = state.rowOrder,
                                fallbackLabel = choices.rowOrderFallbackLabel,
                                enabled = isEditable,
                                onSelected = onRowOrderSelected,
                            )
                            SettingsDivider()
                            AccountToggleRow(
                                titleRes = R.string.account_title_airing_notifications,
                                summaryRes = R.string.account_summary_airing_notifications,
                                checked = state.airingNotifications,
                                enabled = isEditable,
                                onCheckedChange = onAiringNotificationsChanged,
                            )
                            if (adultContentAllowed) {
                                SettingsDivider()
                                AccountToggleRow(
                                    titleRes = R.string.account_title_display_adult_content,
                                    summaryRes = R.string.account_summary_display_adult_content,
                                    checked = state.displayAdultContent,
                                    enabled = isEditable,
                                    onCheckedChange = onAdultContentChanged,
                                )
                            }
                        }
                    }
                }

                if (isBusy) {
                    val loadingDescription = stringResource(
                        if (state.isSaving) {
                            R.string.account_saving_content_description
                        } else {
                            R.string.account_loading_content_description
                        },
                    )
                    Box(
                        modifier =
                        Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                            .semantics {
                                contentDescription = loadingDescription
                                progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            CircularProgressIndicator()
                            Spacer(modifier = Modifier.height(AniTrendLayout.relatedSpacing))
                            Text(
                                text = stringResource(
                                    if (state.isSaving) R.string.account_saving else R.string.account_loading,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier =
                Modifier
                    .widthIn(max = AniTrendLayout.contentMaxWidth)
                    .fillMaxWidth()
                    .align(Alignment.CenterHorizontally),
            ) { snackbarData ->
                Snackbar(snackbarData = snackbarData)
            }

            state.errorMessage?.let { message ->
                AccountErrorBanner(
                    message = message,
                    enabled = !isBusy,
                    onRetry = onRetry,
                    modifier =
                    Modifier
                        .widthIn(max = AniTrendLayout.contentMaxWidth)
                        .fillMaxWidth()
                        .align(Alignment.CenterHorizontally),
                )
            }

            SettingsDivider(
                modifier =
                Modifier
                    .widthIn(max = AniTrendLayout.contentMaxWidth)
                    .align(Alignment.CenterHorizontally),
            )
            AccountActionBar(
                state = state,
                onSave = onSave,
                onRequestClose = onRequestClose,
                modifier =
                Modifier
                    .widthIn(max = AniTrendLayout.contentMaxWidth)
                    .fillMaxWidth()
                    .align(Alignment.CenterHorizontally),
            )
        }
    }

    if (showDiscardConfirmation) {
        AlertDialog(
            onDismissRequest = onDismissDiscard,
            title = { Text(text = stringResource(R.string.account_dialog_discard_title)) },
            text = { Text(text = stringResource(R.string.account_dialog_discard_message)) },
            confirmButton = {
                TextButton(onClick = onDiscardAndClose) {
                    Text(text = stringResource(R.string.account_action_discard))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissDiscard) {
                    Text(text = stringResource(R.string.account_action_keep_editing))
                }
            },
        )
    }
}

@Composable
private fun AccountSettingsSection(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    SettingsCardSurface(modifier = modifier) {
        Column(
            modifier =
            Modifier
                .fillMaxWidth()
                .padding(AniTrendLayout.screenInset),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(AniTrendLayout.relatedSpacing))
            content()
        }
    }
}

@Composable
private fun AccountChoiceRow(
    @StringRes titleRes: Int,
    @StringRes summaryRes: Int? = null,
    labels: List<String>,
    values: List<String>,
    value: String?,
    fallbackLabel: String? = null,
    enabled: Boolean,
    onSelected: (String) -> Unit,
) {
    val selectedIndex = values.indexOf(value)
    val displayValue = when {
        selectedIndex in labels.indices -> labels[selectedIndex]
        fallbackLabel != null -> fallbackLabel
        else -> labels.firstOrNull().orEmpty()
    }
    val dialogSelectedIndex = selectedIndex.coerceAtLeast(0)
    val title = stringResource(titleRes)

    SettingsSingleChoiceRow(
        title = title,
        summary = summaryRes?.let { stringResource(it) },
        value = displayValue,
        options = labels,
        selectedIndex = dialogSelectedIndex,
        enabled = enabled,
        contentDescription = stringResource(
            R.string.settings_choice_content_description,
            title,
            displayValue,
        ),
        onSelected = { index -> values.getOrNull(index)?.let(onSelected) },
    )
}

@Composable
private fun AccountToggleRow(
    @StringRes titleRes: Int,
    @StringRes summaryRes: Int,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val title = stringResource(titleRes)
    SettingsToggleRow(
        title = title,
        summary = stringResource(summaryRes),
        checked = checked,
        enabled = enabled,
        contentDescription = stringResource(
            R.string.settings_toggle_content_description,
            title,
            stringResource(if (checked) R.string.accessibility_switch_on else R.string.accessibility_switch_off),
        ),
        onCheckedChange = onCheckedChange,
    )
}

@Composable
internal fun GuestAniListSettingsScreen(
    displayAdultContent: Boolean,
    onAdultContentChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(R.string.pref_title_display_adult_content)
    val accessibilityState = stringResource(
        if (displayAdultContent) R.string.accessibility_switch_on else R.string.accessibility_switch_off,
    )
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest),
    ) {
        Column(
            modifier =
            Modifier
                .widthIn(max = AniTrendLayout.contentMaxWidth)
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .verticalScroll(rememberScrollState())
                .padding(
                    horizontal = AniTrendLayout.screenInset,
                    vertical = AniTrendLayout.screenInset,
                ),
        ) {
            SettingsSectionCard(
                title = stringResource(R.string.label_onboarding_anilist),
                summary = stringResource(R.string.account_guest_settings_summary),
                iconRes = R.drawable.ic_account_circle_grey_600_24dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                SettingsToggleRow(
                    title = title,
                    summary = stringResource(R.string.pref_summary_display_adult_content),
                    checked = displayAdultContent,
                    enabled = true,
                    contentDescription = stringResource(
                        R.string.settings_toggle_content_description,
                        title,
                        accessibilityState,
                    ),
                    onCheckedChange = onAdultContentChanged,
                )
            }
        }
    }
}

@Preview(name = "AniList guest settings", showBackground = true)
@Composable
private fun GuestAniListSettingsScreenPreview() {
    AniTrendTheme {
        GuestAniListSettingsScreen(
            displayAdultContent = true,
            onAdultContentChanged = {},
        )
    }
}

@Composable
private fun AccountErrorBanner(
    message: String,
    enabled: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fontScale = LocalDensity.current.fontScale
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.errorContainer,
    ) {
        BoxWithConstraints(modifier = Modifier.padding(AniTrendLayout.compactSpacing)) {
            val stackContent = maxWidth < 380.dp || fontScale >= 1.3f
            if (stackContent) {
                Column(verticalArrangement = Arrangement.spacedBy(AniTrendLayout.compactSpacing)) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    TextButton(
                        onClick = onRetry,
                        enabled = enabled,
                        modifier = Modifier.heightIn(min = AniTrendLayout.touchTarget),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Text(text = stringResource(R.string.account_action_retry))
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = message,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Spacer(modifier = Modifier.width(AniTrendLayout.compactSpacing))
                    TextButton(
                        onClick = onRetry,
                        enabled = enabled,
                        modifier = Modifier.heightIn(min = AniTrendLayout.touchTarget),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Text(text = stringResource(R.string.account_action_retry))
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountActionBar(
    state: AccountSettingsUiState,
    onSave: () -> Unit,
    onRequestClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fontScale = LocalDensity.current.fontScale
    val isCompact = fontScale >= 1.3f
    val saveLabel = stringResource(if (state.isSaving) R.string.account_saving else R.string.action_save)
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AniTrendLayout.screenInset),
        ) {
            val stackButtons = maxWidth < 420.dp || isCompact
            if (stackButtons) {
                Column(verticalArrangement = Arrangement.spacedBy(AniTrendLayout.compactSpacing)) {
                    TextButton(
                        onClick = onRequestClose,
                        enabled = !state.isSaving,
                        modifier = Modifier.fillMaxWidth().heightIn(min = AniTrendLayout.touchTarget),
                    ) {
                        Text(text = stringResource(R.string.Cancel))
                    }
                    Button(
                        onClick = onSave,
                        enabled = !state.isLoading && !state.isSaving && state.hasDirtyFields,
                        modifier = Modifier.fillMaxWidth().heightIn(min = AniTrendLayout.touchTarget),
                    ) {
                        Text(text = saveLabel)
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AniTrendLayout.compactSpacing),
                ) {
                    TextButton(
                        onClick = onRequestClose,
                        enabled = !state.isSaving,
                        modifier = Modifier.weight(1f).heightIn(min = AniTrendLayout.touchTarget),
                    ) {
                        Text(text = stringResource(R.string.Cancel))
                    }
                    Button(
                        onClick = onSave,
                        enabled = !state.isLoading && !state.isSaving && state.hasDirtyFields,
                        modifier = Modifier.weight(1f).heightIn(min = AniTrendLayout.touchTarget),
                    ) {
                        Text(text = saveLabel)
                    }
                }
            }
        }
    }
}

@Preview(name = "Account settings", showBackground = true)
@Composable
private fun AccountSettingsScreenPreview() {
    AniTrendTheme {
        AccountSettingsScreen(
            state = AccountSettingsUiState(
                about = "A profile bio displayed on AniList.",
                profileColor = "blue",
                scoreFormat = "POINT_10_DECIMAL",
                titleLanguage = "ROMAJI",
                rowOrder = "custom",
                airingNotifications = true,
                displayAdultContent = false,
                aboutDirty = true,
                isLoading = false,
                isSaving = false,
            ),
            adultContentAllowed = true,
            choices = AccountSettingsChoiceOptions(
                profileColorLabels = listOf("Blue", "Purple"),
                profileColorValues = listOf("blue", "purple"),
                scoreFormatLabels = listOf("10 point decimal", "100 point integer"),
                scoreFormatValues = listOf("POINT_10_DECIMAL", "POINT_100"),
                titleLanguageLabels = listOf("Romaji", "English"),
                titleLanguageValues = listOf("ROMAJI", "ENGLISH"),
                rowOrderLabels = listOf("Alphabetical", "Custom"),
                rowOrderValues = listOf("alphabetical", "custom"),
                rowOrderFallbackLabel = "Default",
            ),
            saveSuccessVersion = 0,
            showDiscardConfirmation = false,
            onAboutChange = {},
            onProfileColorSelected = {},
            onScoreFormatSelected = {},
            onTitleLanguageSelected = {},
            onRowOrderSelected = {},
            onAiringNotificationsChanged = {},
            onAdultContentChanged = {},
            onSave = {},
            onRetry = {},
            onRequestClose = {},
            onDismissDiscard = {},
            onDiscardAndClose = {},
        )
    }
}
