package com.mxt.anitrend.ui.state

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.designsystem.AniTrendLayout

/** Initial loading only. Features can supply static placeholders matching their own geometry. */
@Composable
internal fun LoadingState(
    modifier: Modifier = Modifier,
    placeholder: @Composable () -> Unit = { LoadingRows() },
) {
    val description = stringResource(R.string.label_screen_loading)
    Box(
        modifier = Modifier.widthIn(max = AniTrendLayout.contentMaxWidth)
            .then(modifier)
            .padding(AniTrendLayout.screenInset)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                liveRegion = LiveRegionMode.Polite
            },
    ) {
        placeholder()
    }
}

@Composable
private fun LoadingRows() {
    Column(verticalArrangement = Arrangement.spacedBy(AniTrendLayout.relatedSpacing)) {
        repeat(3) {
            Row(modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.size(width = 72.dp, height = 96.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.medium))
                Spacer(Modifier.width(AniTrendLayout.relatedSpacing))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AniTrendLayout.compactSpacing)) {
                    Box(Modifier.fillMaxWidth(0.75f).height(20.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.extraSmall))
                    Box(Modifier.fillMaxWidth(0.5f).height(16.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.extraSmall))
                }
            }
        }
    }
}

@Composable
internal fun EmptyState(
    title: String,
    message: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = Modifier.widthIn(max = AniTrendLayout.proseMaxWidth).then(modifier).padding(AniTrendLayout.screenInset),
        verticalArrangement = Arrangement.spacedBy(AniTrendLayout.relatedSpacing),
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        message?.takeIf(String::isNotBlank)?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (actionLabel != null && onAction != null) {
            Button(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
internal fun ErrorState(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = Modifier.widthIn(max = AniTrendLayout.proseMaxWidth).then(modifier).padding(AniTrendLayout.screenInset),
        verticalArrangement = Arrangement.spacedBy(AniTrendLayout.relatedSpacing),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        Button(onClick = onRetry) { Text(stringResource(R.string.try_again)) }
    }
}

@Composable
internal fun InlineRetrySnackbar(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Snackbar(
        modifier = modifier,
        actionOnNewLine = true,
        action = {
            TextButton(
                onClick = onRetry,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.inverseOnSurface),
            ) {
                Text(stringResource(R.string.try_again))
            }
        },
    ) {
        Text(message)
    }
}
