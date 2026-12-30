package com.mxt.anitrend.domain.medialist.interactor

import com.mxt.anitrend.data.store.medialist.InMemoryMediaListStore
import com.mxt.anitrend.data.store.medialist.MediaListStoreChange
import com.mxt.anitrend.data.store.mutation.DefaultMutationExecutor
import com.mxt.anitrend.data.store.mutation.DefaultMutationRegistry
import com.mxt.anitrend.data.store.mutation.DefaultOperationIdGenerator
import com.mxt.anitrend.data.store.mutation.KeyedMutex
import com.mxt.anitrend.data.store.mutation.MutationResult
import com.mxt.anitrend.data.store.mutation.RequestSequence
import com.mxt.anitrend.data.store.mutation.SessionEpoch
import com.mxt.anitrend.data.store.mutation.SessionInvalidatedException
import com.mxt.anitrend.fixture.MediaListFixtures.aMediaListRecord
import com.mxt.anitrend.model.entity.anilist.User
import com.mxt.anitrend.model.entity.anilist.meta.DeleteState
import com.mxt.anitrend.repository.BrowseRepository
import com.mxt.anitrend.repository.UserRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.Mockito.verifyNoInteractions

@OptIn(ExperimentalCoroutinesApi::class)
class DeleteMediaListEntryInteractorTest {
    @Test
    fun `successful deletion records viewer absence without deleting another owners same media`() = runTest {
        val repository = mock(BrowseRepository::class.java)
        val userRepository = mock(UserRepository::class.java)
        doReturn(User().apply { id = 42L }).`when`(userRepository).cachedCurrentUser
        doReturn(Result.success(DeleteState(true))).`when`(repository).deleteMediaListEntry(
            id = 5L,
            ownerUserId = 42L,
            mediaId = 100L,
            commitToStore = false,
            revision = 1L,
        )
        val store = InMemoryMediaListStore()
        val publicEntry = aMediaListRecord(id = 88L, mediaId = 100L, ownerUserId = 84L)
        store.apply(MediaListStoreChange.EntryUpserted(publicEntry))
        val interactor = DeleteMediaListEntryInteractor(
            browseRepository = repository,
            mutationExecutor = DefaultMutationExecutor(applicationScope = backgroundScope, keyedMutex = KeyedMutex(backgroundScope), mutationRegistry = DefaultMutationRegistry(), operationIdGenerator = DefaultOperationIdGenerator(), sessionEpoch = SessionEpoch()),
            mediaListStore = store,
            requestSequence = RequestSequence(),
            userRepository = userRepository,
        )

        assertEquals(MutationResult.Success, interactor(entryId = 5L, mediaId = 100L))
        assertTrue(store.state.value.wasDeletedForOwner(42L, 100L, 5L))
        assertEquals(publicEntry, store.state.value.entryForOwner(84L, 100L))
        assertFalse(store.state.value.wasDeletedForOwner(84L, 100L, 88L))
    }

    @Test
    fun `missing authenticated owner rejects deletion before a remote request`() = runTest {
        val repository = mock(BrowseRepository::class.java)
        val store = InMemoryMediaListStore()
        val entry = aMediaListRecord(id = 5L)
        store.apply(MediaListStoreChange.EntryUpserted(entry))
        val interactor = DeleteMediaListEntryInteractor(
            browseRepository = repository,
            mutationExecutor = DefaultMutationExecutor(applicationScope = backgroundScope, keyedMutex = KeyedMutex(backgroundScope), mutationRegistry = DefaultMutationRegistry(), operationIdGenerator = DefaultOperationIdGenerator(), sessionEpoch = SessionEpoch()),
            mediaListStore = store,
            requestSequence = RequestSequence(),
            userRepository = mock(UserRepository::class.java),
        )

        assertTrue(interactor(entryId = 5L, mediaId = 100L) is MutationResult.Failure)
        verifyNoInteractions(repository)
        assertEquals(entry, store.state.value.entryForOwner(42L, 100L))
        assertFalse(store.state.value.wasDeletedForOwner(42L, 100L, 5L))
    }

    @Test
    fun `account invalidation during deletion cannot commit absence to the next session`() = runTest {
        val repository = mock(BrowseRepository::class.java)
        val userRepository = mock(UserRepository::class.java)
        doReturn(User().apply { id = 42L }).`when`(userRepository).cachedCurrentUser
        val session = SessionEpoch()
        doAnswer {
            session.bump()
            DeleteState(true)
        }.`when`(repository).deleteMediaListEntry(
            id = 5L,
            ownerUserId = 42L,
            mediaId = 100L,
            commitToStore = false,
            revision = 1L,
        )
        val store = InMemoryMediaListStore()
        val entry = aMediaListRecord(id = 5L)
        store.apply(MediaListStoreChange.EntryUpserted(entry))
        val interactor = DeleteMediaListEntryInteractor(
            browseRepository = repository,
            mutationExecutor = DefaultMutationExecutor(applicationScope = backgroundScope, keyedMutex = KeyedMutex(backgroundScope), mutationRegistry = DefaultMutationRegistry(), operationIdGenerator = DefaultOperationIdGenerator(), sessionEpoch = session),
            mediaListStore = store,
            requestSequence = RequestSequence(),
            userRepository = userRepository,
        )

        var invalidated = false
        try {
            interactor(entryId = 5L, mediaId = 100L)
        } catch (_: SessionInvalidatedException) {
            invalidated = true
        }
        assertTrue(invalidated)
        assertEquals(entry, store.state.value.entryForOwner(42L, 100L))
        assertFalse(store.state.value.wasDeletedForOwner(42L, 100L, 5L))
    }
}
