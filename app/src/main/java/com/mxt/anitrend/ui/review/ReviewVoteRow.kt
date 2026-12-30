package com.mxt.anitrend.ui.review

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.R
import com.mxt.anitrend.graphql.generated.ReviewRating
import com.mxt.anitrend.ui.designsystem.AniTrendLayout
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.designsystem.ArtworkColors
import java.util.Locale

internal data class ReviewVoteRowState(
    val upVoteCount: Int = 0,
    val downVoteCount: Int = 0,
    val userRating: String? = null,
    val upVoteLoading: Boolean = false,
    val downVoteLoading: Boolean = false,
)

@Composable
internal fun ReviewVoteRow(
    state: ReviewVoteRowState,
    onUpVoteClick: () -> Unit,
    onDownVoteClick: () -> Unit,
    modifier: Modifier = Modifier,
    onArtwork: Boolean = false,
) {
    val upVoteDescription = stringResource(R.string.description_review_vote_up)
    val downVoteDescription = stringResource(R.string.description_review_vote_down)
    val loadingDescription = stringResource(R.string.busy_please_wait)
    val enabled = !state.upVoteLoading && !state.downVoteLoading
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        ReviewVoteAction(state.upVoteCount, upVoteDescription, state.userRating == ReviewRating.UP_VOTE.name, state.upVoteLoading, enabled, onArtwork, R.drawable.ic_thumb_up_grey_600_18dp, MaterialTheme.colorScheme.primary, loadingDescription, onUpVoteClick)
        Spacer(Modifier.width(AniTrendLayout.compactSpacing))
        ReviewVoteAction(state.downVoteCount, downVoteDescription, state.userRating == ReviewRating.DOWN_VOTE.name, state.downVoteLoading, enabled, onArtwork, R.drawable.ic_thumb_down_grey_600_18dp, MaterialTheme.colorScheme.tertiary, loadingDescription, onDownVoteClick)
    }
}

@Composable
private fun ReviewVoteAction(
    count: Int,
    description: String,
    isSelected: Boolean,
    isLoading: Boolean,
    enabled: Boolean,
    onArtwork: Boolean,
    icon: Int,
    activeTint: Color,
    loadingDescription: String,
    onClick: () -> Unit,
) {
    val textColor = if (onArtwork) ArtworkColors.foreground else MaterialTheme.colorScheme.onSurface
    val inactiveTint = if (onArtwork) ArtworkColors.foreground.copy(alpha = 0.72f) else MaterialTheme.colorScheme.onSurfaceVariant
    val selectedTint = if (onArtwork) ArtworkColors.foreground else activeTint
    Box(
        modifier = Modifier.heightIn(min = AniTrendLayout.touchTarget).widthIn(min = AniTrendLayout.touchTarget)
            .clip(MaterialTheme.shapes.small)
            .then(if (isSelected) Modifier.border(1.dp, selectedTint, MaterialTheme.shapes.small) else Modifier)
            .clickable(enabled = enabled, interactionSource = null, indication = ripple(), role = Role.Button, onClick = onClick)
            .padding(AniTrendLayout.relatedSpacing)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                selected = isSelected
                if (isLoading) stateDescription = loadingDescription
            },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = isLoading,
            transitionSpec = {
                slideInHorizontally(initialOffsetX = { -it }, animationSpec = tween(200)) togetherWith
                    slideOutHorizontally(targetOffsetX = { it }, animationSpec = tween(200))
            },
            label = "review vote content",
        ) { loading ->
            if (loading) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = if (onArtwork) ArtworkColors.foreground else MaterialTheme.colorScheme.primary)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painterResource(icon),
                        null,
                        modifier = Modifier.size(20.dp),
                        tint = if (!enabled) {
                            inactiveTint.copy(alpha = 0.38f)
                        } else if (isSelected) {
                            selectedTint
                        } else {
                            inactiveTint
                        },
                    )
                    Text(
                        text = String.format(Locale.getDefault(), " %d ", count),
                        color = if (enabled) textColor else textColor.copy(alpha = 0.38f),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Preview(name = "Review vote row", showBackground = true, widthDp = 240, heightDp = 64)
@Composable
private fun ReviewVoteRowPreview() {
    AniTrendTheme {
        ReviewVoteRow(ReviewVoteRowState(upVoteCount = 80, downVoteCount = 20, userRating = ReviewRating.UP_VOTE.name), {}, {})
    }
}
