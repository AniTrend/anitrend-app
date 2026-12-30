package com.mxt.anitrend.ui.designsystem

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.settings.SettingsValueRow

/** Shared preview constraints for actual content fixtures, not application routes. */
@Preview(name = "Light", showBackground = true, widthDp = 360)
@Preview(name = "German", showBackground = true, widthDp = 360, locale = "de")
@Preview(name = "RTL", showBackground = true, widthDp = 360, locale = "ar")
@Preview(name = "Narrow", showBackground = true, widthDp = 280)
@Preview(name = "Large font", showBackground = true, widthDp = 360, fontScale = 2f)
internal annotation class ExperiencePreviews

@ExperiencePreviews
@Composable
private fun ThemeControlsLightPreview() = ThemeControlsPreview("light", "Light")

@Preview(name = "Dark", showBackground = true, widthDp = 360)
@Composable
private fun ThemeControlsDarkPreview() = ThemeControlsPreview("dark", "Dark")

@Preview(name = "AMOLED", showBackground = true, widthDp = 360)
@Composable
private fun ThemeControlsBlackPreview() = ThemeControlsPreview("black", "AMOLED")

@Composable
private fun ThemeControlsPreview(theme: String, value: String) {
    AniTrendTheme(theme = theme) {
        Surface {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(R.string.pref_title_app_theme),
                    style = MaterialTheme.typography.headlineSmall,
                )
                SettingsValueRow(
                    title = stringResource(R.string.pref_title_app_theme),
                    summary = null,
                    value = value,
                    enabled = true,
                    contentDescription = null,
                    showChevron = true,
                    onClick = {},
                )
            }
        }
    }
}
