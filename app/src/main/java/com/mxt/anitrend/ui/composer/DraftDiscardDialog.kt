package com.mxt.anitrend.ui.composer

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
) {
    val keepEditingFocus = remember { FocusRequester() }

    AlertDialog(
        onDismissRequest = onKeepEditing,
        title = { Text(stringResource(R.string.title_composer_discard)) },
        text = { Text(stringResource(R.string.message_composer_discard)) },
        confirmButton = {
            TextButton(
                onClick = onDiscard,
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                Text(stringResource(R.string.action_composer_discard))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onKeepEditing,
                modifier = Modifier
                    .focusRequester(keepEditingFocus)
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Text(stringResource(R.string.action_composer_keep_editing))
            }
            LaunchedEffect(keepEditingFocus) {
                keepEditingFocus.requestFocus()
            }
        },
    )
}
