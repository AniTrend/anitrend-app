package com.mxt.anitrend.data.store.medialist

import com.mxt.anitrend.domain.model.PageInfoRecord

data class MediaListQuerySnapshot(
    val ownerUserId: Long,
    val orderedEntryIds: List<Long>,
    val pageInfo: PageInfoRecord?,
    val loadedPages: Set<Int>,
    val token: Long = 0L,
    val lastUpdatedAtMillis: Long,
    val ownerUserName: String? = null,
)
