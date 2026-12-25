package com.mxt.anitrend.ui.character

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
import com.mxt.anitrend.model.entity.base.CharacterBase
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.designsystem.ExperiencePreviews
import com.mxt.anitrend.ui.media.LazyGridLoadMoreEffect

/** Immutable character row projection; [id] drives navigation actions. */
internal data class CharacterRowUiState(
    val id: Long,
    val name: String,
    val imageUrl: String?,
    val isFavourite: Boolean,
) {
    companion object {
        fun from(model: CharacterBase): CharacterRowUiState = CharacterRowUiState(
            id = model.id,
            name = model.name?.fullName.orEmpty(),
            imageUrl = model.image?.let { it.extraLarge ?: it.large },
            isFavourite = model.isFavourite,
        )
    }
}

/**
 * Stateless character grid for the search and favourites character tabs. The
 * host fragment owns paging and state; this composable renders rows and emits
 * clicks. The legacy `GroupingUtil.wrapInGroup` step was an identity copy on
 * these tabs, so the grid renders flat rows.
 */
@Composable
internal fun CharacterGrid(
    items: List<CharacterRowUiState>,
    modifier: Modifier = Modifier,
    gridState: LazyGridState = rememberLazyGridState(),
    onCharacterClick: (Long) -> Unit,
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
            key = { _, item -> "character:${item.id}" },
            contentType = { _, _ -> "character" },
        ) { _, item ->
            CharacterRow(
                characterName = item.name,
                imageUrl = item.imageUrl,
                isFavourite = item.isFavourite,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                onClick = { onCharacterClick(item.id) },
            )
        }
    }
}

@ExperiencePreviews
@Composable
private fun CharacterGridPreview() = CharacterGridContent(theme = "light")

@Preview(name = "Character grid dark", showBackground = true, widthDp = 360)
@Composable
private fun CharacterGridDarkPreview() = CharacterGridContent(theme = "dark")

@Preview(name = "Character grid AMOLED", showBackground = true, widthDp = 360)
@Composable
private fun CharacterGridAmoledPreview() = CharacterGridContent(theme = "black")

@Composable
private fun CharacterGridContent(theme: String) {
    val context = LocalContext.current
    val imageUrl = "android.resource://${context.packageName}/${R.drawable.reg_bg}"
    AniTrendTheme(theme = theme) {
        CharacterGrid(
            items = listOf(
                CharacterRowUiState(id = 1L, name = "Character One", imageUrl = imageUrl, isFavourite = true),
                CharacterRowUiState(id = 2L, name = "Character Two", imageUrl = imageUrl, isFavourite = false),
            ),
            onCharacterClick = {},
            onLoadMore = {},
        )
    }
}
