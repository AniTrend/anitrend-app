package com.mxt.anitrend.ui.format

import android.content.Context
import com.mxt.anitrend.R
import com.mxt.anitrend.domain.model.MediaListItemRenderModel
import com.mxt.anitrend.domain.model.MediaSearchItemRenderModel
import com.mxt.anitrend.domain.model.RecommendationItemRenderModel
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.date.DateUtil
import java.util.Locale

/** Locale-sensitive presentation without constructing a legacy TextView. */
internal object MediaCaptions {
    fun airing(context: Context, media: MediaBase?): String? = media?.let {
        it.nextAiringEpisode?.let(DateUtil::getNextEpDate)
            ?: EnumLabels.mediaStatus(it.status)?.let(context::getString)
    }

    fun airing(context: Context, model: MediaListItemRenderModel?): String? = model?.let {
        it.nextAiringEpisode?.let(DateUtil::getNextEpDate)
            ?: EnumLabels.mediaStatus(it.mediaStatus)?.let(context::getString)
    }

    fun yearType(context: Context, media: MediaBase): String? = yearType(
        context,
        media.startDate?.year,
        media.startDate?.isValidDate == true,
        media.type,
        media.format,
        media.episodes,
        media.chapters,
    )

    fun yearType(context: Context, model: MediaListItemRenderModel): String? = yearType(
        context,
        model.mediaStartDate?.year,
        model.mediaStartDate?.isValidDate == true,
        model.mediaType,
        model.mediaFormat,
        model.mediaEpisodes,
        model.mediaChapters,
    )

    fun yearType(context: Context, model: RecommendationItemRenderModel): String? = yearType(
        context,
        model.mediaStartDate?.year,
        model.mediaStartDate?.isValidDate == true,
        model.mediaType,
        model.mediaFormat,
        model.mediaEpisodes,
        model.mediaChapters,
    )

    fun yearType(context: Context, model: MediaSearchItemRenderModel): String? = yearType(
        context,
        model.mediaStartDate?.year,
        model.mediaStartDate?.isValidDate == true,
        model.mediaType,
        model.mediaFormat,
        model.mediaEpisodes,
        model.mediaChapters,
    )

    private fun yearType(
        context: Context,
        startDateYear: Int?,
        hasValidStartDate: Boolean,
        mediaType: String?,
        mediaFormat: String?,
        episodes: Int,
        chapters: Int,
    ): String? {
        val year = if (hasValidStartDate) String.format(Locale.getDefault(), "%d", startDateYear ?: 0) else context.getString(R.string.tba_placeholder)
        val details = when (mediaType) {
            KeyUtil.ANIME -> if (mediaFormat == KeyUtil.MOVIE || episodes <= 0) {
                EnumLabels.mediaFormat(mediaFormat)?.let(context::getString)
            } else {
                context.getString(R.string.text_anime_episodes, episodes)
            }
            KeyUtil.MANGA -> if (chapters > 0) {
                context.getString(R.string.text_manga_chapters, chapters)
            } else {
                EnumLabels.mediaFormat(mediaFormat)?.let(context::getString)
            }
            else -> return null
        }
        return if (details == null) year else String.format(Locale.getDefault(), "%s - %s", year, details)
    }
}
