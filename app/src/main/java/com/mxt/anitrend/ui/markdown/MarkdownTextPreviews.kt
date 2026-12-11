package com.mxt.anitrend.ui.markdown

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.designsystem.ExperiencePreviews

@ExperiencePreviews
@Composable
private fun MarkdownLightPreview() = MarkdownPreviewContent("light")

@Preview(name = "Markdown dark", showBackground = true, widthDp = 360)
@Composable
private fun MarkdownDarkPreview() = MarkdownPreviewContent("dark")

@Preview(name = "Markdown AMOLED", showBackground = true, widthDp = 360)
@Composable
private fun MarkdownBlackPreview() = MarkdownPreviewContent("black")

@Composable
private fun MarkdownPreviewContent(theme: String) {
    val context = LocalContext.current
    val markwon = remember(context) { createPreviewMarkwon(context) }
    AniTrendTheme(theme = theme) {
        Surface {
            MarkdownText(
                markdown = "__AniTrend__\n\n_Formatted text_ and a [link](https://example.com).\n\n> A quoted paragraph.\n\n- First item\n- Second item",
                markwon = markwon,
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                onClick = {},
                onLongClick = { false },
            )
        }
    }
}
