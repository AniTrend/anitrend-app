package com.mxt.anitrend.data.store

import com.mxt.anitrend.data.store.feed.FeedStoreState
import com.mxt.anitrend.data.store.medialist.MediaListStoreState
import com.mxt.anitrend.graphql.generated.MediaListStatus

object StoreInvariantValidator {
    fun validateFeedState(state: FeedStoreState) {
        state.queries.forEach { (queryKey, snapshot) ->
            check(snapshot.orderedFeedIds.size == snapshot.orderedFeedIds.distinct().size) {
                "Feed store query contains duplicate feed ids for $queryKey"
            }
            snapshot.orderedFeedIds.forEach { feedId ->
                check(state.feedsById.containsKey(feedId)) {
                    "Feed store query references missing feed id=$feedId for $queryKey"
                }
            }
        }

        state.replyIdsByFeedId.forEach { (feedId, replyIds) ->
            check(replyIds.size == replyIds.distinct().size) {
                "Feed store reply mapping contains duplicate reply ids for feedId=$feedId"
            }
            replyIds.forEach { replyId ->
                check(state.repliesById.containsKey(replyId)) {
                    "Feed store reply mapping references missing reply id=$replyId for feedId=$feedId"
                }
            }
            state.feedsById[feedId]?.let { parentFeed ->
                check(parentFeed.replyCount >= replyIds.size) {
                    "Feed store reply count is smaller than known replies for feedId=$feedId"
                }
            }
        }
    }

    fun validateMediaListState(state: MediaListStoreState) {
        state.entriesById.forEach { (entryId, entry) ->
            check(entryId > 0L && entry.id == entryId) {
                "Media list store contains invalid entry id=$entryId"
            }
            check(entry.mediaId > 0L && entry.ownerUserId > 0L) {
                "Media list store contains invalid media-list identity for entry id=$entryId"
            }
            val owner = state.owners[entry.ownerUserId]
            check(owner != null && owner.entriesByMediaId[entry.mediaId] === entry) {
                "Media list store owner media index does not reference canonical entry id=$entryId"
            }
        }

        state.owners.forEach { (ownerUserId, owner) ->
            check(ownerUserId > 0L) { "Media list store contains invalid owner id=$ownerUserId" }
            owner.entriesByMediaId.forEach { (mediaId, entry) ->
                check(mediaId > 0L && entry.ownerUserId == ownerUserId && entry.mediaId == mediaId) {
                    "Media list store owner index contains mismatched entry id=${entry.id} for owner=$ownerUserId"
                }
                check(state.entriesById[entry.id] === entry) {
                    "Media list store owner index references noncanonical entry id=${entry.id}"
                }
            }
            check(owner.deletionRevisionsByEntryId.keys.all { it > 0L }) {
                "Media list store owner entry deletion index contains invalid entry id for owner=$ownerUserId"
            }
            check(owner.deletionRevisionsByMediaId.keys.all { it > 0L }) {
                "Media list store owner media deletion index contains invalid media id for owner=$ownerUserId"
            }
        }

        state.queries.forEach { (queryKey, snapshot) ->
            check(snapshot.ownerUserId > 0L && (queryKey.userId == null || queryKey.userId == snapshot.ownerUserId)) {
                "Media list store query has mismatched owner identity for $queryKey"
            }
            check(snapshot.orderedEntryIds.size == snapshot.orderedEntryIds.distinct().size) {
                "Media list store query contains duplicate entry ids for $queryKey"
            }
            snapshot.orderedEntryIds.forEach { entryId ->
                val entry = state.entriesById[entryId]
                check(entry != null) {
                    "Media list store query references missing entry id=$entryId for $queryKey"
                }
                check(entry.ownerUserId == snapshot.ownerUserId) {
                    "Media list store query contains foreign owner entry id=$entryId for $queryKey"
                }
                check(queryKey.mediaType == null || entry.media?.type == queryKey.mediaType.name) {
                    "Media list store query contains mismatched media type entry id=$entryId for $queryKey"
                }
                if (queryKey.statuses.isNotEmpty()) {
                    val status = entry.status?.let { runCatching { MediaListStatus.valueOf(it) }.getOrNull() }
                    check(status in queryKey.statuses) {
                        "Media list store query contains mismatched status entry id=$entryId for $queryKey"
                    }
                }
            }
        }
    }
}
