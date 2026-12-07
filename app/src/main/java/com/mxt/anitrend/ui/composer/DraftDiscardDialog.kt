package com.mxt.anitrend.ui.composer

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.R

@Composable
internal fun DraftDiscardDialog(
    onKeepEditing: () -> Unit,
    onDiscard: () -> Unit,
    @StringRes titleRes: Int = R.string.title_composer_discard,
    @StringRes messageRes: Int = R.string.message_composer_discard,
    @StringRes keepEditingRes: Int = R.string.action_composer_keep_editing,
    @StringRes discardRes: Int = R.string.action_composer_discard,
) {
    val keepEditingFocus = remember { FocusRequester() }

    AlertDialog(
        onDismissRequest = onKeepEditing,
        title = { Text(stringResource(titleRes)) },
        text = { Text(stringResource(messageRes)) },
        confirmButton = {
            TextButton(
                onClick = onDiscard,
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                Text(stringResource(discardRes))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onKeepEditing,
                modifier = Modifier
                    .focusRequester(keepEditingFocus)
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Text(stringResource(keepEditingRes))
            }
            LaunchedEffect(keepEditingFocus) {
                keepEditingFocus.requestFocus()
            }
        },
    )
}
