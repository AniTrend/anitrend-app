package com.mxt.anitrend.viewmodel

import com.mxt.anitrend.data.mapper.toMediaListRecord
import com.mxt.anitrend.data.store.medialist.InMemoryMediaListStore
import com.mxt.anitrend.data.store.medialist.MediaListQueryKey
import com.mxt.anitrend.data.store.medialist.MediaListStoreChange
import com.mxt.anitrend.data.store.mutation.DefaultMutationRegistry
import com.mxt.anitrend.data.store.mutation.OperationKey
import com.mxt.anitrend.data.store.mutation.RequestSequence
import com.mxt.anitrend.domain.medialist.model.MediaListCollectionPageResult
import com.mxt.anitrend.domain.model.buildIncrementMediaProgressCommand
import com.mxt.anitrend.fixture.MediaListFixtures.aMediaList
import com.mxt.anitrend.fixture.MediaListFixtures.anAiringMediaBase
import com.mxt.anitrend.graphql.generated.MediaListSort
import com.mxt.anitrend.graphql.generated.MediaListStatus
import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.graphql.generated.ScoreFormat
import com.mxt.anitrend.model.api.retro.anilist.BrowseService
import com.mxt.anitrend.model.entity.anilist.MediaList
import com.mxt.anitrend.model.entity.anilist.meta.MediaTitle
import com.mxt.anitrend.repository.BrowseRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.Mockito.spy
import org.mockito.Mockito.verify

@OptIn(ExperimentalCoroutinesApi::class)
class AiringListViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var browseRepository: BrowseRepository
    private lateinit var mediaListStore: InMemoryMediaListStore

    private val queryKey = MediaListQueryKey(
        userId = 10L,
        userName = null,
        mediaType = MediaType.ANIME,
        statuses = setOf(MediaListStatus.CURRENT),
        sort = MediaListSort.UPDATED_TIME_DESC,
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        mediaListStore = InMemoryMediaListStore()
        browseRepository = spy(BrowseRepository(mock(BrowseService::class.java), testDispatcher, mediaListStore))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `initial state is Loading`() = runTest(testDispatcher) {
        val vm = AiringListViewModel(
            browseRepository = browseRepository,
            mediaListStore = mediaListStore,
            mutationRegistry = DefaultMutationRegistry(),
            requestSequence = RequestSequence(),
        )

        assertTrue(vm.state.value is AiringListViewModel.UiState.Loading)
    }

    @Test
    fun `load emits store-backed airing items`() = runTest(testDispatcher) {
        val entry = aMediaList(
            id = 1,
            userId = 10L,
            mediaId = 100,
            progress = 7,
            media = anAiringMediaBase(id = 100L).apply {
                title = MediaTitle(null, "English Title", "Original Title", "Preferred Title")
            },
        )
        doReturn(Result.success(collectionResult(entry)))
            .`when`(browseRepository)
            .getMediaListCollection(
                userId = 10L,
                type = MediaType.ANIME,
                forceSingleCompletedList = true,
                sort = listOf(MediaListSort.UPDATED_TIME_DESC),
                statusIn = listOf(MediaListStatus.CURRENT),
                scoreFormat = ScoreFormat.POINT_10,
                commitToStore = true,
                queryKey = queryKey,
                readToken = 1L,
            )

        val vm = AiringListViewModel(
            browseRepository = browseRepository,
            mediaListStore = mediaListStore,
            mutationRegistry = DefaultMutationRegistry(),
            requestSequence = RequestSequence(),
        )
        val collector = backgroundScope.launch { vm.state.collect {} }
        val displayItemsCollector = backgroundScope.launch { vm.display.collect {} }

        vm.load(
            type = MediaType.ANIME,
            userId = 10,
            sort = MediaListSort.UPDATED_TIME_DESC.name,
            statusIn = MediaListStatus.CURRENT.name,
            scoreFormat = ScoreFormat.POINT_10,
        )
        mediaListStore.apply(
            MediaListStoreChange.CollectionLoaded(
                queryKey = queryKey,
                ownerUserId = 10L,
                token = 1L,
                entries = listOf(entry.toMediaListRecord(revision = 1L)),
                pageInfo = null,
            ),
        )
        advanceUntilIdle()

        val state = vm.state.value as AiringListViewModel.UiState.Success
        assertEquals(1, state.entries.size)
        assertEquals(7, state.entries.single().progress)
        assertEquals(7, state.renderedItems.single().progress)
        assertEquals(ScoreFormat.POINT_10.name, vm.display.value?.scoreFormat)
        vm.onSearchQueryChanged("  english TITLE  ")
        advanceUntilIdle()
        assertEquals(listOf(100L), vm.display.value?.rows.orEmpty().map { it.mediaId })
        vm.onSearchQueryChanged("original title")
        advanceUntilIdle()
        assertEquals(listOf(100L), vm.display.value?.rows.orEmpty().map { it.mediaId })
        vm.onSearchQueryChanged("no matching title")
        advanceUntilIdle()
        assertTrue(vm.display.value?.rows.orEmpty().isEmpty())
        assertEquals(1, (vm.state.value as AiringListViewModel.UiState.Success).renderedItems.size)
        verify(browseRepository).getMediaListCollection(
            userId = 10L,
            type = MediaType.ANIME,
            forceSingleCompletedList = true,
            sort = listOf(MediaListSort.UPDATED_TIME_DESC),
            statusIn = listOf(MediaListStatus.CURRENT),
            scoreFormat = ScoreFormat.POINT_10,
            commitToStore = true,
            queryKey = queryKey,
            readToken = 1L,
        )
        collector.cancel()
        displayItemsCollector.cancel()
    }

    @Test
    fun `store upsert and delete update airing state without repository mutation events`() = runTest(testDispatcher) {
        val entry = aMediaList(
            id = 1,
            userId = 10L,
            mediaId = 100,
            progress = 4,
            media = anAiringMediaBase(id = 100L),
        )
        doReturn(Result.success(collectionResult(entry)))
            .`when`(browseRepository)
            .getMediaListCollection(
                userId = 10L,
                type = MediaType.ANIME,
                forceSingleCompletedList = true,
                sort = listOf(MediaListSort.UPDATED_TIME_DESC),
                statusIn = listOf(MediaListStatus.CURRENT),
                scoreFormat = ScoreFormat.POINT_100,
                commitToStore = true,
                queryKey = queryKey,
                readToken = 1L,
            )

        val vm = AiringListViewModel(
            browseRepository = browseRepository,
            mediaListStore = mediaListStore,
            mutationRegistry = DefaultMutationRegistry(),
            requestSequence = RequestSequence(),
        )
        val collector = backgroundScope.launch { vm.state.collect {} }

        vm.load(
            type = MediaType.ANIME,
            userId = 10,
            sort = MediaListSort.UPDATED_TIME_DESC.name,
            statusIn = MediaListStatus.CURRENT.name,
            scoreFormat = null,
        )
        mediaListStore.apply(
            MediaListStoreChange.CollectionLoaded(
                ownerUserId = 10L,
                queryKey = queryKey,
                token = 1L,
                entries = listOf(entry.toMediaListRecord(revision = 1L)),
                pageInfo = null,
            ),
        )
        mediaListStore.apply(
            MediaListStoreChange.EntryUpserted(
                aMediaList(
                    id = 1,
                    userId = 10L,
                    mediaId = 100,
                    progress = 8,
                    media = anAiringMediaBase(id = 100L),
                ).toMediaListRecord(revision = 2L),
            ),
        )
        advanceUntilIdle()

        var state = vm.state.value as AiringListViewModel.UiState.Success
        assertEquals(8, state.entries.single().progress)

        mediaListStore.apply(
            MediaListStoreChange.EntryDeleted(
                ownerUserId = 10L,
                entryId = 1L,
                mediaId = 100L,
                revision = 3L,
            ),
        )
        advanceUntilIdle()

        state = vm.state.value as AiringListViewModel.UiState.Success
        assertTrue(state.entries.isEmpty())
        assertTrue(state.isEmpty)
        collector.cancel()
    }

    @Test
    fun `load emits Error from repository failure`() = runTest(testDispatcher) {
        doReturn(Result.failure<MediaListCollectionPageResult>(RuntimeException("Airing failed")))
            .`when`(browseRepository)
            .getMediaListCollection(
                userId = 10L,
                type = MediaType.ANIME,
                forceSingleCompletedList = true,
                sort = null,
                statusIn = null,
                scoreFormat = ScoreFormat.POINT_100,
                commitToStore = true,
                queryKey = MediaListQueryKey(
                    userId = 10L,
                    userName = null,
                    mediaType = MediaType.ANIME,
                    statuses = emptySet(),
                    sort = null,
                ),
                readToken = 1L,
            )

        val vm = AiringListViewModel(
            browseRepository = browseRepository,
            mediaListStore = mediaListStore,
            mutationRegistry = DefaultMutationRegistry(),
            requestSequence = RequestSequence(),
        )
        val collector = backgroundScope.launch { vm.state.collect {} }

        vm.load(type = MediaType.ANIME, userId = 10, sort = null, statusIn = null, scoreFormat = null)
        advanceUntilIdle()

        val state = vm.state.value as AiringListViewModel.UiState.Error
        assertEquals("Airing failed", state.message)
        collector.cancel()
    }

    @Test
    fun `airing entry resolves from success state and builds increment command`() = runTest(testDispatcher) {
        val entry = aMediaList(
            id = 1,
            userId = 10L,
            mediaId = 100,
            progress = 7,
            media = anAiringMediaBase(id = 100L),
        )
        doReturn(Result.success(collectionResult(entry)))
            .`when`(browseRepository)
            .getMediaListCollection(
                userId = 10L,
                type = MediaType.ANIME,
                forceSingleCompletedList = true,
                sort = listOf(MediaListSort.UPDATED_TIME_DESC),
                statusIn = listOf(MediaListStatus.CURRENT),
                scoreFormat = ScoreFormat.POINT_100,
                commitToStore = true,
                queryKey = queryKey,
                readToken = 1L,
            )

        val vm = AiringListViewModel(
            browseRepository = browseRepository,
            mediaListStore = mediaListStore,
            mutationRegistry = DefaultMutationRegistry(),
            requestSequence = RequestSequence(),
        )
        val collector = backgroundScope.launch { vm.state.collect {} }

        vm.load(
            type = MediaType.ANIME,
            userId = 10,
            sort = MediaListSort.UPDATED_TIME_DESC.name,
            statusIn = MediaListStatus.CURRENT.name,
            scoreFormat = null,
        )
        mediaListStore.apply(
            MediaListStoreChange.CollectionLoaded(
                queryKey = queryKey,
                ownerUserId = 10L,
                token = 1L,
                entries = listOf(entry.toMediaListRecord(revision = 1L)),
                pageInfo = null,
            ),
        )
        advanceUntilIdle()

        val state = vm.state.value as AiringListViewModel.UiState.Success
        val item = state.renderedItems.single()
        // Mirrors the Airing fragment increment resolution against the ViewModel state.
        val resolved = state.entries.firstOrNull { record ->
            record.id == item.id || record.mediaId == item.mediaId
        }
        assertNotNull(resolved)
        val command = buildIncrementMediaProgressCommand(resolved!!)
        assertEquals(7, command.currentProgress)
        assertEquals(8, command.requestedProgress)
        assertEquals(100L, command.mediaId)
        assertEquals(1, command.id)
        collector.cancel()
    }

    @Test
    fun `increment pending remains observable in rendered state`() = runTest(testDispatcher) {
        val entry = aMediaList(
            id = 1,
            userId = 10L,
            mediaId = 100,
            progress = 7,
            media = anAiringMediaBase(id = 100L),
        )
        doReturn(Result.success(collectionResult(entry)))
            .`when`(browseRepository)
            .getMediaListCollection(
                userId = 10L,
                type = MediaType.ANIME,
                forceSingleCompletedList = true,
                sort = listOf(MediaListSort.UPDATED_TIME_DESC),
                statusIn = listOf(MediaListStatus.CURRENT),
                scoreFormat = ScoreFormat.POINT_100,
                commitToStore = true,
                queryKey = queryKey,
                readToken = 1L,
            )

        val mutationRegistry = DefaultMutationRegistry()
        val vm = AiringListViewModel(
            browseRepository = browseRepository,
            mediaListStore = mediaListStore,
            mutationRegistry = mutationRegistry,
            requestSequence = RequestSequence(),
        )
        val collector = backgroundScope.launch { vm.state.collect {} }

        vm.load(
            type = MediaType.ANIME,
            userId = 10,
            sort = MediaListSort.UPDATED_TIME_DESC.name,
            statusIn = MediaListStatus.CURRENT.name,
            scoreFormat = null,
        )
        mediaListStore.apply(
            MediaListStoreChange.CollectionLoaded(
                ownerUserId = 10L,
                queryKey = queryKey,
                token = 1L,
                entries = listOf(entry.toMediaListRecord(revision = 1L)),
                pageInfo = null,
            ),
        )
        advanceUntilIdle()

        var state = vm.state.value as AiringListViewModel.UiState.Success
        assertFalse(state.renderedItems.single().isIncrementPending)

        mutationRegistry.markRunning(OperationKey.mediaListIncrementProgress(100L), "op-1")
        advanceUntilIdle()

        state = vm.state.value as AiringListViewModel.UiState.Success
        assertTrue(state.renderedItems.single().isIncrementPending)
        collector.cancel()
    }

    private fun collectionResult(vararg entries: MediaList): MediaListCollectionPageResult = MediaListCollectionPageResult(
        entries = entries.map { it.toMediaListRecord(revision = 1L) },
        ownerUserId = 10L,
    )
}
