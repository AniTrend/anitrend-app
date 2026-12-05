package com.mxt.anitrend.ui.media

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.R
import com.mxt.anitrend.model.entity.anilist.ExternalLink
import com.mxt.anitrend.ui.designsystem.AniTrendTheme

/**
 * Stateless external-link grid rendering. The stats section owns link opening
 * and copy actions; this composable renders rows and emits both gestures.
 */
@Composable
internal fun LinkGrid(
    links: List<ExternalLink>,
    modifier: Modifier = Modifier,
    onLinkClick: (ExternalLink) -> Unit,
    onLinkLongClick: (ExternalLink) -> Unit,
) {
    val cardColor = MaterialTheme.colorScheme.surfaceContainerLow
    val siteCounts = links.groupingBy { it.site.orEmpty() }.eachCount()

    // The stats section is inside a NestedScrollView, so the lazy grid needs a finite viewport.
    LazyVerticalGrid(
        columns = GridCells.Adaptive(148.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)),
        modifier =
        modifier
            .fillMaxWidth()
            .heightIn(max = LocalConfiguration.current.screenHeightDp.dp)
            .nestedScroll(rememberNestedScrollInteropConnection()),
    ) {
        itemsIndexed(
            items = links,
            key = { index, link -> "link:$index:${link.url.orEmpty()}" },
            contentType = { _, _ -> "link" },
        ) { _, link ->
            Card(
                modifier =
                Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        role = Role.Button,
                        onClick = { onLinkClick(link) },
                        onLongClick = { onLinkLongClick(link) },
                    )
                    .padding(horizontal = 8.dp, vertical = 12.dp),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = cardColor),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
                Column(modifier = Modifier.padding(dimensionResource(R.dimen.xl_margin))) {
                    MediaMetadataRow(
                        iconResource = R.drawable.ic_link_white_24dp,
                        label = link.site.orEmpty(),
                    )
                    val url = link.url
                    if ((siteCounts[link.site.orEmpty()] ?: 0) > 1 && !url.isNullOrBlank()) {
                        Text(
                            text = url,
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Preview(name = "Media link grid", showBackground = true)
@Composable
private fun LinkGridPreview() {
    AniTrendTheme {
        LinkGrid(
            links = listOf(ExternalLink(url = "https://twitter.com", site = "Twitter")),
            onLinkClick = {},
            onLinkLongClick = {},
        )
    }
}
