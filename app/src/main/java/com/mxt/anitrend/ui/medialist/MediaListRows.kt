package com.mxt.anitrend.ui.medialist

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.grid.itemsIndexed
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.format.MediaCaptions
import com.mxt.anitrend.domain.model.MediaListItemRenderModel
import com.mxt.anitrend.domain.model.MediaListItemUiModel
import com.mxt.anitrend.domain.model.toRenderModel
import com.mxt.anitrend.ui.image.AniTrendImage
import com.mxt.anitrend.ui.media.MediaListProgressControl
import com.mxt.anitrend.ui.media.MediaListProgressState
import com.mxt.anitrend.ui.media.MediaRatingOverlay
import com.mxt.anitrend.ui.media.MediaScorePresentation
import com.mxt.anitrend.ui.media.SeriesStatusIndicator
import com.mxt.anitrend.util.KeyUtil

internal const val MEDIA_LIST_CARD_TAG = "media-list-card"
internal const val MEDIA_LIST_COVER_TAG = "media-list-cover"
internal const val MEDIA_LIST_STATUS_STRIP_TAG = "media-list-status-strip"
internal const val MEDIA_LIST_RATING_TAG = "media-list-rating"

/**
 * Immutable projection for one media-list row. Presentation fields retain the
 * raw list status and the score formatted from the owner-captured preference.
 */
internal data class MediaListRowUiState(
    val id: Long,
    val mediaId: Long,
    val mediaType: String?,
    val title: String,
    val coverImage: String?,
    val renderModel: MediaListItemRenderModel,
    val mediaListStatus: String?,
    val scorePresentation: MediaScorePresentation,
    val maxProgress: Int,
    val isProgressEnabled: Boolean,
    val isProgressLoading: Boolean,
) {
    val isBehindAiring: Boolean
        get() = renderModel.nextAiringEpisode?.let { it.episode - renderModel.progress > 1 } == true

    companion object {
        fun from(model: MediaListItemUiModel, scoreFormat: String?): MediaListRowUiState = MediaListRowUiState(
            id = model.id,
            mediaId = model.mediaId,
            mediaType = model.mediaType,
            title = model.mediaTitle,
            coverImage = model.mediaCoverImage,
            renderModel = model.toRenderModel(),
            mediaListStatus = model.status,
            scorePresentation = MediaScorePresentation.forListScore(model.score, scoreFormat),
            maxProgress = if (model.mediaType == KeyUtil.ANIME) model.mediaEpisodes else model.mediaChapters,
            isProgressEnabled = model.canIncrement && !model.isIncrementPending && !model.isDeletePending,
            isProgressLoading = model.isIncrementPending,
        )
    }
}

/** Stateless media-list card with measured, non-overlapping progress and metadata. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun MediaListSeriesCard(
    state: MediaListRowUiState,
    style: Int,
    onIncrement: () -> Unit,
    onIncrementBusy: () -> Unit,
    onIncrementLimit: () -> Unit,
    onOpenMedia: () -> Unit,
    onOpenManage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hideEpisodesAndRating = style == KeyUtil.LIST_VIEW_STYLE_COMPACT_X2
    if (style == KeyUtil.LIST_VIEW_STYLE_COMPACT_X1 || style == KeyUtil.LIST_VIEW_STYLE_COMPACT_X2) {
        CompactMediaCard(
            state = state,
            hideEpisodesAndRating = hideEpisodesAndRating,
            onIncrement = onIncrement,
            onIncrementBusy = onIncrementBusy,
            onIncrementLimit = onIncrementLimit,
            onOpenMedia = onOpenMedia,
            onOpenManage = onOpenManage,
            modifier = modifier,
        )
    } else {
        ExpandedMediaCard(
            state = state,
            hideEpisodesAndRating = hideEpisodesAndRating,
            onIncrement = onIncrement,
            onIncrementBusy = onIncrementBusy,
            onIncrementLimit = onIncrementLimit,
            onOpenMedia = onOpenMedia,
            onOpenManage = onOpenManage,
            modifier = modifier,
        )
    }
}

/** Expanded poster card reproducing adapter_series_airing.xml. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun ExpandedMediaCard(
    state: MediaListRowUiState,
    hideEpisodesAndRating: Boolean,
    onIncrement: () -> Unit,
    onIncrementBusy: () -> Unit,
    onIncrementLimit: () -> Unit,
    onOpenMedia: () -> Unit,
    onOpenManage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .testTag(MEDIA_LIST_CARD_TAG)
            .padding(horizontal = 8.dp, vertical = 12.dp)
            .combinedClickable(
                role = Role.Button,
                onClick = onOpenMedia,
                onLongClick = onOpenManage,
            ),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column {
            Box {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f / KeyUtil.AspectRatio)
                        .testTag(MEDIA_LIST_COVER_TAG),
                ) {
                    AniTrendImage(
                        model = state.coverImage,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().aspectRatio(1f / KeyUtil.AspectRatio),
                    )
                }
                if (!hideEpisodesAndRating) {
                    FlowRow(
                        modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MediaRatingOverlay(
                            score = state.scorePresentation,
                            isFavourite = state.renderModel.mediaIsFavourite,
                            hasMediaListEntry = true,
                            mediaListStatus = state.mediaListStatus,
                            testTag = MEDIA_LIST_RATING_TAG,
                        )
                        MediaListProgressControl(
                            state = state.progressState(),
                            onIncrement = onIncrement,
                            onBusyClick = onIncrementBusy,
                            onLimitReached = onIncrementLimit,
                        )
                    }
                }
            }
            SeriesStatusStrip(state)
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AiringText(renderModel = state.renderModel)
                Text(
                    text = state.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
                YearTypeText(renderModel = state.renderModel)
            }
        }
    }
}

/** Compact list card reproducing adapter_series_airing_compact.xml. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun CompactMediaCard(
    state: MediaListRowUiState,
    hideEpisodesAndRating: Boolean,
    onIncrement: () -> Unit,
    onIncrementBusy: () -> Unit,
    onIncrementLimit: () -> Unit,
    onOpenMedia: () -> Unit,
    onOpenManage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .testTag(MEDIA_LIST_CARD_TAG)
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .combinedClickable(
                role = Role.Button,
                onClick = onOpenMedia,
                onLongClick = onOpenManage,
            ),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Box {
            Row(verticalAlignment = Alignment.Bottom) {
                Box(modifier = Modifier.width(dimensionResource(R.dimen.avatar_size_lg))) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f / KeyUtil.AspectRatio)
                            .testTag(MEDIA_LIST_COVER_TAG),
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
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = state.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (!hideEpisodesAndRating) {
                            MediaListProgressControl(
                                state = state.progressState(),
                                onIncrement = onIncrement,
                                onBusyClick = onIncrementBusy,
                                onLimitReached = onIncrementLimit,
                            )
                        }
                    }
                    AiringText(renderModel = state.renderModel)
                    YearTypeText(renderModel = state.renderModel)
                    if (!hideEpisodesAndRating) {
                        MediaRatingOverlay(
                            score = state.scorePresentation,
                            isFavourite = state.renderModel.mediaIsFavourite,
                            hasMediaListEntry = true,
                            mediaListStatus = state.mediaListStatus,
                            testTag = MEDIA_LIST_RATING_TAG,
                        )
                    }
                }
            }
            Box(modifier = Modifier.matchParentSize()) {
                SeriesStatusIndicator(
                    mediaStatus = state.renderModel.mediaStatus,
                    isBehindAiring = state.isBehindAiring,
                    modifier = Modifier
                        .width(4.dp)
                        .fillMaxHeight()
                        .testTag(MEDIA_LIST_STATUS_STRIP_TAG),
                )
            }
        }
    }
}

private fun MediaListRowUiState.progressState(): MediaListProgressState = MediaListProgressState(
    progress = renderModel.progress,
    maxProgress = maxProgress,
    isEnabled = isProgressEnabled,
    isLoading = isProgressLoading,
    status = renderModel.mediaStatus,
    mediaType = mediaType,
)

@Composable
private fun SeriesStatusStrip(state: MediaListRowUiState) {
    SeriesStatusIndicator(
        mediaStatus = state.renderModel.mediaStatus,
        isBehindAiring = state.isBehindAiring,
        modifier = Modifier
            .fillMaxWidth()
            .height(4.dp)
            .testTag(MEDIA_LIST_STATUS_STRIP_TAG),
    )
}

@Composable
private fun AiringText(renderModel: MediaListItemRenderModel) {
    val text = MediaCaptions.airing(LocalContext.current, renderModel) ?: return
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun YearTypeText(renderModel: MediaListItemRenderModel) {
    val text = MediaCaptions.yearType(LocalContext.current, renderModel) ?: return
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * Stateless media-list grid. The host forwards actions and restores the viewport
 * around store updates.
 */
@Composable
internal fun MediaListGrid(
    items: List<MediaListItemUiModel>,
    style: Int,
    scoreFormat: String?,
    modifier: Modifier = Modifier,
    listState: LazyGridState = rememberLazyGridState(),
    onIncrement: (MediaListItemUiModel) -> Unit,
    onIncrementBusy: () -> Unit = {},
    onIncrementLimit: () -> Unit = {},
    onOpenMedia: (MediaListItemUiModel) -> Unit,
    onOpenManage: (MediaListItemUiModel) -> Unit,
) {
    LazyVerticalGrid(
        columns = if (style == KeyUtil.LIST_VIEW_STYLE_COMPACT_X1) {
            GridCells.Fixed(1)
        } else {
            GridCells.Adaptive(148.dp)
        },
        modifier = modifier.fillMaxWidth(),
        state = listState,
    ) {
        itemsIndexed(
            items = items,
            key = { _, item -> "media-list:${item.id}" },
            contentType = { _, _ -> "media-list" },
        ) { _, item ->
            MediaListSeriesCard(
                state = MediaListRowUiState.from(item, scoreFormat),
                style = style,
                onIncrement = { onIncrement(item) },
                onIncrementBusy = onIncrementBusy,
                onIncrementLimit = onIncrementLimit,
                onOpenMedia = { onOpenMedia(item) },
                onOpenManage = { onOpenManage(item) },
            )
        }
    }
}
