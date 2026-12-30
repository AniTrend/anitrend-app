package com.mxt.anitrend.ui.staff

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.R
import com.mxt.anitrend.model.entity.anilist.meta.ImageBase
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.media.LazyGridLoadMoreEffect

/**
 * Stateless staff grid for the search and favourites staff tabs. The host
 * fragment owns paging and state; this composable renders rows and emits clicks.
 */
@Composable
internal fun StaffGrid(
    items: List<StaffRowUiState>,
    modifier: Modifier = Modifier,
    gridState: LazyGridState = rememberLazyGridState(),
    onStaffClick: (Long) -> Unit,
    onLoadMore: () -> Unit,
) {
    LazyGridLoadMoreEffect(gridState, onLoadMore)
    LazyVerticalGrid(
        columns = GridCells.Adaptive(148.dp),
        modifier = modifier.fillMaxSize(),
        state = gridState,
    ) {
        itemsIndexed(
            items = items,
            key = { _, item -> "staff:${item.id}" },
            contentType = { _, _ -> "staff" },
        ) { _, item ->
            StaffRow(
                state = item,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                onClick = { onStaffClick(item.id) },
            )
        }
    }
}

@Preview(name = "Staff grid", showBackground = true)
@Composable
private fun StaffGridPreview() {
    val context = LocalContext.current
    val imageUrl = "android.resource://${context.packageName}/${R.drawable.reg_bg}"
    AniTrendTheme {
        StaffGrid(
            items = listOf(
                StaffRowUiState(
                    id = 1L,
                    name = "Staff One",
                    image = ImageBase(extraLarge = null, large = imageUrl, medium = null),
                    language = "JAPANESE",
                    isFavourite = true,
                ),
                StaffRowUiState(
                    id = 2L,
                    name = "Staff Two",
                    image = ImageBase(extraLarge = null, large = imageUrl, medium = null),
                    language = null,
                    isFavourite = false,
                ),
            ),
            onStaffClick = {},
            onLoadMore = {},
        )
    }
}
