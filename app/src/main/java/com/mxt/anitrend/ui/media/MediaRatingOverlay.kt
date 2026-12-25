package com.mxt.anitrend.ui.media

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.format.EnumLabels
import com.mxt.anitrend.util.KeyUtil

@Composable
internal fun MediaRatingOverlay(
    score: MediaScorePresentation,
    isFavourite: Boolean,
    hasMediaListEntry: Boolean,
    mediaListStatus: String?,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    val listStatusIcon = if (hasMediaListEntry) {
        when (mediaListStatus) {
            KeyUtil.CURRENT -> R.drawable.ic_remove_red_eye_white_18dp
            KeyUtil.PLANNING -> R.drawable.ic_bookmark_white_24dp
            KeyUtil.COMPLETED -> R.drawable.ic_done_all_grey_600_24dp
            KeyUtil.DROPPED -> R.drawable.ic_delete_red_600_18dp
            KeyUtil.PAUSED -> R.drawable.ic_pause_white_18dp
            KeyUtil.REPEATING -> R.drawable.ic_repeat_white_18dp
            else -> null
        }
    } else {
        null
    }
    val scoreLabel = stringResource(R.string.title_score)
    val scoreDescription = "$scoreLabel ${score.accessibilityLabel}"
    val favouriteLabel = stringResource(
        if (isFavourite) R.string.text_item_in_favourites else R.string.text_item_not_in_favourites,
    )
    val listStatusLabel = if (hasMediaListEntry) {
        stringResource(EnumLabels.mediaListStatus(mediaListStatus) ?: EnumLabels.unknown)
    } else {
        null
    }
    val overlayDescription = if (listStatusLabel != null) {
        "$scoreDescription, $favouriteLabel, $listStatusLabel"
    } else {
        "$scoreDescription, $favouriteLabel"
    }

    Row(
        modifier = modifier
            .background(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = MaterialTheme.shapes.extraLarge,
            )
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .clearAndSetSemantics { contentDescription = overlayDescription }
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        score.valueText?.let { value ->
            Text(
                text = value,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelLarge,
            )
        }
        score.sentiment?.let { sentiment ->
            Icon(
                painter = painterResource(
                    when (sentiment) {
                        ScoreSentiment.UNRATED -> R.drawable.ic_face_white_18dp
                        ScoreSentiment.DISLIKED -> R.drawable.ic_sentiment_dissatisfied_white_18dp
                        ScoreSentiment.NEUTRAL -> R.drawable.ic_sentiment_neutral_white_18dp
                        ScoreSentiment.LIKED -> R.drawable.ic_sentiment_satisfied_white_18dp
                    },
                ),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            painter = painterResource(if (isFavourite) R.drawable.ic_star_grey_600_24dp else R.drawable.ic_star_outline_24dp),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = if (isFavourite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        listStatusIcon?.let { icon ->
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
