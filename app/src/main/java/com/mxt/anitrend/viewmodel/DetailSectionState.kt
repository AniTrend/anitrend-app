package com.mxt.anitrend.viewmodel

import com.mxt.anitrend.model.entity.container.attribute.Edge
import com.mxt.anitrend.model.entity.container.attribute.PageInfo
import com.mxt.anitrend.model.entity.container.body.ConnectionContainer
import com.mxt.anitrend.model.entity.container.body.EdgeContainer

/** Query- and request-scoped ViewModel state used to rebind a detail section before its collector starts. */
internal data class DetailSectionState<T, Q>(
    val query: Q,
    val requestId: Long,
    val content: T?,
    val pageInfo: PageInfo?,
    val currentPage: Int,
    val hasLoaded: Boolean,
    val isLoading: Boolean,
    val errorMessage: String?,
    val canRequestNextPage: Boolean,
    val emissionIdentity: Any,
)

internal fun <T : Edge<*>> edgeConnectionSnapshot(
    edges: List<T>,
    pageInfo: PageInfo?,
): ConnectionContainer<EdgeContainer<T>> = ConnectionContainer<EdgeContainer<T>>().apply {
    connection =
        EdgeContainer<T>().apply {
            this.edges = edges
            pageInfo?.let { this.pageInfo = it }
        }
}
