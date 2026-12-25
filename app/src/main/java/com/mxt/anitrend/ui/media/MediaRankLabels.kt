package com.mxt.anitrend.ui.media

import android.content.Context
import com.mxt.anitrend.model.entity.anilist.MediaRank
import com.mxt.anitrend.ui.format.EnumLabels

internal fun MediaRank.localizedTypeHtml(context: Context): String {
    val formatLabel = context.getString(EnumLabels.mediaFormat(format) ?: EnumLabels.unknown)
    val seasonLabel = season?.let(EnumLabels::mediaSeason)?.let { context.getString(it) }
    return typeHtml(formatLabel, seasonLabel)
}

internal fun MediaRank.localizedTypeHtmlPlainTitle(context: Context): String {
    val formatLabel = context.getString(EnumLabels.mediaFormat(format) ?: EnumLabels.unknown)
    val seasonLabel = season?.let(EnumLabels::mediaSeason)?.let { context.getString(it) }
    return typeHtmlPlainTitle(formatLabel, seasonLabel)
}
