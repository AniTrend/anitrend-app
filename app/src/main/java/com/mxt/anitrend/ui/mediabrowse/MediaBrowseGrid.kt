package com.mxt.anitrend.ui.mediabrowse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.integerResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.format.MediaCaptions
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.ui.image.AniTrendImage
import com.mxt.anitrend.ui.media.LazyGridLoadMoreEffect
import com.mxt.anitrend.ui.media.MediaRatingOverlay
import com.mxt.anitrend.ui.media.SeriesStatusIndicator
import com.mxt.anitrend.ui.mediasearch.MediaSeriesCard
import com.mxt.anitrend.ui.mediasearch.MediaSeriesCardUiState
import com.mxt.anitrend.util.KeyUtil

internal const val MEDIA_BROWSE_CARD_TAG = "media-browse-card"
internal const val MEDIA_BROWSE_AIRING_TAG = "media-browse-airing"
internal const val MEDIA_BROWSE_RATING_TAG = "media-browse-rating"
internal const val MEDIA_BROWSE_STATUS_TAG = "media-browse-status"

/** Stateless Compose grid host for the legacy browse row layouts. */
@Composable
internal fun MediaBrowseGrid(
    items: List<MediaBase>,
    isCompatType: Boolean,
    style: Int,
    columnsResource: Int,
    scoreFormat: String?,
    modifier: Modifier = Modifier,
    listState: LazyGridState = rememberLazyGridState(),
    onMediaClick: (MediaBase) -> Unit,
    onMediaLongClick: (MediaBase) -> Unit,
    onLoadMore: () -> Unit,
) {
    LazyGridLoadMoreEffect(listState, onLoadMore)
    LazyVerticalGrid(
        columns = if (integerResource(columnsResource) == 1) {
            GridCells.Fixed(1)
        } else {
            GridCells.Adaptive(148.dp)
        },
        modifier = modifier.fillMaxSize(),
        state = listState,
    ) {
        items(
            items = items,
            key = { item -> "media:${item.id}" },
            contentType = { "media-browse" },
        ) { item ->
            BrowseMediaCard(
                media = item,
                isCompatType = isCompatType,
                style = style,
                scoreFormat = scoreFormat,
                onMediaClick = { onMediaClick(item) },
                onMediaLongClick = { onMediaLongClick(item) },
                modifier = Modifier.testTag(MEDIA_BROWSE_CARD_TAG),
            )
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun BrowseMediaCard(
    media: MediaBase,
    isCompatType: Boolean,
    style: Int,
    scoreFormat: String?,
    onMediaClick: () -> Unit,
    onMediaLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val state = MediaSeriesCardUiState.from(context, media, scoreFormat)

    if (isCompatType) {
        MediaSeriesCard(
            state = state,
            onMediaClick = onMediaClick,
            onMediaLongClick = onMediaLongClick,
            modifier = modifier,
        )
    } else if (style == KeyUtil.LIST_VIEW_STYLE_COMPACT_X1 || style == KeyUtil.LIST_VIEW_STYLE_COMPACT_X2) {
        CompactBrowseMediaCard(
            media = media,
            state = state,
            style = style,
            onMediaClick = onMediaClick,
            onMediaLongClick = onMediaLongClick,
            modifier = modifier,
        )
    } else {
        ExpandedBrowseMediaCard(
            media = media,
            state = state,
            onMediaClick = onMediaClick,
            onMediaLongClick = onMediaLongClick,
            modifier = modifier,
        )
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ExpandedBrowseMediaCard(
    media: MediaBase,
    state: MediaSeriesCardUiState,
    onMediaClick: () -> Unit,
    onMediaLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isAnime = media.type == KeyUtil.ANIME

    Card(
        modifier = modifier
            .padding(horizontal = 8.dp, vertical = 12.dp)
            .combinedClickable(
                role = Role.Button,
                onClick = onMediaClick,
                onLongClick = onMediaLongClick,
            ),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column {
            Box {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f / KeyUtil.AspectRatio),
                ) {
                    AniTrendImage(
                        model = state.coverImage,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                MediaRatingOverlay(
                    score = state.scorePresentation,
                    isFavourite = media.isFavourite,
                    hasMediaListEntry = media.mediaListEntry != null,
                    mediaListStatus = media.mediaListEntry?.status,
                    testTag = MEDIA_BROWSE_RATING_TAG,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                )
            }
            SeriesStatusIndicator(
                mediaStatus = state.mediaStatus,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .testTag(MEDIA_BROWSE_STATUS_TAG),
            )
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isAnime) AiringCaption(media)
                Text(
                    text = state.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
                state.yearTypeText?.let { yearType ->
                    Text(
                        text = yearType,
                        style = MaterialTheme.typography.bodyMedium,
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

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun CompactBrowseMediaCard(
    media: MediaBase,
    state: MediaSeriesCardUiState,
    style: Int,
    onMediaClick: () -> Unit,
    onMediaLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isAnime = media.type == KeyUtil.ANIME
    val hideRating = style == KeyUtil.LIST_VIEW_STYLE_COMPACT_X2

    Card(
        modifier = modifier
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .combinedClickable(
                role = Role.Button,
                onClick = onMediaClick,
                onLongClick = onMediaLongClick,
            ),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Box {
            Row(verticalAlignment = Alignment.Bottom) {
                Spacer(modifier = Modifier.width(4.dp))
                Box(modifier = Modifier.width(dimensionResource(R.dimen.avatar_size_lg))) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f / KeyUtil.AspectRatio),
                    ) {
                        AniTrendImage(
                            model = state.coverImage,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = state.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isAnime) AiringCaption(media)
                    state.yearTypeText?.let { yearType ->
                        Text(
                            text = yearType,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!hideRating) {
                        MediaRatingOverlay(
                            score = state.scorePresentation,
                            isFavourite = media.isFavourite,
                            hasMediaListEntry = media.mediaListEntry != null,
                            mediaListStatus = media.mediaListEntry?.status,
                            testTag = MEDIA_BROWSE_RATING_TAG,
                        )
                    }
                }
            }
            Box(modifier = Modifier.matchParentSize()) {
                SeriesStatusIndicator(
                    mediaStatus = state.mediaStatus,
                    modifier = Modifier
                        .width(4.dp)
                        .fillMaxHeight()
                        .testTag(MEDIA_BROWSE_STATUS_TAG),
                )
            }
        }
    }
}

@Composable
private fun AiringCaption(media: MediaBase) {
    val airingText = MediaCaptions.airing(LocalContext.current, media).orEmpty()
    Text(
        text = airingText,
        modifier = Modifier.fillMaxWidth().testTag(MEDIA_BROWSE_AIRING_TAG),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
    )
}
