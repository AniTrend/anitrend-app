package com.mxt.anitrend.ui.state

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.designsystem.ExperiencePreviews

@ExperiencePreviews
@Composable
private fun ScreenStatesLightPreview() = ScreenStateSamples("light")

@Preview(name = "Screen states dark", showBackground = true, widthDp = 360)
@Composable
private fun ScreenStatesDarkPreview() = ScreenStateSamples("dark")

@Preview(name = "Screen states AMOLED", showBackground = true, widthDp = 360)
@Composable
private fun ScreenStatesBlackPreview() = ScreenStateSamples("black")

@Composable
private fun ScreenStateSamples(theme: String) {
    AniTrendTheme(theme = theme) {
        Surface {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                LoadingState()
                EmptyState(
                    title = stringResource(R.string.layout_empty_response),
                    actionLabel = stringResource(R.string.try_again),
                    onAction = {},
                )
                ErrorState(message = stringResource(R.string.text_error_request), onRetry = {})
            }
        }
    }
}
