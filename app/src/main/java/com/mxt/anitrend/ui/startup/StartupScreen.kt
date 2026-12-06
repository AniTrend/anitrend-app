package com.mxt.anitrend.ui.startup

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.designsystem.AniTrendLayout
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.designsystem.ExperiencePreviews
import com.mxt.anitrend.ui.state.LoadingState

@Composable
internal fun StartupScreen(theme: String, migrationFailed: Boolean, onFailureAcknowledged: () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(AniTrendLayout.sectionSpacing),
            verticalArrangement = Arrangement.spacedBy(AniTrendLayout.sectionSpacing, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.displaySmall, modifier = Modifier.semantics { heading() })
            Text(stringResource(R.string.app_provider), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!migrationFailed) {
                LoadingState {
                    Box(Modifier.width(160.dp).height(4.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape))
                }
            }
            Image(
                painter = painterResource(if (theme == "dark" || theme == "black") R.drawable.powered_by_giphy_light else R.drawable.powered_by_giphy_dark),
                contentDescription = null,
                modifier = Modifier.height(32.dp),
                contentScale = ContentScale.Fit,
            )
        }
    }
    if (migrationFailed) {
        AlertDialog(
            onDismissRequest = onFailureAcknowledged,
            title = { Text(stringResource(R.string.title_migration_failed)) },
            text = { Text(stringResource(R.string.text_migration_failed)) },
            confirmButton = { TextButton(onClick = onFailureAcknowledged) { Text(stringResource(R.string.Ok)) } },
        )
    }
}

@ExperiencePreviews
@Composable
private fun StartupLightPreview() = StartupSample("light", false)

@Preview(name = "Startup dark failure", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun StartupFailurePreview() = StartupSample("dark", true)

@Preview(name = "Startup AMOLED", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun StartupBlackPreview() = StartupSample("black", false)

@Composable
private fun StartupSample(theme: String, failure: Boolean) {
    AniTrendTheme(theme = theme) { StartupScreen(theme, failure, {}) }
}
