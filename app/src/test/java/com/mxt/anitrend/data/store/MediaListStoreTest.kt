package com.mxt.anitrend.data.store

import com.mxt.anitrend.data.mapper.toMediaListRecord
import com.mxt.anitrend.data.store.medialist.InMemoryMediaListStore
import com.mxt.anitrend.fixture.MediaListFixtures.aMediaList
import com.mxt.anitrend.data.store.medialist.MediaListQueryKey
import com.mxt.anitrend.data.store.medialist.MediaListStoreChange
import com.mxt.anitrend.domain.medialist.model.MediaListRecord
import com.mxt.anitrend.domain.model.MediaSummaryRecord
import com.mxt.anitrend.domain.model.PageInfoRecord
import com.mxt.anitrend.graphql.generated.MediaListCollectionData
import com.mxt.anitrend.graphql.generated.MediaListSort
import com.mxt.anitrend.graphql.generated.MediaListStatus
import com.mxt.anitrend.graphql.generated.MediaType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaListStoreTest {
    private val currentAnimeQuery = MediaListQueryKey(
        userId = 1L,
        userName = null,
        mediaType = MediaType.ANIME,
        statuses = setOf(MediaListStatus.CURRENT),
        sort = MediaListSort.PROGRESS_DESC,
    )

    @Test
    fun `entry upsert exposes one canonical record through id and owner media indexes`() = runTest {
        val store = InMemoryMediaListStore()
        val entry = createEntry(id = 10L, mediaId = 100L, status = "CURRENT", revision = 1L)

        store.apply(MediaListStoreChange.EntryUpserted(entry))

        val state = store.state.value
        assertSame(entry, state.entriesById.getValue(10L))
        assertSame(state.entriesById.getValue(10L), state.owners.getValue(1L).entriesByMediaId.getValue(100L))
    }

    @Test
    fun `entry delete removes from owner media index and all queries`() = runTest {
        val store = InMemoryMediaListStore()
        val entry = createEntry(id = 10L, mediaId = 100L, status = "CURRENT", revision = 1L)
        store.apply(
            MediaListStoreChange.CollectionLoaded(
                queryKey = currentAnimeQuery,
                ownerUserId = 1L,
                token = 1L,
                entries = listOf(entry),
                pageInfo = createPageInfo(1),
            ),
        )

        store.apply(MediaListStoreChange.EntryDeleted(entryId = 10L, ownerUserId = 1L, mediaId = 100L, revision = 2L))

        val state = store.state.value
        assertFalse(state.entriesById.containsKey(10L))
        assertFalse(state.owners.getValue(1L).entriesByMediaId.containsKey(100L))
        assertFalse(state.queries.getValue(currentAnimeQuery).orderedEntryIds.contains(10L))
    }

    @Test
    fun `collection loaded merges pages correctly`() = runTest {
        val store = InMemoryMediaListStore()
        store.apply(
            MediaListStoreChange.CollectionLoaded(
                queryKey = currentAnimeQuery,
                ownerUserId = 1L,
                token = 1L,
                entries = listOf(createEntry(10L, 100L, "CURRENT", 1L), createEntry(11L, 101L, "CURRENT", 1L)),
                pageInfo = createPageInfo(1),
            ),
        )

        store.apply(
            MediaListStoreChange.CollectionLoaded(
                queryKey = currentAnimeQuery,
                ownerUserId = 1L,
                token = 1L,
                entries = listOf(createEntry(12L, 102L, "CURRENT", 1L), createEntry(11L, 101L, "CURRENT", 2L)),
                pageInfo = createPageInfo(2),
            ),
        )

        val snapshot = store.state.value.queries.getValue(currentAnimeQuery)
        assertEquals(listOf(10L, 11L, 12L), snapshot.orderedEntryIds)
        assertEquals(setOf(1, 2), snapshot.loadedPages)
    }

    @Test
    fun `stale revisions are rejected`() = runTest {
        val store = InMemoryMediaListStore()
        store.apply(MediaListStoreChange.EntryUpserted(createEntry(10L, 100L, "CURRENT", 5L, progress = 9)))

        store.apply(MediaListStoreChange.EntryUpserted(createEntry(10L, 100L, "CURRENT", 4L, progress = 1)))

        assertEquals(9, store.state.value.entriesById.getValue(10L).progress)
    }

    @Test
    fun `same media collection reads retain separate owner entries and query results`() = runTest {
        val store = InMemoryMediaListStore()
        val publicQuery = currentAnimeQuery.copy(userId = 364951L)
        val viewerQuery = currentAnimeQuery.copy(userId = 92058L)
        val publicEntry = createEntry(
            id = 83391288L,
            mediaId = 1535L,
            status = "CURRENT",
            revision = 1L,
            progress = 7,
            ownerUserId = 364951L,
        )
        val viewerEntry = createEntry(
            id = 41355734L,
            mediaId = 1535L,
            status = "CURRENT",
            revision = 1L,
            progress = 6,
            ownerUserId = 92058L,
        )

        store.apply(
            MediaListStoreChange.CollectionLoaded(
                queryKey = publicQuery,
                ownerUserId = 364951L,
                token = 1L,
                entries = listOf(publicEntry),
                pageInfo = createPageInfo(1),
            ),
        )
        store.apply(
            MediaListStoreChange.CollectionLoaded(
                queryKey = viewerQuery,
                ownerUserId = 92058L,
                token = 1L,
                entries = listOf(viewerEntry),
                pageInfo = createPageInfo(1),
            ),
        )

        val state = store.state.value
        assertSame(state.entriesById.getValue(83391288L), state.entryForOwner(364951L, 1535L))
        assertSame(state.entriesById.getValue(41355734L), state.entryForOwner(92058L, 1535L))
        assertNull(state.entryForOwner(null, 1535L))
        assertFalse(state.wasDeletedForOwner(null, 1535L))
        assertEquals(publicEntry, store.state.value.entriesById.getValue(83391288L))
        assertEquals(viewerEntry, store.state.value.entriesById.getValue(41355734L))
        assertEquals(listOf(83391288L), store.observeQuery(publicQuery).first().entries.map { it.id })
        assertEquals(listOf(41355734L), store.observeQuery(viewerQuery).first().entries.map { it.id })
        assertEquals(7, store.observeQuery(publicQuery).first().entries.single().progress)
        assertEquals(6, store.observeQuery(viewerQuery).first().entries.single().progress)
    }

    @Test
    fun `a higher revision for one owner does not reject another owners lower revision`() = runTest {
        val store = InMemoryMediaListStore()
        val publicQuery = currentAnimeQuery.copy(userId = 364951L)
        val viewerQuery = currentAnimeQuery.copy(userId = 92058L)
        val publicEntry = createEntry(
            id = 83391288L,
            mediaId = 1535L,
            status = "CURRENT",
            revision = 50L,
            progress = 7,
            ownerUserId = 364951L,
        )
        val viewerEntry = createEntry(
            id = 41355734L,
            mediaId = 1535L,
            status = "CURRENT",
            revision = 2L,
            progress = 6,
            ownerUserId = 92058L,
        )

        store.apply(
            MediaListStoreChange.CollectionLoaded(
                queryKey = publicQuery,
                ownerUserId = 364951L,
                token = 50L,
                entries = listOf(publicEntry),
                pageInfo = createPageInfo(1),
            ),
        )
        store.apply(
            MediaListStoreChange.CollectionLoaded(
                queryKey = viewerQuery,
                ownerUserId = 92058L,
                token = 2L,
                entries = listOf(viewerEntry),
                pageInfo = createPageInfo(1),
            ),
        )

        assertEquals(publicEntry, store.state.value.entriesById.getValue(83391288L))
        assertEquals(viewerEntry, store.state.value.entriesById.getValue(41355734L))
        assertEquals(7, store.observeQuery(publicQuery).first().entries.single().progress)
        assertEquals(6, store.observeQuery(viewerQuery).first().entries.single().progress)
    }

    @Test
    fun `deleting a missing requested entry does not delete the public entry for the same media`() = runTest {
        val store = InMemoryMediaListStore()
        val publicEntry = createEntry(
            id = 83391288L,
            mediaId = 1535L,
            status = "CURRENT",
            revision = 1L,
            progress = 7,
            ownerUserId = 364951L,
        )
        store.apply(MediaListStoreChange.EntryUpserted(publicEntry))

        store.apply(
            MediaListStoreChange.EntryDeleted(
                entryId = 41355734L,
                ownerUserId = 92058L,
                mediaId = 1535L,
                revision = 2L,
            ),
        )

        assertEquals(publicEntry, store.state.value.entriesById[83391288L])
        val state = store.state.value
        assertSame(publicEntry, state.entryForOwner(364951L, 1535L))
        assertNull(state.entryForOwner(92058L, 1535L))
        assertTrue(state.wasDeletedForOwner(92058L, 1535L, 41355734L))
        assertFalse(state.wasDeletedForOwner(364951L, 1535L, 41355734L))
        assertFalse(state.wasDeletedForOwner(null, 1535L, 41355734L))
    }

    @Test
    fun `deleting and replacing one owners same media entry leaves the other owner unchanged`() = runTest {
        val store = InMemoryMediaListStore()
        val publicQuery = currentAnimeQuery.copy(userId = 364951L)
        val viewerQuery = currentAnimeQuery.copy(userId = 92058L)
        val publicEntry = createEntry(
            id = 83391288L,
            mediaId = 1535L,
            status = "CURRENT",
            revision = 1L,
            progress = 7,
            ownerUserId = 364951L,
        )
        val viewerEntry = createEntry(
            id = 41355734L,
            mediaId = 1535L,
            status = "CURRENT",
            revision = 1L,
            progress = 6,
            ownerUserId = 92058L,
        )
        store.apply(
            MediaListStoreChange.CollectionLoaded(
                queryKey = publicQuery,
                ownerUserId = 364951L,
                token = 1L,
                entries = listOf(publicEntry),
                pageInfo = createPageInfo(1),
            ),
        )
        store.apply(
            MediaListStoreChange.CollectionLoaded(
                queryKey = viewerQuery,
                ownerUserId = 92058L,
                token = 1L,
                entries = listOf(viewerEntry),
                pageInfo = createPageInfo(1),
            ),
        )
        val viewerOwnerState = store.state.value.owners.getValue(92058L)

        store.apply(
            MediaListStoreChange.EntryDeleted(
                entryId = 83391288L,
                ownerUserId = 364951L,
                mediaId = 1535L,
                revision = 2L,
            ),
        )

        val deletedState = store.state.value
        assertNull(deletedState.entryForOwner(364951L, 1535L))
        assertTrue(deletedState.wasDeletedForOwner(364951L, 1535L, 83391288L))
        assertSame(viewerEntry, deletedState.entryForOwner(92058L, 1535L))
        assertFalse(deletedState.wasDeletedForOwner(92058L, 1535L, 41355734L))
        assertSame(viewerOwnerState, deletedState.owners.getValue(92058L))
        assertEquals(emptyList<Long>(), store.observeQuery(publicQuery).first().entries.map { it.id })
        assertEquals(listOf(41355734L), store.observeQuery(viewerQuery).first().entries.map { it.id })

        val replacement = publicEntry.copy(id = 83391289L, revision = 3L, progress = 8)
        store.apply(MediaListStoreChange.EntryUpserted(replacement))

        val restoredState = store.state.value
        assertSame(replacement, restoredState.entryForOwner(364951L, 1535L))
        assertFalse(restoredState.wasDeletedForOwner(364951L, 1535L, 83391288L))
        assertEquals(listOf(83391289L), store.observeQuery(publicQuery).first().entries.map { it.id })
    }

    @Test
    fun `a media deletion tombstone does not block a different entry with the same numeric id`() = runTest {
        val store = InMemoryMediaListStore()
        store.apply(
            MediaListStoreChange.CollectionLoaded(
                queryKey = currentAnimeQuery,
                ownerUserId = 1L,
                token = 1L,
                entries = emptyList(),
                pageInfo = createPageInfo(1),
            ),
        )

        store.apply(MediaListStoreChange.EntryDeleted(entryId = 10L, ownerUserId = 1L, mediaId = 100L, revision = 5L))
        val entry = createEntry(id = 100L, mediaId = 200L, status = "CURRENT", revision = 4L)
        store.apply(MediaListStoreChange.EntryUpserted(entry))

        assertEquals(entry, store.state.value.entriesById[100L])
        assertEquals(listOf(100L), store.observeQuery(currentAnimeQuery).first().entries.map { it.id })
    }

    @Test
    fun `all status read reconciles the same owners current query when entry becomes completed`() = runTest {
        val store = InMemoryMediaListStore()
        val allAnimeQuery = currentAnimeQuery.copy(statuses = emptySet())
        val currentEntry = createEntry(id = 10L, mediaId = 100L, status = "CURRENT", revision = 1L)
        val completedEntry = currentEntry.copy(status = "COMPLETED", revision = 2L, progress = 12)

        store.apply(
            MediaListStoreChange.CollectionLoaded(
                queryKey = currentAnimeQuery,
                ownerUserId = 1L,
                token = 1L,
                entries = listOf(currentEntry),
                pageInfo = createPageInfo(1),
            ),
        )
        store.apply(
            MediaListStoreChange.CollectionLoaded(
                queryKey = allAnimeQuery,
                ownerUserId = 1L,
                token = 1L,
                entries = listOf(completedEntry),
                pageInfo = createPageInfo(1),
            ),
        )

        assertEquals(emptyList<Long>(), store.state.value.queries.getValue(currentAnimeQuery).orderedEntryIds)
        assertEquals(listOf(10L), store.observeQuery(allAnimeQuery).first().entries.map { it.id })
        assertEquals("COMPLETED", store.observeQuery(allAnimeQuery).first().entries.single().status)
        assertEquals(12, store.observeQuery(allAnimeQuery).first().entries.single().progress)
    }

    @Test
    fun `collection read token stamps wire rows and protects newer records and deletions`() = runTest {
        val store = InMemoryMediaListStore()
        val query = currentAnimeQuery.copy(mediaType = null)
        val allAnimeQuery = query.copy(statuses = emptySet())
        val wireEntry = createWireEntry(id = 10L, mediaId = 100L, ownerUserId = 1L, progress = 7)

        store.apply(
            MediaListStoreChange.CollectionLoaded(
                queryKey = query,
                ownerUserId = 1L,
                token = 7L,
                entries = listOf(wireEntry),
                pageInfo = createPageInfo(1),
                ownerUserName = "actual-owner",
            ),
        )

        val committedRead = store.state.value.entriesById.getValue(10L)
        assertEquals(7L, committedRead.revision)
        assertEquals("actual-owner", committedRead.ownerUserName)

        store.apply(
            MediaListStoreChange.CollectionLoaded(
                queryKey = allAnimeQuery,
                ownerUserId = 1L,
                token = 6L,
                entries = listOf(wireEntry.copy(progress = 1)),
                pageInfo = createPageInfo(1),
                ownerUserName = "stale-owner",
            ),
        )

        assertSame(committedRead, store.state.value.entryForOwner(1L, 100L))
        assertEquals(7, store.observeQuery(allAnimeQuery).first().entries.single().progress)
        assertEquals("actual-owner", store.state.value.entryForOwner(1L, 100L)?.ownerUserName)

        store.apply(MediaListStoreChange.EntryDeleted(entryId = 10L, ownerUserId = 1L, mediaId = 100L, revision = 8L))
        store.apply(
            MediaListStoreChange.CollectionLoaded(
                queryKey = query,
                ownerUserId = 1L,
                token = 7L,
                entries = listOf(wireEntry.copy(progress = 3)),
                pageInfo = createPageInfo(1),
            ),
        )

        assertNull(store.state.value.entryForOwner(1L, 100L))
        assertTrue(store.state.value.wasDeletedForOwner(1L, 100L, 10L))
        assertTrue(store.observeQuery(query).first().entries.isEmpty())
    }

    @Test
    fun `owner entry id and status changes reconcile every query without a sort`() = runTest {
        val store = InMemoryMediaListStore()
        val allAnimeQuery = currentAnimeQuery.copy(statuses = emptySet(), sort = null)
        val currentEntry = createEntry(id = 10L, mediaId = 100L, status = "CURRENT", revision = 1L)
        val allEntry = currentEntry.copy(revision = 2L)
        val replacement = allEntry.copy(id = 11L, status = "COMPLETED", revision = 3L, progress = 12)

        store.apply(
            MediaListStoreChange.CollectionLoaded(
                queryKey = currentAnimeQuery,
                ownerUserId = 1L,
                token = 1L,
                entries = listOf(currentEntry),
                pageInfo = createPageInfo(1),
            ),
        )
        store.apply(
            MediaListStoreChange.CollectionLoaded(
                queryKey = allAnimeQuery,
                ownerUserId = 1L,
                token = 2L,
                entries = listOf(allEntry),
                pageInfo = createPageInfo(1),
            ),
        )

        store.apply(MediaListStoreChange.EntryUpserted(replacement))

        assertEquals(emptyList<Long>(), store.observeQuery(currentAnimeQuery).first().entries.map { it.id })
        assertEquals(listOf(11L), store.observeQuery(allAnimeQuery).first().entries.map { it.id })
        assertEquals("COMPLETED", store.observeQuery(allAnimeQuery).first().entries.single().status)
        assertSame(replacement, store.state.value.entryForOwner(1L, 100L))
    }

    @Test
    fun `page one refresh replaces old pages but preserves newer committed membership`() = runTest {
        val store = InMemoryMediaListStore()
        val query = currentAnimeQuery.copy(sort = null)
        val first = createEntry(id = 10L, mediaId = 100L, status = "CURRENT", revision = 1L)
        val second = createEntry(id = 11L, mediaId = 101L, status = "CURRENT", revision = 2L)
        val committedAfterRequest = createEntry(id = 12L, mediaId = 102L, status = "CURRENT", revision = 4L)

        store.apply(
            MediaListStoreChange.CollectionLoaded(
                queryKey = query,
                ownerUserId = 1L,
                token = 1L,
                entries = listOf(first),
                pageInfo = createPageInfo(1),
            ),
        )
        store.apply(
            MediaListStoreChange.CollectionLoaded(
                queryKey = query,
                ownerUserId = 1L,
                token = 2L,
                entries = listOf(second),
                pageInfo = createPageInfo(2),
            ),
        )
        store.apply(MediaListStoreChange.EntryUpserted(committedAfterRequest))
        store.apply(
            MediaListStoreChange.CollectionLoaded(
                queryKey = query,
                ownerUserId = 1L,
                token = 3L,
                entries = listOf(first.copy(revision = 3L)),
                pageInfo = createPageInfo(1),
            ),
        )

        val refreshSnapshot = store.state.value.queries.getValue(query)
        assertEquals(listOf(10L, 12L), refreshSnapshot.orderedEntryIds)
        assertEquals(setOf(1), refreshSnapshot.loadedPages)
        assertEquals(3L, refreshSnapshot.token)

        store.apply(
            MediaListStoreChange.CollectionLoaded(
                queryKey = query,
                ownerUserId = 1L,
                token = 2L,
                entries = listOf(second),
                pageInfo = createPageInfo(2),
            ),
        )

        assertEquals(listOf(10L, 12L), store.observeQuery(query).first().entries.map { it.id })
        assertEquals(setOf(1), store.state.value.queries.getValue(query).loadedPages)
    }

    @Test
    fun `query membership entry changing status removes from non matching queries`() = runTest {
        val store = InMemoryMediaListStore()
        val entry = createEntry(10L, 100L, "CURRENT", 1L)
        store.apply(
            MediaListStoreChange.CollectionLoaded(
                queryKey = currentAnimeQuery,
                ownerUserId = 1L,
                token = 1L,
                entries = listOf(entry),
                pageInfo = createPageInfo(1),
            ),
        )

        store.apply(MediaListStoreChange.EntryUpserted(entry.copy(status = "COMPLETED", revision = 2L)))

        val snapshot = store.state.value.queries.getValue(currentAnimeQuery)
        assertTrue(snapshot.orderedEntryIds.isEmpty())

        store.apply(MediaListStoreChange.EntryUpserted(entry.copy(status = "CURRENT", revision = 3L)))

        val restoredSnapshot = store.state.value.queries.getValue(currentAnimeQuery)
        assertEquals(listOf(10L), restoredSnapshot.orderedEntryIds)
    }

    @Test
    fun `entry update reorders added-time sorts using server timestamps`() = runTest {
        val store = InMemoryMediaListStore()
        val query = currentAnimeQuery.copy(sort = MediaListSort.ADDED_TIME_DESC)
        val first = createTimestampedEntry(id = 10L, mediaId = 100L, createdAt = 200L, updatedAt = 100L, revision = 1L)
        val second = createTimestampedEntry(id = 11L, mediaId = 101L, createdAt = 100L, updatedAt = 100L, revision = 1L)

        store.apply(
            MediaListStoreChange.CollectionLoaded(
                queryKey = query,
                ownerUserId = 1L,
                token = 1L,
                entries = listOf(first, second),
                pageInfo = createPageInfo(1),
            ),
        )

        store.apply(
            MediaListStoreChange.EntryUpserted(
                createTimestampedEntry(id = 11L, mediaId = 101L, createdAt = 100L, updatedAt = 100L, revision = 2L, progress = 6),
            ),
        )

        assertEquals(listOf(first.id, second.id), store.state.value.queries.getValue(query).orderedEntryIds)
    }

    @Test
    fun `entry update reorders updated-time sorts using server timestamps`() = runTest {
        val store = InMemoryMediaListStore()
        val query = currentAnimeQuery.copy(sort = MediaListSort.UPDATED_TIME_DESC)
        val first = createTimestampedEntry(id = 10L, mediaId = 100L, createdAt = 100L, updatedAt = 200L, revision = 1L)
        val second = createTimestampedEntry(id = 11L, mediaId = 101L, createdAt = 100L, updatedAt = 100L, revision = 1L)

        store.apply(
            MediaListStoreChange.CollectionLoaded(
                queryKey = query,
                ownerUserId = 1L,
                token = 1L,
                entries = listOf(first, second),
                pageInfo = createPageInfo(1),
            ),
        )

        store.apply(
            MediaListStoreChange.EntryUpserted(
                createTimestampedEntry(id = 11L, mediaId = 101L, createdAt = 100L, updatedAt = 300L, revision = 2L),
            ),
        )

        assertEquals(listOf(second.id, first.id), store.state.value.queries.getValue(query).orderedEntryIds)
    }

    @Test
    fun `entry update preserves API order for equal updated-time keys`() = runTest {
        val store = InMemoryMediaListStore()
        val query = currentAnimeQuery.copy(sort = MediaListSort.UPDATED_TIME_DESC)
        val first = createTimestampedEntry(id = 10L, mediaId = 100L, createdAt = 100L, updatedAt = 200L, revision = 1L)
        val second = createTimestampedEntry(id = 11L, mediaId = 101L, createdAt = 100L, updatedAt = 200L, revision = 1L)

        store.apply(
            MediaListStoreChange.CollectionLoaded(
                queryKey = query,
                ownerUserId = 1L,
                token = 1L,
                entries = listOf(first, second),
                pageInfo = createPageInfo(1),
            ),
        )

        store.apply(
            MediaListStoreChange.EntryUpserted(
                createTimestampedEntry(id = 11L, mediaId = 101L, createdAt = 100L, updatedAt = 200L, revision = 2L, progress = 6),
            ),
        )

        assertEquals(listOf(first.id, second.id), store.state.value.queries.getValue(query).orderedEntryIds)
    }

    private fun createTimestampedEntry(
        id: Long,
        mediaId: Long,
        createdAt: Long,
        updatedAt: Long,
        revision: Long,
        progress: Int = 5,
    ): MediaListRecord = aMediaList(id = id, mediaId = mediaId).apply {
        userId = 1L
        this.createdAt = createdAt
        this.updatedAt = updatedAt
        this.progress = progress
    }.toMediaListRecord(revision = revision)

    private fun createWireEntry(
        id: Long,
        mediaId: Long,
        ownerUserId: Long,
        progress: Int,
    ): MediaListRecord = MediaListCollectionData.MediaListCollectionListsEntries(
        advancedScores = null,
        completedAt = null,
        createdAt = null,
        customLists = null,
        hiddenFromStatusLists = false,
        id = id.toInt(),
        media = null,
        mediaId = mediaId.toInt(),
        notes = null,
        priority = 0,
        privateValue = false,
        progress = progress,
        progressVolumes = 0,
        repeat = 0,
        score = 8.0,
        startedAt = null,
        status = MediaListStatus.CURRENT,
        updatedAt = null,
        userId = ownerUserId.toInt(),
    ).toMediaListRecord()

    private fun createEntry(
        id: Long,
        mediaId: Long,
        status: String,
        revision: Long,
        progress: Int = 5,
        ownerUserId: Long = 1L,
    ): MediaListRecord = MediaListRecord(
        id = id,
        mediaId = mediaId,
        status = status,
        score = 8.0,
        scoreRaw = 80,
        progress = progress,
        progressVolumes = 0,
        repeat = 0,
        priority = 1,
        `private` = false,
        hiddenFromStatusLists = false,
        customLists = emptyList(),
        advancedScores = emptyMap(),
        notes = null,
        startedAt = null,
        completedAt = null,
        media = MediaSummaryRecord(
            id = mediaId,
            titleUserPreferred = "Title $mediaId",
            titleRomaji = "Title $mediaId",
            titleEnglish = null,
            titleOriginal = null,
            coverImage = null,
            type = "ANIME",
            episodes = 12,
            chapters = 0,
            volumes = 0,
            status = "RELEASING",
            siteUrl = null,
        ),
        revision = revision,
        ownerUserId = ownerUserId,
    )

    private fun createPageInfo(currentPage: Int): PageInfoRecord = PageInfoRecord(
        currentPage = currentPage,
        lastPage = 2,
        perPage = 10,
        total = 20,
        hasNextPage = currentPage < 2,
        hasPreviousPage = currentPage > 1,
    )
}
