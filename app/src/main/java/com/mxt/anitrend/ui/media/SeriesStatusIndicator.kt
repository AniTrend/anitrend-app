package com.mxt.anitrend.ui.media

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.format.EnumLabels
import com.mxt.anitrend.util.KeyUtil

@Composable
internal fun SeriesStatusIndicator(
    mediaStatus: String?,
    modifier: Modifier = Modifier,
    isBehindAiring: Boolean = false,
) {
    val labelId = EnumLabels.mediaStatus(mediaStatus) ?: return
    val label = stringResource(labelId)
    val behindDescription = stringResource(R.string.description_media_list_behind_airing)
    val colors = MaterialTheme.colorScheme
    val statusColor = if (isBehindAiring) {
        colors.tertiary
    } else {
        when (mediaStatus) {
            KeyUtil.RELEASING -> colors.primary
            KeyUtil.FINISHED -> colors.secondary
            KeyUtil.NOT_YET_RELEASED -> colors.tertiary
            KeyUtil.CANCELLED -> colors.error
            else -> colors.outline
        }
    }
    Box(
        modifier = modifier.background(statusColor).semantics {
            contentDescription = label
            if (isBehindAiring) stateDescription = behindDescription
        },
    )
}
