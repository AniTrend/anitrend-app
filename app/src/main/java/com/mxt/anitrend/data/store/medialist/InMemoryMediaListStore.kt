package com.mxt.anitrend.data.store.medialist

import com.mxt.anitrend.BuildConfig
import com.mxt.anitrend.data.store.StoreInvariantValidator
import com.mxt.anitrend.domain.medialist.model.MediaListRecord
import com.mxt.anitrend.graphql.generated.MediaListSort
import com.mxt.anitrend.graphql.generated.MediaListStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class InMemoryMediaListStore : MediaListStore {
    private val mutex = Mutex()
    private val mutableState = MutableStateFlow(MediaListStoreState())

    override val state: StateFlow<MediaListStoreState> = mutableState.asStateFlow()

    override suspend fun apply(change: MediaListStoreChange) {
        mutex.withLock {
            val updatedState =
                when (change) {
                    is MediaListStoreChange.CollectionLoaded -> reduceCollectionLoaded(change)
                    is MediaListStoreChange.EntryUpserted -> reduceEntryUpserted(change.entry)
                    is MediaListStoreChange.EntryDeleted -> reduceEntryDeleted(change)
                }

            if (BuildConfig.DEBUG) {
                StoreInvariantValidator.validateMediaListState(updatedState)
            }

            mutableState.value = updatedState
        }
    }

    override suspend fun clear() {
        mutex.withLock {
            mutableState.value = MediaListStoreState(resetGeneration = mutableState.value.resetGeneration + 1L)
        }
    }

    override fun observeQuery(key: MediaListQueryKey): Flow<MediaListQueryResult> = state.map { currentState ->
        val snapshot = currentState.queries[key]
        MediaListQueryResult(
            entries = snapshot?.orderedEntryIds?.map { currentState.entriesById.getValue(it) }.orEmpty(),
            pageInfo = snapshot?.pageInfo,
        )
    }.distinctUntilChanged()

    private fun reduceCollectionLoaded(change: MediaListStoreChange.CollectionLoaded): MediaListStoreState {
        require(change.ownerUserId > 0L) { "Media list collection owner must be positive" }
        require(change.queryKey.userId == null || change.queryKey.userId == change.ownerUserId) {
            "Media list collection owner does not match its requested user id"
        }
        val currentState = mutableState.value
        val currentSnapshot = currentState.queries[change.queryKey]
        val existingSnapshot = currentSnapshot?.takeIf { it.ownerUserId == change.ownerUserId }
        if (existingSnapshot != null && change.token < existingSnapshot.token) {
            return currentState
        }

        val currentOwner = currentState.owners[change.ownerUserId]
        var entriesById: MutableMap<Long, MediaListRecord>? = null
        var entriesByMediaId: MutableMap<Long, MediaListRecord>? = null
        var deletionRevisionsByEntryId: MutableMap<Long, Long>? = null
        var deletionRevisionsByMediaId: MutableMap<Long, Long>? = null
        val updatedEntriesByMediaId = linkedMapOf<Long, MediaListRecord>()
        val removedEntryIds = linkedSetOf<Long>()
        val pageEntryIds = linkedSetOf<Long>()

        change.entries.forEach { entry ->
            requireValidEntry(entry)
            require(entry.ownerUserId == change.ownerUserId) {
                "Media list collection entry id=${entry.id} belongs to user=${entry.ownerUserId}, not ${change.ownerUserId}"
            }

            val existingById =
                if (entriesById == null) {
                    currentState.entriesById[entry.id]
                } else {
                    entriesById[entry.id]
                }
            require(existingById == null || existingById.ownerUserId == change.ownerUserId) {
                "Media list entry id=${entry.id} is already owned by user=${existingById?.ownerUserId}"
            }
            val existingByMedia =
                if (entriesByMediaId == null) {
                    currentOwner?.entriesByMediaId?.get(entry.mediaId)
                } else {
                    entriesByMediaId[entry.mediaId]
                }
            val staleRevision = maxOf(
                existingById?.revision ?: Long.MIN_VALUE,
                existingByMedia?.revision ?: Long.MIN_VALUE,
                currentOwner?.deletionRevisionsByEntryId?.get(entry.id) ?: Long.MIN_VALUE,
                currentOwner?.deletionRevisionsByMediaId?.get(entry.mediaId) ?: Long.MIN_VALUE,
            )

            val canonicalEntry =
                if (change.token >= staleRevision) {
                    val ownerUserName =
                        change.ownerUserName ?: entry.ownerUserName ?: existingByMedia?.ownerUserName ?: existingById?.ownerUserName
                    val storedEntry =
                        if (entry.revision == change.token && entry.ownerUserName == ownerUserName) {
                            entry
                        } else {
                            entry.copy(revision = change.token, ownerUserName = ownerUserName)
                        }
                    val nextEntriesById =
                        entriesById ?: currentState.entriesById.toMutableMap().also { entriesById = it }
                    val nextEntriesByMediaId =
                        entriesByMediaId
                            ?: (currentOwner?.entriesByMediaId ?: emptyMap()).toMutableMap().also { entriesByMediaId = it }

                    val existingEntryDeletions = currentOwner?.deletionRevisionsByEntryId
                    if (existingEntryDeletions?.containsKey(entry.id) == true) {
                        val nextDeletions =
                            deletionRevisionsByEntryId
                                ?: existingEntryDeletions.toMutableMap().also { deletionRevisionsByEntryId = it }
                        nextDeletions.remove(entry.id)
                    }
                    val existingMediaDeletions = currentOwner?.deletionRevisionsByMediaId
                    if (existingMediaDeletions?.containsKey(entry.mediaId) == true) {
                        val nextDeletions =
                            deletionRevisionsByMediaId
                                ?: existingMediaDeletions.toMutableMap().also { deletionRevisionsByMediaId = it }
                        nextDeletions.remove(entry.mediaId)
                    }

                    if (existingByMedia != null && existingByMedia.id != entry.id) {
                        nextEntriesById.remove(existingByMedia.id)
                        removedEntryIds += existingByMedia.id
                    }
                    if (existingById != null && existingById.mediaId != entry.mediaId) {
                        nextEntriesByMediaId.remove(existingById.mediaId)
                    }
                    nextEntriesById[storedEntry.id] = storedEntry
                    nextEntriesByMediaId[storedEntry.mediaId] = storedEntry
                    updatedEntriesByMediaId[storedEntry.mediaId] = storedEntry
                    storedEntry
                } else {
                    existingByMedia
                }

            if (canonicalEntry != null && canonicalEntry.matches(change.queryKey, change.ownerUserId)) {
                pageEntryIds += canonicalEntry.id
            }
        }

        val ownerState =
            if (entriesByMediaId != null || deletionRevisionsByEntryId != null || deletionRevisionsByMediaId != null) {
                MediaListOwnerState(
                    entriesByMediaId = entriesByMediaId ?: currentOwner?.entriesByMediaId.orEmpty(),
                    deletionRevisionsByEntryId = deletionRevisionsByEntryId ?: currentOwner?.deletionRevisionsByEntryId.orEmpty(),
                    deletionRevisionsByMediaId = deletionRevisionsByMediaId ?: currentOwner?.deletionRevisionsByMediaId.orEmpty(),
                )
            } else {
                currentOwner
            }
        val owners =
            if (ownerState == null || ownerState === currentOwner) {
                currentState.owners
            } else {
                currentState.owners + (change.ownerUserId to ownerState)
            }
        var updatedState = currentState.copy(
            entriesById = entriesById ?: currentState.entriesById,
            owners = owners,
        )
        val reconciledQueries = reconcileQueries(
            state = updatedState,
            ownerUserId = change.ownerUserId,
            entries = updatedEntriesByMediaId.values,
            removedEntryIds = removedEntryIds,
            excludedQueryKey = change.queryKey,
        )
        if (reconciledQueries !== updatedState.queries) {
            updatedState = updatedState.copy(queries = reconciledQueries)
        }

        val currentPage = change.pageInfo?.currentPage ?: 1
        val orderedEntryIds = linkedSetOf<Long>()
        if (currentPage > 1 && existingSnapshot != null) {
            existingSnapshot.orderedEntryIds.forEach { entryId ->
                val existingEntry = updatedState.entriesById[entryId]
                if (existingEntry != null && existingEntry.matches(change.queryKey, change.ownerUserId)) {
                    orderedEntryIds += entryId
                }
            }
        }
        orderedEntryIds.addAll(pageEntryIds)
        var hasNewerCanonicalEntry = false
        ownerState?.entriesByMediaId?.values.orEmpty().forEach { entry ->
            if (entry.revision > change.token && entry.matches(change.queryKey, change.ownerUserId)) {
                orderedEntryIds += entry.id
                hasNewerCanonicalEntry = true
            }
        }

        val pageEntryOrder = orderedEntryIds.toList()
        val sortedEntryIds =
            if (hasNewerCanonicalEntry) {
                reorderEntryIds(pageEntryOrder, updatedState.entriesById, change.queryKey.sort)
            } else {
                pageEntryOrder
            }
        val loadedPages =
            if (currentPage <= 1 || existingSnapshot == null) {
                setOf(currentPage)
            } else {
                existingSnapshot.loadedPages + currentPage
            }
        val querySnapshot = MediaListQuerySnapshot(
            ownerUserId = change.ownerUserId,
            orderedEntryIds = sortedEntryIds,
            pageInfo = change.pageInfo,
            loadedPages = loadedPages,
            token = change.token,
            lastUpdatedAtMillis = System.currentTimeMillis(),
            ownerUserName = change.ownerUserName ?: existingSnapshot?.ownerUserName,
        )
        return updatedState.copy(queries = reconciledQueries + (change.queryKey to querySnapshot))
    }

    private fun reduceEntryUpserted(entry: MediaListRecord): MediaListStoreState {
        requireValidEntry(entry)
        val currentState = mutableState.value
        val ownerUserId = entry.ownerUserId
        val currentOwner = currentState.owners[ownerUserId]
        val existingById = currentState.entriesById[entry.id]
        require(existingById == null || existingById.ownerUserId == ownerUserId) {
            "Media list entry id=${entry.id} is already owned by user=${existingById?.ownerUserId}"
        }
        val existingByMedia = currentOwner?.entriesByMediaId?.get(entry.mediaId)
        val currentRevision = maxOf(
            existingById?.revision ?: Long.MIN_VALUE,
            existingByMedia?.revision ?: Long.MIN_VALUE,
            currentOwner?.deletionRevisionsByEntryId?.get(entry.id) ?: Long.MIN_VALUE,
            currentOwner?.deletionRevisionsByMediaId?.get(entry.mediaId) ?: Long.MIN_VALUE,
        )
        if (entry.revision < currentRevision) {
            return currentState
        }

        val entriesById = currentState.entriesById.toMutableMap()
        val entriesByMediaId = (currentOwner?.entriesByMediaId ?: emptyMap()).toMutableMap()
        var deletionRevisionsByEntryId = currentOwner?.deletionRevisionsByEntryId ?: emptyMap()
        if (deletionRevisionsByEntryId.containsKey(entry.id)) {
            deletionRevisionsByEntryId = deletionRevisionsByEntryId.toMutableMap().apply { remove(entry.id) }
        }
        var deletionRevisionsByMediaId = currentOwner?.deletionRevisionsByMediaId ?: emptyMap()
        if (deletionRevisionsByMediaId.containsKey(entry.mediaId)) {
            deletionRevisionsByMediaId = deletionRevisionsByMediaId.toMutableMap().apply { remove(entry.mediaId) }
        }

        val removedEntryIds = linkedSetOf<Long>()
        if (existingByMedia != null && existingByMedia.id != entry.id) {
            entriesById.remove(existingByMedia.id)
            removedEntryIds += existingByMedia.id
        }
        if (existingById != null && existingById.mediaId != entry.mediaId) {
            entriesByMediaId.remove(existingById.mediaId)
        }
        entriesById[entry.id] = entry
        entriesByMediaId[entry.mediaId] = entry

        val ownerState = MediaListOwnerState(
            entriesByMediaId = entriesByMediaId,
            deletionRevisionsByEntryId = deletionRevisionsByEntryId,
            deletionRevisionsByMediaId = deletionRevisionsByMediaId,
        )
        val updatedState = currentState.copy(
            entriesById = entriesById,
            owners = currentState.owners + (ownerUserId to ownerState),
        )
        val queries = reconcileQueries(
            state = updatedState,
            ownerUserId = ownerUserId,
            entries = listOf(entry),
            removedEntryIds = removedEntryIds,
        )
        return updatedState.copy(queries = queries)
    }

    private fun reduceEntryDeleted(change: MediaListStoreChange.EntryDeleted): MediaListStoreState {
        require(change.ownerUserId > 0L) { "Media list deletion owner must be positive" }
        require(change.entryId > 0L) { "Media list entry id must be positive" }
        require(change.mediaId == null || change.mediaId > 0L) { "Media id must be positive" }

        val currentState = mutableState.value
        val ownerUserId = change.ownerUserId
        val currentOwner = currentState.owners[ownerUserId]
        val currentById = currentState.entriesById[change.entryId]?.takeIf { it.ownerUserId == ownerUserId }
        require(change.mediaId == null || currentById == null || currentById.mediaId == change.mediaId) {
            "Media list deletion media id does not match entry id=${change.entryId}"
        }
        val resolvedMediaId = currentById?.mediaId ?: change.mediaId
        val currentByMedia = resolvedMediaId?.let { currentOwner?.entriesByMediaId?.get(it) }
        val currentRevision = maxOf(
            currentById?.revision ?: Long.MIN_VALUE,
            currentByMedia?.revision ?: Long.MIN_VALUE,
            currentOwner?.deletionRevisionsByEntryId?.get(change.entryId) ?: Long.MIN_VALUE,
            resolvedMediaId?.let { currentOwner?.deletionRevisionsByMediaId?.get(it) } ?: Long.MIN_VALUE,
        )
        if (change.revision < currentRevision) {
            return currentState
        }

        val entriesById =
            if (currentById != null) {
                currentState.entriesById.toMutableMap().apply { remove(change.entryId) }
            } else {
                currentState.entriesById
            }
        val entriesByMediaId =
            if (currentById != null) {
                (currentOwner?.entriesByMediaId ?: emptyMap()).toMutableMap().apply { remove(currentById.mediaId) }
            } else {
                currentOwner?.entriesByMediaId ?: emptyMap()
            }
        val existingEntryDeletions = currentOwner?.deletionRevisionsByEntryId ?: emptyMap()
        val deletionRevisionsByEntryId = existingEntryDeletions.toMutableMap().apply {
            put(change.entryId, maxOf(get(change.entryId) ?: Long.MIN_VALUE, change.revision))
        }
        val hasDifferentEntryForMedia = currentByMedia != null && currentByMedia.id != change.entryId
        val deletionRevisionsByMediaId =
            if (resolvedMediaId != null && !hasDifferentEntryForMedia) {
                (currentOwner?.deletionRevisionsByMediaId ?: emptyMap()).toMutableMap().apply {
                    put(resolvedMediaId, maxOf(get(resolvedMediaId) ?: Long.MIN_VALUE, change.revision))
                }
            } else {
                currentOwner?.deletionRevisionsByMediaId ?: emptyMap()
            }
        val ownerState = MediaListOwnerState(
            entriesByMediaId = entriesByMediaId,
            deletionRevisionsByEntryId = deletionRevisionsByEntryId,
            deletionRevisionsByMediaId = deletionRevisionsByMediaId,
        )
        val updatedState = currentState.copy(
            entriesById = entriesById,
            owners = currentState.owners + (ownerUserId to ownerState),
        )
        val queries =
            if (currentById != null) {
                reconcileQueries(
                    state = updatedState,
                    ownerUserId = ownerUserId,
                    entries = emptyList(),
                    removedEntryIds = setOf(change.entryId),
                )
            } else {
                currentState.queries
            }
        return updatedState.copy(queries = queries)
    }

    private fun reconcileQueries(
        state: MediaListStoreState,
        ownerUserId: Long,
        entries: Collection<MediaListRecord>,
        removedEntryIds: Collection<Long>,
        excludedQueryKey: MediaListQueryKey? = null,
    ): Map<MediaListQueryKey, MediaListQuerySnapshot> {
        var updatedQueries: MutableMap<MediaListQueryKey, MediaListQuerySnapshot>? = null
        state.queries.forEach { (queryKey, snapshot) ->
            if (queryKey == excludedQueryKey || snapshot.ownerUserId != ownerUserId) {
                return@forEach
            }

            var orderedEntryIds: MutableList<Long>? = null
            var needsSort = false
            removedEntryIds.forEach { entryId ->
                val currentIds = orderedEntryIds ?: snapshot.orderedEntryIds
                if (entryId in currentIds) {
                    val mutableIds = orderedEntryIds ?: snapshot.orderedEntryIds.toMutableList().also { orderedEntryIds = it }
                    mutableIds.remove(entryId)
                }
            }
            entries.forEach { entry ->
                val currentIds = orderedEntryIds ?: snapshot.orderedEntryIds
                val currentlyContained = entry.id in currentIds
                val matches = entry.matches(queryKey, snapshot.ownerUserId)
                when {
                    currentlyContained && !matches -> {
                        val mutableIds = orderedEntryIds ?: snapshot.orderedEntryIds.toMutableList().also { orderedEntryIds = it }
                        mutableIds.remove(entry.id)
                    }
                    matches && !currentlyContained -> {
                        val mutableIds = orderedEntryIds ?: snapshot.orderedEntryIds.toMutableList().also { orderedEntryIds = it }
                        mutableIds += entry.id
                        needsSort = true
                    }
                    currentlyContained -> needsSort = true
                }
            }

            if (orderedEntryIds == null && !needsSort) {
                return@forEach
            }
            val ids = orderedEntryIds ?: snapshot.orderedEntryIds.toMutableList()
            val sortedEntryIds =
                if (needsSort) {
                    reorderEntryIds(ids, state.entriesById, queryKey.sort)
                } else {
                    ids
                }
            if (sortedEntryIds != snapshot.orderedEntryIds) {
                val queries = updatedQueries ?: state.queries.toMutableMap().also { updatedQueries = it }
                queries[queryKey] = snapshot.copy(orderedEntryIds = sortedEntryIds)
            }
        }
        return updatedQueries ?: state.queries
    }

    private fun requireValidEntry(entry: MediaListRecord) {
        require(entry.id > 0L) { "Media list entry id must be positive" }
        require(entry.mediaId > 0L) { "Media id must be positive" }
        require(entry.ownerUserId > 0L) { "Media list owner must be positive" }
    }

    private fun reorderEntryIds(
        entryIds: List<Long>,
        entriesById: Map<Long, MediaListRecord>,
        sort: MediaListSort?,
    ): List<Long> {
        val comparator = sort?.let(::mediaListRecordComparator) ?: return entryIds
        val sortedEntryIds = entryIds.toMutableList()
        sortedEntryIds.sortWith { firstId, secondId ->
            comparator.compare(entriesById.getValue(firstId), entriesById.getValue(secondId))
        }
        return sortedEntryIds
    }

    private fun mediaListRecordComparator(sort: MediaListSort): Comparator<MediaListRecord>? {
        val descending = sort.name.endsWith("_DESC")
        val baseComparator =
            when (sort.name.removeSuffix("_DESC")) {
                "ADDED_TIME" -> compareBy<MediaListRecord> { it.createdAt }
                "FINISHED_ON" -> compareBy<MediaListRecord>({ it.completedAt?.year }, { it.completedAt?.month }, { it.completedAt?.day })
                "MEDIA_ID" -> compareBy<MediaListRecord> { it.mediaId }
                "MEDIA_POPULARITY" -> null
                "MEDIA_TITLE_ENGLISH" -> compareBy<MediaListRecord> { it.media?.titleEnglish.orEmpty() }
                "MEDIA_TITLE_NATIVE" -> compareBy<MediaListRecord> { it.media?.titleOriginal.orEmpty() }
                "MEDIA_TITLE_ROMAJI" -> compareBy<MediaListRecord> { it.media?.titleRomaji.orEmpty() }
                "PRIORITY" -> compareBy<MediaListRecord> { it.priority }
                "PROGRESS" -> compareBy<MediaListRecord> { it.progress }
                "PROGRESS_VOLUMES" -> compareBy<MediaListRecord> { it.progressVolumes }
                "REPEAT" -> compareBy<MediaListRecord> { it.repeat }
                "SCORE" -> compareBy<MediaListRecord> { it.score }
                "STARTED_ON" -> compareBy<MediaListRecord>({ it.startedAt?.year }, { it.startedAt?.month }, { it.startedAt?.day })
                "STATUS" -> compareBy<MediaListRecord> { it.status.orEmpty() }
                "UPDATED_TIME" -> compareBy<MediaListRecord> { it.updatedAt }
                else -> null
            } ?: return null

        return if (descending) baseComparator.reversed() else baseComparator
    }

    private fun MediaListRecord.matches(
        queryKey: MediaListQueryKey,
        ownerUserId: Long,
    ): Boolean {
        val matchesOwner = this.ownerUserId == ownerUserId && (queryKey.userId == null || queryKey.userId == ownerUserId)
        val matchesMediaType = queryKey.mediaType == null || media?.type == queryKey.mediaType.name
        val matchesStatus =
            queryKey.statuses.isEmpty() ||
                status?.let { rawStatus ->
                    runCatching { MediaListStatus.valueOf(rawStatus) }.getOrNull() in queryKey.statuses
                } == true
        return matchesOwner && matchesMediaType && matchesStatus
    }
}
