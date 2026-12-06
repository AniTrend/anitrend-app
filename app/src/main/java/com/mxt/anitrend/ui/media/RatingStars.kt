package com.mxt.anitrend.ui.media

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.designsystem.ArtworkColors
import com.mxt.anitrend.ui.designsystem.ExperiencePreviews
import com.mxt.anitrend.R

/** Read-only five-star projection of the API's 0..100 score, including fractional stars. */
@Composable
internal fun RatingStars(score: Int, modifier: Modifier = Modifier, onArtwork: Boolean = false) {
    val rating = score.coerceIn(0, 100) / 20f
    val description = stringResource(R.string.description_review_rating, rating)
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val star = painterResource(R.drawable.ic_star_grey_600_24dp)
    val activeTint = if (onArtwork) ArtworkColors.foreground else MaterialTheme.colorScheme.primary
    val inactiveTint = if (onArtwork) ArtworkColors.foreground.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outline
    Row(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = description
            progressBarRangeInfo = ProgressBarRangeInfo(rating, 0f..5f)
        },
    ) {
        repeat(5) { index ->
            val fill = (rating - index).coerceIn(0f, 1f)
            Box {
                Icon(star, null, Modifier.size(18.dp), tint = inactiveTint)
                Icon(
                    painter = star,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp).drawWithContent {
                        clipRect(
                            left = if (isRtl) size.width * (1f - fill) else 0f,
                            right = if (isRtl) size.width else size.width * fill,
                        ) { this@drawWithContent.drawContent() }
                    },
                    tint = activeTint,
                )
            }
        }
    }
}

@ExperiencePreviews
@Composable
private fun RatingStarsPreview() {
    AniTrendTheme {
        Surface {
            RatingStars(score = 75)
        }
    }
}
