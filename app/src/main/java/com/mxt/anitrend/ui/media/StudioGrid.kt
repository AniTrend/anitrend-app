package com.mxt.anitrend.ui.media

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.model.entity.base.StudioBase
import com.mxt.anitrend.ui.designsystem.AniTrendTheme

/** Immutable studio row projection; [id] drives navigation actions. */
internal data class StudioRowUiState(
    val id: Long,
    val name: String,
    val isFavourite: Boolean,
) {
    companion object {
        fun from(model: StudioBase): StudioRowUiState = StudioRowUiState(
            id = model.id,
            name = model.name.orEmpty(),
            isFavourite = model.isFavourite,
        )
    }
}

/**
 * Stateless studio grid for the search and favourites studio tabs. The host
 * fragment owns paging and state; this composable renders rows and emits clicks.
 */
@Composable
internal fun StudioGrid(
    items: List<StudioRowUiState>,
    modifier: Modifier = Modifier,
    gridState: LazyGridState = rememberLazyGridState(),
    onStudioClick: (Long) -> Unit,
    onLoadMore: () -> Unit,
) {
    val cardColor = MaterialTheme.colorScheme.surfaceContainerLow

    LazyGridLoadMoreEffect(gridState, onLoadMore)
    LazyVerticalGrid(
        columns = GridCells.Adaptive(148.dp),
        modifier = modifier.fillMaxSize(),
        state = gridState,
    ) {
        itemsIndexed(
            items = items,
            key = { _, item -> "studio:${item.id}" },
            contentType = { _, _ -> "studio" },
        ) { _, item ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 12.dp),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = cardColor),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
                StudioRow(
                    studioName = item.name,
                    isFavourite = item.isFavourite,
                    modifier = Modifier.padding(16.dp),
                    onClick = { onStudioClick(item.id) },
                )
            }
        }
    }
}

@Preview(name = "Studio grid", showBackground = true)
@Composable
private fun StudioGridPreview() {
    AniTrendTheme {
        StudioGrid(
            items = listOf(
                StudioRowUiState(id = 1L, name = "Studio One", isFavourite = true),
                StudioRowUiState(id = 2L, name = "Studio Two", isFavourite = false),
            ),
            onStudioClick = {},
            onLoadMore = {},
        )
    }
}
