package com.mxt.anitrend.domain.medialist.model

import com.mxt.anitrend.domain.model.PageInfoRecord

/**
 * Immutable result of a media list collection fetch, flattened across all returned
 * lists.
 *
 * Entries use the canonical [MediaListRecord] lane consumed by the media list store.
 * [ownerUserId] is the authoritative response identity and remains available for an
 * empty collection; [ownerUserName] is optional metadata and never defines identity.
 * [pageInfo] mirrors the store's collection-loaded shape and is always null for the
 * collection operation (the query has no paging wrapper); it is kept for symmetry
 * with the store's collection-loaded change.
 */
data class MediaListCollectionPageResult(
    val entries: List<MediaListRecord>,
    val ownerUserId: Long,
    val ownerUserName: String? = null,
    val pageInfo: PageInfoRecord? = null,
)
