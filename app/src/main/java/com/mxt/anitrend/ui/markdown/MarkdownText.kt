package com.mxt.anitrend.ui.markdown

import android.graphics.Typeface
import android.os.Build
import android.util.TypedValue
import android.view.View
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.viewinterop.AndroidView
import com.mxt.anitrend.base.custom.view.text.RichMarkdownTextView
import com.mxt.anitrend.ui.designsystem.AniTrendLayout
import io.noties.markwon.Markwon
import me.saket.bettermovementmethod.BetterLinkMovementMethod

@Composable
internal fun MarkdownText(
    markdown: String,
    markwon: Markwon,
    modifier: Modifier = Modifier,
    selectable: Boolean = true,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Boolean)? = null,
) {
    val textColor = MaterialTheme.colorScheme.onSurface
    val linkColor = MaterialTheme.colorScheme.primary
    val textStyle = MaterialTheme.typography.bodyMedium
    val density = LocalDensity.current
    val latestOnClick = rememberUpdatedState(onClick)
    val latestOnLongClick = rememberUpdatedState(onLongClick)
    val textTypeface =
        remember(textStyle.fontWeight, textStyle.fontStyle) {
            val weight = textStyle.fontWeight?.weight ?: FontWeight.Normal.weight
            val italic = textStyle.fontStyle == FontStyle.Italic
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                Typeface.create(Typeface.SANS_SERIF, weight, italic)
            } else {
                val bold = weight >= 600
                val typefaceStyle =
                    when {
                        bold && italic -> Typeface.BOLD_ITALIC
                        bold -> Typeface.BOLD
                        italic -> Typeface.ITALIC
                        else -> Typeface.NORMAL
                    }
                Typeface.create(Typeface.SANS_SERIF, typefaceStyle)
            }
        }
    val clickListener =
        remember {
            View.OnClickListener { latestOnClick.value?.invoke() }
        }
    val longClickListener =
        remember {
            View.OnLongClickListener { latestOnLongClick.value?.invoke() ?: false }
        }

    AndroidView(
        factory = { context -> RichMarkdownTextView(context) },
        modifier = Modifier.widthIn(max = AniTrendLayout.proseMaxWidth).then(modifier),
        update = { textView ->
            textView.setTextColor(textColor.toArgb())
            textView.setLinkTextColor(linkColor.toArgb())
            textView.highlightColor = linkColor.copy(alpha = 0.24f).toArgb()
            textView.setTextSize(TypedValue.COMPLEX_UNIT_PX, with(density) { textStyle.fontSize.toPx() })
            textView.typeface = textTypeface
            textView.letterSpacing = textStyle.letterSpacing.value / textStyle.fontSize.value
            textView.includeFontPadding = false
            val targetLineHeight = with(density) { textStyle.lineHeight.toPx() }
            val glyphLineHeight = textView.paint.fontMetricsInt.let { it.descent - it.ascent }.toFloat()
            textView.setLineSpacing((targetLineHeight - glyphLineHeight).coerceAtLeast(0f), 1f)
            textView.setTextIsSelectable(selectable)
            textView.movementMethod = BetterLinkMovementMethod.getInstance()
            textView.setOnClickListener(clickListener.takeIf { onClick != null })
            textView.setOnLongClickListener(longClickListener.takeIf { onLongClick != null })
            textView.setMarkDownText(markdown, markwon)
        },
        onReset = RichMarkdownTextView::onViewRecycled,
        onRelease = RichMarkdownTextView::onViewRecycled,
    )
}
