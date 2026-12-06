package com.mxt.anitrend.viewmodel

import com.mxt.anitrend.data.store.review.ReviewQueryKey
import com.mxt.anitrend.domain.model.ReviewRecord
import com.mxt.anitrend.model.entity.container.attribute.PageInfo
import com.mxt.anitrend.model.entity.container.body.PageContainer

/** Synchronous, query-qualified review state used to bind a recreated Media section. */
internal data class ReviewSectionState(
    val query: ReviewQueryKey,
    val requestToken: Long,
    val requestId: Long,
    val lastCompletedRequestId: Long,
    val content: PageContainer<ReviewRecord>,
    val pageInfo: PageInfo?,
    val currentPage: Int,
    val hasLoaded: Boolean,
    val isLoading: Boolean,
    val errorMessage: String?,
    val isStale: Boolean,
    val lastPageAddedReviewCount: Int,
    val canRequestNextPage: Boolean,
)
