package com.mxt.anitrend.ui.media

import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.R as AppR
import com.mxt.anitrend.model.entity.anilist.MediaRank
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.markdown.MarkdownText
import com.mxt.anitrend.ui.markdown.createPreviewMarkwon
import com.mxt.anitrend.util.KeyUtil
import io.noties.markwon.Markwon

private const val RANK_CARD_TAG = "rank-row-card"
private const val RATED_ICON_TAG = "rank-row-rated-icon"
private const val POPULAR_ICON_TAG = "rank-row-popular-icon"

@Composable
internal fun RankRow(
    rank: MediaRank,
    markwon: Markwon,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onTextClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val isRated = rank.type == KeyUtil.RATED
    val htmlText = rank.localizedTypeHtml(LocalContext.current)
    val iconResource = if (isRated) AppR.drawable.ic_star_yellow_700_24dp else AppR.drawable.ic_favorite_red_700_24dp
    val iconDescription = stringResource(if (isRated) AppR.string.title_score else AppR.string.label_sort_popularity)
    val iconTag = if (isRated) RATED_ICON_TAG else POPULAR_ICON_TAG
    val cardColor = MaterialTheme.colorScheme.surfaceContainerLow

    Card(
        modifier =
        modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 12.dp)
            .combinedClickable(
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .testTag(RANK_CARD_TAG),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = cardColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            modifier =
            Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = painterResource(iconResource),
                contentDescription = iconDescription,
                modifier =
                Modifier
                    .size(dimensionResource(AppR.dimen.menu_item_icon_size))
                    .testTag(iconTag),
            )
            Spacer(modifier = Modifier.width(12.dp))
            MarkdownText(
                markdown = htmlText,
                markwon = markwon,
                modifier = Modifier.weight(1f).testTag(AppR.id.sub_container.toString()),
                selectable = false,
                onClick = onTextClick,
            )
        }
    }
}

@Composable
internal fun RankingsGrid(
    rankings: List<MediaRank>,
    markwon: Markwon,
    modifier: Modifier = Modifier,
    onRankClick: (MediaRank) -> Unit,
    onRankLongClick: (MediaRank) -> Unit,
) {
    // The stats host is inside a NestedScrollView, so the lazy grid needs a finite viewport.
    LazyVerticalGrid(
        columns = GridCells.Adaptive(148.dp * LocalDensity.current.fontScale),
        modifier =
        modifier
            .fillMaxWidth()
            .heightIn(max = LocalConfiguration.current.screenHeightDp.dp)
            .nestedScroll(rememberNestedScrollInteropConnection()),
    ) {
        items(
            items = rankings,
            key = { "${it.type}:${it.rank}:${it.context}:${it.format}:${it.year}:${it.season}" },
            contentType = { it.type },
        ) { rank ->
            RankRow(
                rank = rank,
                markwon = markwon,
                onClick = { onRankClick(rank) },
                onTextClick = { onRankClick(rank) },
                onLongClick = { onRankLongClick(rank) },
            )
        }
    }
}

@Preview(name = "Ranking rows", showBackground = true, widthDp = 360)
@Composable
private fun RankRowPreview() {
    val context = LocalContext.current
    val markwon = remember(context) { createPreviewMarkwon(context) }
    AniTrendTheme {
        Row(
            modifier =
            Modifier
                .fillMaxWidth()
                .padding(dimensionResource(AppR.dimen.lg_margin)),
        ) {
            RankRow(
                rank =
                MediaRank(
                    rank = 64,
                    type = KeyUtil.RATED,
                    format = KeyUtil.MANGA,
                    year = 2015,
                    season = KeyUtil.SUMMER,
                    context = "Top Rank",
                ),
                markwon = markwon,
                onClick = {},
                onTextClick = {},
                onLongClick = {},
            )
        }
    }
}
