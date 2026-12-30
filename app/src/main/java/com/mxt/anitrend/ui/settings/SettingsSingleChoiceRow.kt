package com.mxt.anitrend.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.designsystem.AniTrendTheme

/** A settings value row whose constrained choices and confirmation are Compose-owned. */
@Composable
internal fun SettingsSingleChoiceRow(
    title: String,
    summary: String?,
    value: String,
    options: List<String>,
    selectedIndex: Int,
    enabled: Boolean,
    contentDescription: String,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isDialogVisible by remember { mutableStateOf(false) }

    LaunchedEffect(enabled) {
        if (!enabled) isDialogVisible = false
    }

    SettingsValueRow(
        title = title,
        summary = summary,
        value = value,
        enabled = enabled,
        contentDescription = contentDescription,
        showChevron = enabled && options.isNotEmpty(),
        onClick = if (enabled && options.isNotEmpty()) ({ isDialogVisible = true }) else null,
        modifier = modifier,
    )

    if (isDialogVisible && enabled) {
        AlertDialog(
            onDismissRequest = { isDialogVisible = false },
            title = { Text(text = title) },
            text = {
                Column(
                    modifier =
                    Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    options.forEachIndexed { index, option ->
                        Row(
                            modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .selectable(
                                    selected = index == selectedIndex,
                                    role = Role.RadioButton,
                                    onClick = {
                                        onSelected(index)
                                        isDialogVisible = false
                                    },
                                )
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = index == selectedIndex,
                                onClick = null,
                            )
                            Spacer(modifier = Modifier.width(16.dp))
                            Text(
                                text = option,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { isDialogVisible = false }) {
                    Text(text = stringResource(R.string.Cancel))
                }
            },
        )
    }
}

@Preview(name = "Settings constrained choice", showBackground = true)
@Composable
private fun SettingsSingleChoiceRowPreview() {
    AniTrendTheme {
        Surface {
            SettingsSingleChoiceRow(
                title = "Application theme",
                summary = null,
                value = "Light",
                options = listOf("Light", "Dark", "AMOLED"),
                selectedIndex = 0,
                enabled = true,
                contentDescription = "Application theme, Light",
                onSelected = {},
            )
        }
    }
}
