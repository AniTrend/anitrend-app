package com.mxt.anitrend.repository

import co.anitrend.retrofit.graphql.model.GraphQLData
import co.anitrend.retrofit.graphql.model.GraphQLResponse
import com.mxt.anitrend.data.store.medialist.InMemoryMediaListStore
import com.mxt.anitrend.data.store.medialist.MediaListStoreChange
import com.mxt.anitrend.domain.medialist.model.MediaListRecord
import com.mxt.anitrend.graphql.generated.DeleteMediaListEntry
import com.mxt.anitrend.graphql.generated.DeleteMediaListEntryData
import com.mxt.anitrend.graphql.generated.MediaListStatus
import com.mxt.anitrend.graphql.generated.SaveMediaListEntry
import com.mxt.anitrend.graphql.generated.SaveMediaListEntryData
import com.mxt.anitrend.graphql.generated.ScoreFormat
import com.mxt.anitrend.model.api.retro.anilist.BrowseService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class BrowseMediaListMutationRepositoryTest {
    private val testDispatcher = UnconfinedTestDispatcher()
    private val service = mock(BrowseService::class.java)

    @Test
    fun `default save commit stores the owner from the server response`() = runTest {
        val mediaListStore = InMemoryMediaListStore()
        val repository = BrowseRepository(
            browseService = service,
            ioDispatcher = testDispatcher,
            mediaListStore = mediaListStore,
        )
        val request = SaveMediaListEntry.request(
            id = null,
            mediaId = 1535,
            status = MediaListStatus.CURRENT,
            scoreRaw = null,
            score = null,
            progress = null,
            progressVolumes = null,
            repeat = null,
            priority = null,
            privateValue = false,
            hiddenFromStatusLists = false,
            customLists = null,
            advancedScores = null,
            notes = null,
            scoreFormat = ScoreFormat.POINT_100,
            startedAt = null,
            completedAt = null,
        )
        `when`(service.saveMediaListEntry(request)).thenReturn(
            Response.success(
                GraphQLResponse(
                    data = GraphQLData.Present(saveData(ownerUserId = 42)),
                    errors = emptyList(),
                ),
            ),
        )

        val result = repository.saveMediaListEntry(
            mediaId = 1535L,
            status = MediaListStatus.CURRENT,
            revision = 11L,
        )

        assertTrue(result.isSuccess)
        assertEquals(42L, result.getOrThrow().userId)
        val canonical = mediaListStore.state.value.entryForOwner(ownerUserId = 42L, mediaId = 1535L)
        assertEquals(41355734L, canonical?.id)
        assertEquals(42L, canonical?.ownerUserId)
    }

    @Test
    fun `delete commit removes only the entry for the supplied owner`() = runTest {
        val mediaListStore = InMemoryMediaListStore()
        mediaListStore.apply(MediaListStoreChange.EntryUpserted(entry(id = 83391288L, ownerUserId = 364951L, score = 7.0)))
        mediaListStore.apply(MediaListStoreChange.EntryUpserted(entry(id = 41355734L, ownerUserId = 41355734L, score = 6.0)))
        val repository = BrowseRepository(
            browseService = service,
            ioDispatcher = testDispatcher,
            mediaListStore = mediaListStore,
        )
        val request = DeleteMediaListEntry.request(id = 83391288)
        `when`(service.deleteMediaListEntry(request)).thenReturn(
            Response.success(
                GraphQLResponse(
                    data = GraphQLData.Present(
                        DeleteMediaListEntryData(
                            deleteMediaListEntry = DeleteMediaListEntryData.DeleteMediaListEntry(deleted = true),
                        ),
                    ),
                    errors = emptyList(),
                ),
            ),
        )

        val result = repository.deleteMediaListEntry(
            id = 83391288L,
            ownerUserId = 364951L,
            mediaId = 1535L,
            revision = 2L,
        )

        assertTrue(result.isSuccess)
        assertTrue(result.getOrThrow().isDeleted)
        assertNull(mediaListStore.state.value.entryForOwner(ownerUserId = 364951L, mediaId = 1535L))
        val viewerEntry = mediaListStore.state.value.entryForOwner(ownerUserId = 41355734L, mediaId = 1535L)
        assertEquals(41355734L, viewerEntry?.id)
        assertEquals(6.0, viewerEntry?.score ?: 0.0, 0.0)
        assertFalse(mediaListStore.state.value.wasDeletedForOwner(ownerUserId = 41355734L, mediaId = 1535L))
    }

    @Test
    fun `delete without a known media ID does not infer another owner entry`() = runTest {
        val mediaListStore = InMemoryMediaListStore()
        mediaListStore.apply(MediaListStoreChange.EntryUpserted(entry(id = 83391288L, ownerUserId = 41355734L, score = 6.0)))
        val repository = BrowseRepository(
            browseService = service,
            ioDispatcher = testDispatcher,
            mediaListStore = mediaListStore,
        )
        val request = DeleteMediaListEntry.request(id = 83391288)
        `when`(service.deleteMediaListEntry(request)).thenReturn(
            Response.success(
                GraphQLResponse(
                    data = GraphQLData.Present(
                        DeleteMediaListEntryData(
                            deleteMediaListEntry = DeleteMediaListEntryData.DeleteMediaListEntry(deleted = true),
                        ),
                    ),
                    errors = emptyList(),
                ),
            ),
        )

        val result = repository.deleteMediaListEntry(
            id = 83391288L,
            ownerUserId = 364951L,
            revision = 2L,
        )

        assertTrue(result.isSuccess)
        assertFalse(mediaListStore.state.value.wasDeletedForOwner(ownerUserId = 364951L, mediaId = 1535L))
        assertEquals(83391288L, mediaListStore.state.value.entryForOwner(ownerUserId = 41355734L, mediaId = 1535L)?.id)
    }

    private fun saveData(ownerUserId: Int): SaveMediaListEntryData = SaveMediaListEntryData(
        saveMediaListEntry = SaveMediaListEntryData.SaveMediaListEntry(
            advancedScores = null,
            completedAt = null,
            createdAt = null,
            customLists = null,
            hiddenFromStatusLists = null,
            id = 41355734,
            media = null,
            mediaId = 1535,
            notes = null,
            priority = null,
            privateValue = null,
            progress = null,
            progressVolumes = null,
            repeat = null,
            score = 6.0,
            startedAt = null,
            status = MediaListStatus.CURRENT,
            updatedAt = null,
            userId = ownerUserId,
        ),
    )

    private fun entry(
        id: Long,
        ownerUserId: Long,
        score: Double,
    ): MediaListRecord = MediaListRecord(
        id = id,
        mediaId = 1535L,
        status = "CURRENT",
        score = score,
        scoreRaw = null,
        progress = 0,
        progressVolumes = 0,
        repeat = 0,
        priority = 0,
        private = false,
        hiddenFromStatusLists = false,
        customLists = emptyList(),
        advancedScores = emptyMap(),
        notes = null,
        startedAt = null,
        completedAt = null,
        media = null,
        revision = 1L,
        ownerUserId = ownerUserId,
        ownerUserName = null,
    )
}
