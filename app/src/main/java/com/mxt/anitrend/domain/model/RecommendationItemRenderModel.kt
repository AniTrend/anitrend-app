package com.mxt.anitrend.domain.model

/**
 * Narrow render projection of [RecommendationItemUiModel] for the shared
 * recommendation card helpers.
 *
 * Carries immutable caption, rating and artwork state without reconstructing
 * a mutable legacy media entity.
 */
data class RecommendationItemRenderModel(
    val mediaStartDate: FuzzyDateRecord?,
    val mediaType: String?,
    val mediaFormat: String?,
    val mediaEpisodes: Int,
    val mediaChapters: Int,
    val averageScore: Int?,
    val isFavourite: Boolean,
)

fun RecommendationItemUiModel.toRenderModel(): RecommendationItemRenderModel = RecommendationItemRenderModel(
    mediaStartDate = mediaStartDate,
    mediaType = mediaType,
    mediaFormat = mediaFormat,
    mediaEpisodes = mediaEpisodes,
    mediaChapters = mediaChapters,
    averageScore = averageScore,
    isFavourite = isFavourite,
)
