package com.mxt.anitrend.data.store.review

import com.mxt.anitrend.domain.model.PageInfoRecord
import com.mxt.anitrend.domain.model.ReviewRecord

data class ReviewQueryResult(
    val reviews: List<ReviewRecord>,
    val pageInfo: PageInfoRecord?,
    val loadedPages: Set<Int>,
    val stale: Boolean,
)

/** Projects canonical query membership and page metadata from one store snapshot. */
internal fun ReviewStoreState.projectQuery(key: ReviewQueryKey): ReviewQueryResult {
    val snapshot = queries[key]
    return ReviewQueryResult(
        reviews = snapshot?.orderedReviewIds.orEmpty().mapNotNull { reviewId ->
            reviewsById[reviewId]?.review
        },
        pageInfo = snapshot?.pageInfo,
        loadedPages = snapshot?.loadedPages.orEmpty(),
        stale = snapshot?.stale ?: false,
    )
}
