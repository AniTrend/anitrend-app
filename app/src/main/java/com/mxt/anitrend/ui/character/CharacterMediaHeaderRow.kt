package com.mxt.anitrend.ui.character

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.R
import com.mxt.anitrend.model.entity.anilist.meta.ImageBase
import com.mxt.anitrend.model.entity.anilist.meta.MediaTitle
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.format.EnumLabels
import com.mxt.anitrend.ui.image.AniTrendImage
import com.mxt.anitrend.ui.media.SeriesStatusIndicator
import com.mxt.anitrend.ui.media.mediaCaptionTextStyle
import com.mxt.anitrend.util.KeyUtil

private const val MEDIA_HEADER_CARD_TAG = "media-header-card"
private const val MEDIA_HEADER_IMAGE_TAG = "media-header-image"
private const val MEDIA_HEADER_STATUS_TAG = "media-header-status"

internal data class CharacterMediaHeaderUiState(
    val coverImageUrl: String?,
    val status: String?,
    val title: String?,
    val subGroupTitle: String?,
    val format: String?,
    val characterRole: String? = null,
) {
    companion object {
        fun from(media: MediaBase) = CharacterMediaHeaderUiState(
            coverImageUrl = media.coverImage?.let { it.extraLarge ?: it.large },
            status = media.status,
            title = media.title?.userPreferred,
            subGroupTitle = media.subGroupTitle,
            format = media.format,
        )
    }
}

/** Stateless media-role header row; the detail grid owns its destination actions. */
@Composable
internal fun CharacterMediaHeaderRow(
    state: CharacterMediaHeaderUiState,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cardColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val imageUrl = state.coverImageUrl
    val titleStyle =
        MaterialTheme.typography.bodyMedium.copy(
            platformStyle = PlatformTextStyle(includeFontPadding = true),
        )
    val captionStyle = mediaCaptionTextStyle()
    val subgroupLabel = state.characterRole
        ?.let(EnumLabels::characterRole)
        ?.let { stringResource(it) }
        ?: state.subGroupTitle?.let { subgroupTitle ->
            EnumLabels.characterRole(subgroupTitle)?.let { stringResource(it) }
                ?: subgroupTitle.takeIf(String::isNotBlank)
        }
    val formatLabel = state.format
        ?.let(EnumLabels::mediaFormat)
        ?.let { stringResource(it) }

    Card(
        modifier =
        modifier
            .fillMaxWidth()
            .combinedClickable(
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick,
            ).testTag(MEDIA_HEADER_CARD_TAG),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = cardColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier =
                Modifier
                    .width(dimensionResource(R.dimen.avatar_size_xl))
                    .aspectRatio(1f / KeyUtil.AspectRatio)
                    .testTag(MEDIA_HEADER_IMAGE_TAG),
            ) {
                AniTrendImage(
                    model = imageUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
            Spacer(modifier = Modifier.width(dimensionResource(R.dimen.md_margin)))
            Column(
                modifier =
                Modifier
                    .weight(1f)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SeriesStatusIndicator(
                    mediaStatus = state.status,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .testTag(MEDIA_HEADER_STATUS_TAG),
                )
                Text(
                    text = state.title.orEmpty(),
                    style = titleStyle,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
                subgroupLabel?.let { label ->
                    Text(
                        text = label,
                        style = captionStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                formatLabel?.let { label ->
                    Text(
                        text = label,
                        style = captionStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Preview(name = "Character media header", showBackground = true, widthDp = 120, heightDp = 160)
@Composable
private fun CharacterMediaHeaderRowPreview() {
    val context = LocalContext.current
    val imageUrl = "android.resource://${context.packageName}/${R.drawable.reg_bg}"
    val media =
        remember(imageUrl) {
            MediaBase().apply {
                id = 501L
                type = KeyUtil.ANIME
                format = KeyUtil.TV
                status = KeyUtil.RELEASING
                title = MediaTitle(null, null, null, "The Alternate Story")
                coverImage = ImageBase(null, imageUrl, null)
                subGroupTitle = "Supporting Role"
            }
        }

    AniTrendTheme {
        Box(modifier = Modifier.padding(dimensionResource(R.dimen.lg_margin))) {
            CharacterMediaHeaderRow(state = CharacterMediaHeaderUiState.from(media), onClick = {}, onLongClick = {})
        }
    }
}
