package com.mxt.anitrend.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.designsystem.AniTrendLayout
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.designsystem.ExperiencePreviews
import com.mxt.anitrend.ui.markdown.MarkdownText
import com.mxt.anitrend.ui.markdown.createPreviewMarkwon
import io.noties.markwon.Markwon

@Composable
internal fun LoginScreen(
    busy: Boolean,
    errorMessage: String?,
    markwon: Markwon,
    onSignIn: () -> Unit,
    onCancel: () -> Unit,
) {
    val currentCancel by rememberUpdatedState(onCancel)
    val busyDescription = stringResource(R.string.busy_please_wait)
    Box(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f))
            .pointerInput(busy) { detectTapGestures { if (!busy) currentCancel() } }
            .padding(AniTrendLayout.screenInset),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.widthIn(max = AniTrendLayout.proseMaxWidth).fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.padding(AniTrendLayout.sectionSpacing), verticalArrangement = Arrangement.spacedBy(AniTrendLayout.relatedSpacing)) {
                Column(
                    modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(AniTrendLayout.relatedSpacing),
                ) {
                    Text(stringResource(R.string.anitrend_sign_in), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
                    Text(stringResource(R.string.anitrend_sign_in_browser), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    errorMessage?.takeIf(String::isNotBlank)?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                    MarkdownText(markdown = stringResource(R.string.create_new_account), markwon = markwon, modifier = Modifier.fillMaxWidth())
                }
                Button(
                    onClick = onSignIn,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().semantics { if (busy) stateDescription = busyDescription },
                ) {
                    if (busy) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(AniTrendLayout.compactSpacing))
                    }
                    Text(stringResource(R.string.sign_into_anilist))
                }
                TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.Cancel)) }
            }
        }
    }
}

@ExperiencePreviews
@Composable
private fun LoginLightPreview() = LoginSample("light", false)

@Preview(name = "Login dark failure", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun LoginDarkPreview() = LoginSample("dark", true)

@Preview(name = "Login AMOLED", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun LoginBlackPreview() = LoginSample("black", false)

@Composable
private fun LoginSample(theme: String, error: Boolean) {
    val context = LocalContext.current
    val markwon = remember(context) { createPreviewMarkwon(context) }
    AniTrendTheme(theme = theme) {
        LoginScreen(false, if (error) stringResource(R.string.text_error_auth_login) else null, markwon, {}, {})
    }
}
