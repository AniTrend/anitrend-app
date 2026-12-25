package com.mxt.anitrend.ui.settings

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.designsystem.AniTrendLayout
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.view.fragment.settings.SettingsCategoryRegistry
import com.mxt.anitrend.view.fragment.settings.SettingsRow
import com.mxt.anitrend.view.fragment.settings.SettingsSection

/** Renders an immutable preference-section snapshot; storage and effects stay with its Fragment owner. */
@Composable
internal fun SettingsPreferenceCategoryScreen(
    section: SettingsSection,
    @DrawableRes iconRes: Int,
    choiceValues: Map<Int, String>,
    toggleValues: Map<Int, Boolean>,
    onChoiceSelected: (SettingsRow.Choice, String) -> Unit,
    onToggleChanged: (SettingsRow.Toggle, Boolean) -> Unit,
    notificationPermissionGranted: Boolean? = null,
    canRequestNotificationPermission: Boolean = false,
    onRequestNotificationPermission: () -> Unit = {},
    onOpenNotificationSettings: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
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
            val visibleRows = section.rows.filter { it.visible }
            SettingsSectionCard(
                title = stringResource(section.titleRes),
                summary = stringResource(section.summaryRes),
                iconRes = iconRes,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (section.id == SettingsCategoryRegistry.NOTIFICATIONS && notificationPermissionGranted != null) {
                    NotificationPermissionSettingsRow(
                        permissionGranted = notificationPermissionGranted,
                        canRequestPermission = canRequestNotificationPermission,
                        onRequestPermission = onRequestNotificationPermission,
                        onOpenSettings = onOpenNotificationSettings,
                    )
                    SettingsDivider()
                }
                visibleRows.forEachIndexed { index, row ->
                    key(row.keyForCompose()) {
                        when (row) {
                            is SettingsRow.Choice -> {
                                val title = stringResource(row.titleRes)
                                val labels = stringArrayResource(row.entriesRes).toList()
                                val values = stringArrayResource(row.valuesRes).toList()
                                val currentValue = choiceValues[row.keyRes] ?: row.defaultValue
                                val selectedIndex = values.indexOf(currentValue).coerceAtLeast(0)
                                val currentLabel = labels.getOrNull(selectedIndex).orEmpty()

                                SettingsSingleChoiceRow(
                                    title = title,
                                    summary = row.summaryRes?.let { stringResource(it) },
                                    value = currentLabel,
                                    options = labels,
                                    selectedIndex = selectedIndex,
                                    enabled = row.enabled,
                                    contentDescription = stringResource(
                                        R.string.settings_choice_content_description,
                                        title,
                                        currentLabel,
                                    ),
                                    onSelected = { choiceIndex ->
                                        values.getOrNull(choiceIndex)?.let { selectedValue ->
                                            onChoiceSelected(row, selectedValue)
                                        }
                                    },
                                )
                            }

                            is SettingsRow.Toggle -> {
                                val title = stringResource(row.titleRes)
                                val checked = toggleValues[row.keyRes] ?: row.defaultValue
                                val accessibilityState = stringResource(
                                    if (checked) R.string.accessibility_switch_on else R.string.accessibility_switch_off,
                                )
                                SettingsToggleRow(
                                    title = title,
                                    summary = row.summaryRes(checked)?.let { stringResource(it) },
                                    checked = checked,
                                    enabled = row.enabled,
                                    contentDescription = stringResource(
                                        R.string.settings_toggle_content_description,
                                        title,
                                        accessibilityState,
                                    ),
                                    onCheckedChange = { newValue -> onToggleChanged(row, newValue) },
                                )
                            }
                        }
                    }
                    if (index < visibleRows.lastIndex) {
                        SettingsDivider()
                    }
                }
            }
        }
    }
}

private fun SettingsRow.keyForCompose(): Int = when (this) {
    is SettingsRow.Choice -> keyRes
    is SettingsRow.Toggle -> keyRes
}

@Composable
private fun NotificationPermissionSettingsRow(
    permissionGranted: Boolean,
    canRequestPermission: Boolean,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = AniTrendLayout.compactSpacing),
    ) {
        Text(
            text = stringResource(R.string.settings_notifications_device_permission),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = stringResource(
                if (permissionGranted) {
                    R.string.settings_notifications_permission_allowed
                } else {
                    R.string.settings_notifications_permission_blocked
                },
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.End,
        ) {
            if (!permissionGranted && canRequestPermission) {
                TextButton(
                    onClick = onRequestPermission,
                    modifier = Modifier.heightIn(min = AniTrendLayout.touchTarget),
                ) {
                    Text(stringResource(R.string.settings_notifications_action_enable))
                }
            }
            TextButton(
                onClick = onOpenSettings,
                modifier = Modifier.heightIn(min = AniTrendLayout.touchTarget),
            ) {
                Text(stringResource(R.string.settings_notifications_action_settings))
            }
        }
    }
}

@Preview(name = "Appearance settings", showBackground = true)
@Composable
private fun SettingsPreferenceCategoryScreenPreview() {
    val section = SettingsCategoryRegistry.sectionFor(
        categoryId = SettingsCategoryRegistry.APPEARANCE,
        isFirebaseVisible = false,
        isUpdateChannelVisible = false,
    ) ?: return
    AniTrendTheme {
        SettingsPreferenceCategoryScreen(
            section = section,
            iconRes = R.drawable.ic_format_color_fill_grey_600_24dp,
            choiceValues = mapOf(
                R.string.pref_key_app_theme to "light",
                R.string.pref_key_selected_language to "en",
                R.string.pref_key_list_view_style to "0",
            ),
            toggleValues = emptyMap(),
            onChoiceSelected = { _, _ -> },
            onToggleChanged = { _, _ -> },
        )
    }
}

@Preview(name = "Notifications permission denied", showBackground = true)
@Composable
private fun NotificationsPermissionPreview() {
    val section = SettingsCategoryRegistry.sectionFor(
        categoryId = SettingsCategoryRegistry.NOTIFICATIONS,
        isFirebaseVisible = false,
        isUpdateChannelVisible = false,
    ) ?: return
    AniTrendTheme {
        SettingsPreferenceCategoryScreen(
            section = section,
            iconRes = R.drawable.ic_notifications_active_grey_600_24dp,
            choiceValues = emptyMap(),
            toggleValues = mapOf(
                R.string.pref_key_new_message_notifications to true,
                R.string.pref_key_clear_notification_on_dismiss to false,
            ),
            notificationPermissionGranted = false,
            canRequestNotificationPermission = true,
            onRequestNotificationPermission = {},
            onOpenNotificationSettings = {},
            onChoiceSelected = { _, _ -> },
            onToggleChanged = { _, _ -> },
        )
    }
}
