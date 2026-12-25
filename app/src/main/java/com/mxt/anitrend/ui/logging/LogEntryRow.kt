package com.mxt.anitrend.ui.logging

import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import com.mxt.anitrend.R
import com.mxt.anitrend.model.entity.log.LogEntry
import com.mxt.anitrend.ui.designsystem.AniTrendTheme

@Composable
internal fun LogEntryRow(
    level: LogEntry.Level,
    message: String,
    selectionState: SelectionState,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val levelColor = when (level) {
        LogEntry.Level.ERROR -> colors.error
        LogEntry.Level.WARNING -> colors.tertiary
        LogEntry.Level.INFO -> colors.primary
        LogEntry.Level.DEBUG -> colors.secondary
        LogEntry.Level.VERBOSE -> colors.onSurfaceVariant
    }
    val messageColor = colors.onSurface
    val messageStyle = MaterialTheme.typography.bodyMedium

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = dimensionResource(R.dimen.md_margin)),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = level.name,
            modifier =
            Modifier
                .alignByBaseline()
                .padding(end = dimensionResource(R.dimen.lg_margin)),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = levelColor,
        )
        SelectionContainer(
            state = selectionState,
            modifier = Modifier.weight(1f).alignByBaseline(),
        ) {
            Text(
                text = message,
                style = messageStyle,
                color = messageColor,
            )
        }
    }
}

@Preview(name = "Log entry levels", showBackground = true)
@Composable
private fun LogEntryRowPreview() {
    AniTrendTheme {
        Column {
            LogEntry.Level.entries.forEach { level ->
                key(level) {
                    LogEntryRow(
                        level = level,
                        message = "${level.name} log line",
                        selectionState = rememberSelectionState(),
                    )
                }
            }
        }
    }
}
