@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.ui.review

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode

import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.R
import com.mxt.anitrend.domain.model.MediaSummaryRecord
import com.mxt.anitrend.domain.model.ReviewRecord
import com.mxt.anitrend.domain.model.UserSummaryRecord
import com.mxt.anitrend.graphql.generated.ReviewRating
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.designsystem.ArtworkColors
import com.mxt.anitrend.ui.image.AniTrendImage
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.ui.media.RatingStars

/** Stateless browse-review banner with actions and vote state supplied by its screen owner. */
@Composable
internal fun ReviewBannerRow(
    review: ReviewRecord,
    voteState: ReviewVoteRowState,
    onUpVoteClick: () -> Unit,
    onDownVoteClick: () -> Unit,
    onImageClick: () -> Unit,
    onImageLongClick: () -> Unit,
    onReadMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val imageDescription =
        review.media?.titleUserPreferred
            ?.takeIf(String::isNotBlank)
            ?: stringResource(R.string.drawer_title_reviews)
    val readMoreLabel = stringResource(R.string.text_read_more)
    val bannerImageUrl = review.media?.bannerImage
    val bannerImageModifier =
        Modifier
            .fillMaxWidth()
            .height(
                (
                    dimensionResource(R.dimen.app_bar_height) -
                        dimensionResource(R.dimen.sm_margin)
                    ) * KeyUtil.WideAspectRatio,
            )
            .combinedClickable(
                role = Role.Button,
                onClickLabel = imageDescription,
                onLongClickLabel = imageDescription,
                onClick = onImageClick,
                onLongClick = onImageLongClick,
            )
            .semantics(mergeDescendants = true) {
                contentDescription = imageDescription
            }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.fillMaxWidth()) {
                if (LocalInspectionMode.current) {
                    Image(
                        painter = painterResource(R.drawable.reg_bg),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = bannerImageModifier,
                    )
                } else {
                    AniTrendImage(
                        model = bannerImageUrl?.takeIf(String::isNotBlank) ?: R.drawable.reg_bg,
                        contentDescription = null,
                        modifier = bannerImageModifier,
                        contentScale = ContentScale.Crop,
                        crossfadeDurationMillis = 350,
                    )
                }
                Box(
                    modifier =
                    Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, ArtworkColors.scrim),
                            ),
                        ),
                )

                Row(
                    modifier = Modifier.align(Alignment.TopStart).padding(dimensionResource(R.dimen.spacing_xs)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RatingStars(score = review.score, onArtwork = true)
                    Text(
                        text = review.user?.name.orEmpty(),
                        modifier =
                        Modifier
                            .padding(start = dimensionResource(R.dimen.lg_margin))
                            .background(ArtworkColors.scrim, RoundedCornerShape(50.dp))
                            .padding(
                                horizontal = dimensionResource(R.dimen.lg_margin),
                                vertical = dimensionResource(R.dimen.md_margin),
                            ),
                        color = ArtworkColors.foreground,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }

                Row(
                    modifier =
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(dimensionResource(R.dimen.spacing_xs)),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text(
                        text = review.media?.titleUserPreferred.orEmpty(),
                        modifier = Modifier.weight(1f),
                        color = ArtworkColors.foreground,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    ReviewVoteRow(
                        state = voteState,
                        onUpVoteClick = onUpVoteClick,
                        onDownVoteClick = onDownVoteClick,
                        modifier = Modifier.padding(start = dimensionResource(R.dimen.lg_margin)),
                        onArtwork = true,
                    )
                }
            }

            Column(
                modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(dimensionResource(R.dimen.spacing_xs)),
            ) {
                Text(
                    text = review.summary.orEmpty(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 3,
                    minLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(
                    onClick = onReadMoreClick,
                    modifier = Modifier.padding(top = dimensionResource(R.dimen.lg_margin)),
                ) {
                    Text(readMoreLabel)
                }
            }
        }
    }
}

@Preview(name = "Browse review banner", showBackground = true, widthDp = 360, heightDp = 480)
@Composable
private fun ReviewBannerRowPreview() {
    val previewReview =
        ReviewRecord(
            id = 42L,
            summary = "An engaging story with a memorable cast and excellent pacing. The finale brings the themes together with surprising emotional weight.",
            mediaType = "ANIME",
            body = "Review body",
            rating = 80,
            ratingAmount = 100,
            userRating = ReviewRating.UP_VOTE.name,
            score = 84,
            isPrivate = false,
            createdAt = 1_600_000_000L,
            user = UserSummaryRecord(id = 7L, name = "Diama", avatar = null, siteUrl = null),
            media = MediaSummaryRecord(
                id = 44L,
                titleUserPreferred = "Boku no Hero Academia",
                titleRomaji = null,
                titleEnglish = null,
                titleOriginal = null,
                coverImage = null,
                bannerImage = null,
                type = "ANIME",
                format = null,
                episodes = 12,
                chapters = 0,
                volumes = 0,
                status = null,
                siteUrl = null,
            ),
            revision = 1L,
        )
    AniTrendTheme {
        ReviewBannerRow(
            review = previewReview,
            voteState = ReviewVoteRowState(
                upVoteCount = 80,
                downVoteCount = 20,
                userRating = ReviewRating.UP_VOTE.name,
            ),
            onUpVoteClick = {},
            onDownVoteClick = {},
            onImageClick = {},
            onImageLongClick = {},
            onReadMoreClick = {},
        )
    }
}
