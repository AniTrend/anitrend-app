package com.mxt.anitrend.ui.paging

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.util.KeyUtil

private const val LOAD_STATE_FOOTER_PROGRESS_TEST_TAG = "load-state-footer-progress"

@Composable
internal fun LoadStateFooter(
    state: LoadStateFooterUiState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = dimensionResource(R.dimen.spacing_small)),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            state.showLoading -> {
                CircularProgressIndicator(
                    modifier =
                    Modifier
                        .padding(end = dimensionResource(R.dimen.md_margin))
                        .size(16.dp)
                        .testTag(LOAD_STATE_FOOTER_PROGRESS_TEST_TAG),
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 2.dp,
                )
                Text(
                    text = stringResource(R.string.Loading),
                    modifier = Modifier.padding(start = dimensionResource(R.dimen.md_margin)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            state.showRetry -> {
                TextButton(onClick = onRetry) {
                    Text(stringResource(R.string.button_try_again))
                }
            }
        }
    }
}

@Preview(name = "Paging footer loading", showBackground = true)
@Composable
private fun LoadStateFooterLoadingPreview() {
    AniTrendTheme {
        Surface {
            LoadStateFooter(
                state = LoadStateFooterUiState(showLoading = true, showRetry = false),
                onRetry = {},
            )
        }
    }
}

@Preview(
    name = "Paging footer retry dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun LoadStateFooterRetryPreview() {
    AniTrendTheme(theme = KeyUtil.THEME_DARK) {
        Surface {
            LoadStateFooter(
                state = LoadStateFooterUiState(showLoading = false, showRetry = true),
                onRetry = {},
            )
        }
    }
}

/**
 * Pure projection of a paging [LoadState] onto the footer's visible surfaces.
 * Kept framework-free so the Loading/Error/NotLoading mapping stays unit-testable.
 */
internal data class LoadStateFooterUiState(
    val showLoading: Boolean,
    val showRetry: Boolean,
) {
    companion object {
        /** Maps a Paging state to the footer surfaces that should be visible. */
        fun from(loadState: LoadState): LoadStateFooterUiState = LoadStateFooterUiState(
            showLoading = loadState is LoadState.Loading,
            showRetry = loadState is LoadState.Error,
        )
    }
}
