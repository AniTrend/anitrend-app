package com.mxt.anitrend.ui.changelog

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.markdown.MarkdownText
import com.mxt.anitrend.ui.markdown.createPreviewMarkwon
import io.noties.markwon.Markwon
/** Renders the Changelog destination while the Fragment owns asset loading and Navigation 2. */
@Composable
internal fun ChangelogScreen(
    versionName: String,
    markdown: String?,
    markwon: Markwon,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(dimensionResource(R.dimen.spacing_sm)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_emoji_announce),
                contentDescription = null,
                modifier = Modifier.size(dimensionResource(R.dimen.spacing_xl)),
                colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary),
            )
            Text(
                text = stringResource(R.string.text_what_is_new),
                modifier =
                Modifier
                    .padding(top = dimensionResource(R.dimen.spacing_xs))
                    .semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = versionName,
                modifier = Modifier.padding(top = dimensionResource(R.dimen.md_margin)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_xs)))
            markdown?.let { content ->
                MarkdownText(
                    markdown = content,
                    markwon = markwon,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_sm)))
            FilledTonalButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.Dismiss))
            }
        }
    }
}

@Preview(name = "Changelog light", showBackground = true)
@Composable
private fun ChangelogLightPreview() {
    val context = LocalContext.current
    val markwon = remember(context) { createPreviewMarkwon(context) }
    AniTrendTheme {
        ChangelogScreen(
            versionName = "v1.13.1",
            markdown = "AniTrend v2.0 Coming Soon\n\n## What's Changed\n\nAccessibility and **update fixes**.",
            markwon = markwon,
            onDismiss = {},
        )
    }
}

@Preview(
    name = "Changelog dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun ChangelogDarkPreview() {
    val context = LocalContext.current
    val markwon = remember(context) { createPreviewMarkwon(context) }
    AniTrendTheme {
        ChangelogScreen(
            versionName = "v1.13.1",
            markdown = "AniTrend v2.0 Coming Soon\n\n## What's Changed\n\nAccessibility and **update fixes**.",
            markwon = markwon,
            onDismiss = {},
        )
    }
}
