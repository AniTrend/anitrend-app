package com.mxt.anitrend.ui.giphy

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid

import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.R
import com.mxt.anitrend.model.entity.giphy.Gif
import com.mxt.anitrend.model.entity.giphy.Giphy
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.media.LazyGridLoadMoreEffect
import com.mxt.anitrend.util.KeyUtil

@Composable
internal fun GiphyGrid(
    items: List<Giphy>,
    modifier: Modifier = Modifier,
    listState: LazyGridState = rememberLazyGridState(),
    onSelect: (Giphy) -> Unit,
    onPreview: (Giphy) -> Unit,
    onLoadMore: () -> Unit,
    onRetryAppend: () -> Unit,
    isLoadingMore: Boolean = false,
    appendError: String? = null,
) {
    LazyGridLoadMoreEffect(listState, onLoadMore)
    LazyVerticalGrid(
        columns = GridCells.Adaptive(148.dp),
        state = listState,
        modifier = modifier.fillMaxSize(),
    ) {
        itemsIndexed(
            items = items,
            // The nullable legacy DTO has no stable identity when id is absent.
            key = { index, item -> item.id?.let { "giphy:$it" } ?: "unidentified:$index" },
            contentType = { _, _ -> "giphy" },
        ) { _, item ->
            GiphyResultRow(giphy = item, onClick = { onSelect(item) }, onLongClick = { onPreview(item) })
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            when {
                isLoadingMore -> Box(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        strokeWidth = 2.dp,
                    )
                }
                appendError != null -> Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = appendError,
                        modifier = Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(
                        onClick = onRetryAppend,
                        modifier = Modifier.padding(start = 8.dp),
                    ) {
                        Text(stringResource(R.string.try_again))
                    }
                }
            }
        }
    }
}

@Preview(name = "GIF picker", widthDp = 400, heightDp = 500)
@Composable
private fun GiphyGridPreview() {
    val context = LocalContext.current
    val imageUrl = "android.resource://${context.packageName}/${R.drawable.reg_bg}"
    AniTrendTheme {
        GiphyGrid(
            items = listOf(
                Giphy(
                    id = "preview",
                    title = "GIF preview",
                    images = hashMapOf(KeyUtil.GIPHY_PREVIEW to Gif(url = imageUrl, width = "4", height = "3")),
                ),
            ),
            onSelect = {},
            onPreview = {},
            onLoadMore = {},
            onRetryAppend = {},
        )
    }
}
