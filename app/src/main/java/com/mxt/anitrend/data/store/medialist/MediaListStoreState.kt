package com.mxt.anitrend.data.store.medialist

import com.mxt.anitrend.domain.medialist.model.MediaListRecord

data class MediaListStoreState(
    val entriesById: Map<Long, MediaListRecord> = emptyMap(),
    val owners: Map<Long, MediaListOwnerState> = emptyMap(),
    val queries: Map<MediaListQueryKey, MediaListQuerySnapshot> = emptyMap(),
    /** Invalidates request-owned projections even when an account reset clears an empty store. */
    val resetGeneration: Long = 0L,
) {
    fun entryForOwner(ownerUserId: Long?, mediaId: Long): MediaListRecord? = ownerUserId?.let { owners[it]?.entriesByMediaId?.get(mediaId) }

    fun wasDeletedForOwner(
        ownerUserId: Long?,
        mediaId: Long,
        entryId: Long? = null,
    ): Boolean {
        val owner = ownerUserId?.let(owners::get) ?: return false
        if (owner.entriesByMediaId.containsKey(mediaId)) {
            return false
        }
        return (entryId != null && owner.deletionRevisionsByEntryId.containsKey(entryId)) ||
            owner.deletionRevisionsByMediaId.containsKey(mediaId)
    }
}

data class MediaListOwnerState(
    val entriesByMediaId: Map<Long, MediaListRecord> = emptyMap(),
    val deletionRevisionsByEntryId: Map<Long, Long> = emptyMap(),
    val deletionRevisionsByMediaId: Map<Long, Long> = emptyMap(),
)
