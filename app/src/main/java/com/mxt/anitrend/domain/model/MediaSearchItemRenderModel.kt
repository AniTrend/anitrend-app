package com.mxt.anitrend.domain.model

/**
 * Narrow render projection of [MediaSearchItemUiModel] for the shared media
 * card helpers.
 *
 * Carries immutable caption, rating and artwork state without reconstructing
 * a mutable legacy media entity.
 */
data class MediaSearchItemRenderModel(
    val mediaStartDate: FuzzyDateRecord?,
    val mediaType: String?,
    val mediaFormat: String?,
    val mediaEpisodes: Int,
    val mediaChapters: Int,
    val averageScore: Int?,
    val isFavourite: Boolean,
)

/**
 * Projects this UI model into the narrow [MediaSearchItemRenderModel] consumed
 * by the shared Compose series cards.
 */
fun MediaSearchItemUiModel.toRenderModel(): MediaSearchItemRenderModel = MediaSearchItemRenderModel(
    mediaStartDate = mediaStartDate,
    mediaType = mediaType,
    mediaFormat = mediaFormat,
    mediaEpisodes = mediaEpisodes,
    mediaChapters = mediaChapters,
    averageScore = averageScore,
    isFavourite = isFavourite,
)
