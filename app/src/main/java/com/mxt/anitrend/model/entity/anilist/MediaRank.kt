package com.mxt.anitrend.model.entity.anilist

import android.os.Parcelable
import com.mxt.anitrend.util.KeyUtil
import kotlinx.parcelize.Parcelize
import java.util.Locale

/**
 * Created by Maxwell on 10/24/2016.
 */
@Parcelize
class MediaRank
@JvmOverloads
constructor(
    var id: Int = 0,
    var rank: Int = 0,
    @param:KeyUtil.MediaRankType var type: String = "",
    @param:KeyUtil.MediaFormat var format: String = "",
    var year: Int = 0,
    @param:KeyUtil.MediaSeason var season: String? = null,
    var isAllTime: Boolean = false,
    var context: String = "",
) : Parcelable {
    internal fun typeHtml(
        formatLabel: String,
        seasonLabel: String?,
    ): String {
        val upperContext = context.uppercase(Locale.getDefault())
        return if (year == 0) {
            if (seasonLabel != null) {
                String.format(
                    Locale.getDefault(),
                    "<b>#%d %s <small>%s</small></b> <small>(%s)</small>",
                    rank,
                    upperContext,
                    seasonLabel,
                    formatLabel,
                )
            } else {
                String.format(
                    Locale.getDefault(),
                    "<b>#%d %s</b> <small>(%s)</small>",
                    rank,
                    upperContext,
                    formatLabel,
                )
            }
        } else {
            if (seasonLabel != null) {
                String.format(
                    Locale.getDefault(),
                    "<b>#%d %s <small>%s %d</small></b> <small>(%s)</small>",
                    rank,
                    upperContext,
                    seasonLabel,
                    year,
                    formatLabel,
                )
            } else {
                String.format(
                    Locale.getDefault(),
                    "<b>#%d %s <small>%d</small></b> <small>(%s)</small>",
                    rank,
                    upperContext,
                    year,
                    formatLabel,
                )
            }
        }
    }

    internal fun typeHtmlPlainTitle(
        formatLabel: String,
        seasonLabel: String?,
    ): String {
        val upperContext = context.uppercase(Locale.getDefault())
        return if (year == 0) {
            if (seasonLabel != null) {
                String.format(
                    Locale.getDefault(),
                    "%s <small>%s</small> <small>(%s)</small>",
                    upperContext,
                    seasonLabel,
                    formatLabel,
                )
            } else {
                String.format(
                    Locale.getDefault(),
                    "%s <small>(%s)</small>",
                    upperContext,
                    formatLabel,
                )
            }
        } else {
            if (seasonLabel != null) {
                String.format(
                    Locale.getDefault(),
                    "%s <small>%s %d</small> <small>(%s)</small>",
                    upperContext,
                    seasonLabel,
                    year,
                    formatLabel,
                )
            } else {
                String.format(
                    Locale.getDefault(),
                    "%s <small>%d</small> <small>(%s)</small>",
                    upperContext,
                    year,
                    formatLabel,
                )
            }
        }
    }
}
