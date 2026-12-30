package com.mxt.anitrend.ui.mediasearch

import android.content.Context
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import com.mxt.anitrend.ui.format.MediaCaptions
import com.mxt.anitrend.domain.model.MediaSearchItemRenderModel
import com.mxt.anitrend.domain.model.MediaSearchItemUiModel
import com.mxt.anitrend.domain.model.RecommendationItemUiModel
import com.mxt.anitrend.domain.model.toRenderModel
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.ui.image.AniTrendImage
import com.mxt.anitrend.ui.media.MediaRatingOverlay
import com.mxt.anitrend.ui.media.MediaScorePresentation
import com.mxt.anitrend.ui.media.SeriesStatusIndicator
import com.mxt.anitrend.ui.paging.LoadStateFooter
import com.mxt.anitrend.ui.paging.LoadStateFooterUiState
import com.mxt.anitrend.util.KeyUtil

internal const val MEDIA_SERIES_CARD_TAG = "media-series-card"
internal const val MEDIA_SERIES_COVER_TAG = "media-series-cover"
internal const val MEDIA_SERIES_RATING_TAG = "media-series-rating"
internal const val MEDIA_SERIES_STATUS_TAG = "media-series-status"

/**
 * Immutable projection reproducing the retired adapter_series bindings: cover,
 * status strip, title, year/type caption, and the rating/list-status overlay.
 */
internal data class MediaSeriesCardUiState(
    val id: Long,
    val title: String,
    val coverImage: String?,
    val mediaStatus: String?,
    val yearTypeText: String?,
    val renderModel: MediaSearchItemRenderModel,
    val hasMediaListEntry: Boolean,
    val mediaListStatus: String?,
    val scorePresentation: MediaScorePresentation,
) {
    companion object {
        fun from(
            context: Context,
            model: MediaSearchItemUiModel,
            scoreFormat: String?,
        ): MediaSeriesCardUiState {
            val renderModel = model.toRenderModel()
            return MediaSeriesCardUiState(
                id = model.id,
                title = model.title,
                coverImage = model.coverImage,
                mediaStatus = model.mediaStatus,
                yearTypeText = MediaCaptions.yearType(context, renderModel),
                renderModel = renderModel,
                hasMediaListEntry = false,
                mediaListStatus = null,
                scorePresentation = MediaScorePresentation.forAverageScore(renderModel.averageScore, scoreFormat),
            )
        }

        fun from(
            context: Context,
            model: RecommendationItemUiModel,
            scoreFormat: String?,
        ): MediaSeriesCardUiState {
            val renderModel = MediaSearchItemRenderModel(
                mediaStartDate = model.mediaStartDate,
                mediaType = model.mediaType,
                mediaFormat = model.mediaFormat,
                mediaEpisodes = model.mediaEpisodes,
                mediaChapters = model.mediaChapters,
                averageScore = model.averageScore,
                isFavourite = model.isFavourite,
            )
            return MediaSeriesCardUiState(
                id = model.mediaId,
                title = model.title,
                coverImage = model.coverImage,
                mediaStatus = model.mediaStatus,
                yearTypeText = MediaCaptions.yearType(context, renderModel),
                renderModel = renderModel,
                hasMediaListEntry = false,
                mediaListStatus = null,
                scorePresentation = MediaScorePresentation.forAverageScore(renderModel.averageScore, scoreFormat),
            )
        }

        fun from(
            context: Context,
            model: MediaBase,
            scoreFormat: String?,
        ): MediaSeriesCardUiState {
            val renderModel = MediaSearchItemRenderModel(
                mediaStartDate = null,
                mediaType = model.type,
                mediaFormat = model.format,
                mediaEpisodes = model.episodes,
                mediaChapters = model.chapters,
                averageScore = model.averageScore,
                isFavourite = model.isFavourite,
            )
            return MediaSeriesCardUiState(
                id = model.id,
                title = model.title?.userPreferred.orEmpty(),
                coverImage = model.coverImage?.extraLarge ?: model.coverImage?.large,
                mediaStatus = model.status,
                yearTypeText = MediaCaptions.yearType(context, model),
                renderModel = renderModel,
                hasMediaListEntry = model.mediaListEntry != null,
                mediaListStatus = model.mediaListEntry?.status,
                scorePresentation = MediaScorePresentation.forAverageScore(renderModel.averageScore, scoreFormat),
            )
        }
    }
}

/**
 * status strip, title, year/type caption, and a Compose rating/favourite/list
 * status overlay.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun MediaSeriesCard(
    state: MediaSeriesCardUiState,
    onMediaClick: () -> Unit,
    onMediaLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .testTag(MEDIA_SERIES_CARD_TAG)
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
        Box {
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f / KeyUtil.AspectRatio)
                        .testTag(MEDIA_SERIES_COVER_TAG),
                ) {
                    AniTrendImage(
                        model = state.coverImage,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                SeriesStatusIndicator(
                    mediaStatus = state.mediaStatus,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .testTag(MEDIA_SERIES_STATUS_TAG),
                )
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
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
            MediaRatingOverlay(
                score = state.scorePresentation,
                isFavourite = state.renderModel.isFavourite,
                hasMediaListEntry = state.hasMediaListEntry,
                mediaListStatus = state.mediaListStatus,
                testTag = MEDIA_SERIES_RATING_TAG,
                modifier = Modifier.padding(start = 8.dp, top = 8.dp),
            )
        }
    }
}

/**
 * Stateless media-search list host replacing the Paging3 MediaSearchAdapter. The
 * fragment owns query submission, refresh requests, and all navigation.
 */
@Composable
internal fun MediaSearchPagingList(
    lazyPagingItems: LazyPagingItems<MediaSearchItemUiModel>,
    scoreFormat: String?,
    modifier: Modifier = Modifier,
    listState: LazyGridState = rememberLazyGridState(),
    onMediaClick: (MediaSearchItemUiModel) -> Unit,
    onMediaLongClick: (MediaSearchItemUiModel) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(148.dp),
        modifier = modifier.fillMaxSize(),
        state = listState,
    ) {
        items(
            count = lazyPagingItems.itemCount,
            key = { index -> "media:${lazyPagingItems.peek(index)?.id ?: index}" },
            contentType = { "media-series" },
        ) { index ->
            val item = lazyPagingItems[index]
            if (item != null) {
                val context = LocalContext.current
                MediaSeriesCard(
                    state = MediaSeriesCardUiState.from(context, item, scoreFormat),
                    onMediaClick = { onMediaClick(item) },
                    onMediaLongClick = { onMediaLongClick(item) },
                )
            }
        }
        val appendState = lazyPagingItems.loadState.append
        if (appendState is LoadState.Loading || appendState is LoadState.Error) {
            item(key = "media-search-load-state") {
                LoadStateFooter(
                    state = LoadStateFooterUiState.from(appendState),
                    onRetry = { lazyPagingItems.retry() },
                )
            }
        }
    }
}
