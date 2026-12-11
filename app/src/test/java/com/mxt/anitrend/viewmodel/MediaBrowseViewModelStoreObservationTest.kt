package com.mxt.anitrend.viewmodel

import com.mxt.anitrend.data.mapper.toMediaListRecord
import com.mxt.anitrend.data.store.medialist.InMemoryMediaListStore
import com.mxt.anitrend.data.store.medialist.MediaListStoreChange
import com.mxt.anitrend.fixture.MediaListFixtures.aMediaList
import com.mxt.anitrend.fixture.MediaListFixtures.aMediaListRecord
import com.mxt.anitrend.fixture.MediaListFixtures.anAnimeMediaBase
import com.mxt.anitrend.graphql.generated.MediaSeason
import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.model.entity.anilist.meta.MediaTitle
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.model.entity.container.body.PageContainer
import com.mxt.anitrend.repository.BaseRepository
import com.mxt.anitrend.repository.BrowseRepository
import com.mxt.anitrend.repository.UserRepository
import com.mxt.anitrend.model.entity.anilist.User
import com.mxt.anitrend.util.KeyUtil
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify

/**
 * Pins the complete-snapshot contract that [MediaBrowseFragment] renders.
 *
 * Every browse success carries the full accumulated, deduplicated snapshot,
 * including store recombinations. The Compose host replaces its rows for each
 * success, so these tests pin the ViewModel contract for page one, page two, and
 * store recombination. Android UI row and routed-host behavior is covered by the
 * instrumentation suite.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MediaBrowseViewModelStoreObservationTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var baseRepository: BaseRepository
    private lateinit var browseRepository: BrowseRepository
    private lateinit var mediaListStore: InMemoryMediaListStore
    private lateinit var userRepository: UserRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        baseRepository = mock(BaseRepository::class.java)
        browseRepository = mock(BrowseRepository::class.java)
        mediaListStore = InMemoryMediaListStore()
        userRepository = mock(UserRepository::class.java)
        doReturn(User().apply { id = 42L }).`when`(userRepository).cachedCurrentUser
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `loaded media uses media list entry from store`() = runTest(testDispatcher) {
        val media = anAnimeMediaBase(id = 100L)
        val entry = aMediaList(id = 1L, mediaId = 100L, progress = 7, media = media)
        doReturn(Result.success(pageContainer(media))).`when`(browseRepository).getMediaBrowse(
            id = null,
            page = 1,
            perPage = 50,
            seasonYear = null,
            type = MediaType.ANIME,
            format = null,
            startDateLike = null,
            endDateLike = null,
            season = null,
            genres = null,
            genresExclude = null,
            isAdult = false,
            sort = null,
            onList = null,
            status = null,
            tags = null,
            tagsExclude = null,
        )
        mediaListStore.apply(
            MediaListStoreChange.EntryUpserted(
                entry.toMediaListRecord(revision = 1L, ownerUserName = "max"),
            ),
        )

        val viewModel = MediaBrowseViewModel(
            baseRepository = baseRepository,
            browseRepository = browseRepository,
            mediaListStore = mediaListStore,
            userRepository = userRepository,
            ioDispatcher = testDispatcher,
        )
        val collector = backgroundScope.launch { viewModel.state.collect {} }

        viewModel.load(
            type = MediaType.ANIME,
            page = 1,
            pageLimit = 50,
            season = null,
            sort = null,
            isAdult = false,
            format = null,
            seasonYear = null,
            startDateLike = null,
            status = null,
            genres = emptyList(),
            tags = emptyList(),
        )
        advanceUntilIdle()

        val state = viewModel.state.value as MediaBrowseViewModel.UiState.Success
        assertEquals(7, state.content.pageData.single().mediaListEntry?.progress)
        verify(browseRepository).getMediaBrowse(
            id = null,
            page = 1,
            perPage = 50,
            seasonYear = null,
            type = MediaType.ANIME,
            format = null,
            startDateLike = null,
            endDateLike = null,
            season = null,
            genres = null,
            genresExclude = null,
            isAdult = false,
            sort = null,
            onList = null,
            status = null,
            tags = null,
            tagsExclude = null,
        )
        collector.cancel()
    }

    @Test
    fun `store entry updates are reflected in browse state`() = runTest(testDispatcher) {
        val media = anAnimeMediaBase(id = 100L)
        doReturn(Result.success(pageContainer(media))).`when`(browseRepository).getMediaBrowse(
            id = null,
            page = 1,
            perPage = 50,
            seasonYear = null,
            type = MediaType.ANIME,
            format = null,
            startDateLike = null,
            endDateLike = null,
            season = null,
            genres = null,
            genresExclude = null,
            isAdult = false,
            sort = null,
            onList = null,
            status = null,
            tags = null,
            tagsExclude = null,
        )

        val viewModel = MediaBrowseViewModel(
            baseRepository = baseRepository,
            browseRepository = browseRepository,
            mediaListStore = mediaListStore,
            userRepository = userRepository,
            ioDispatcher = testDispatcher,
        )
        val collector = backgroundScope.launch { viewModel.state.collect {} }

        viewModel.load(
            type = MediaType.ANIME,
            page = 1,
            pageLimit = 50,
            season = null,
            sort = null,
            isAdult = false,
            format = null,
            seasonYear = null,
            startDateLike = null,
            status = null,
            genres = emptyList(),
            tags = emptyList(),
        )
        advanceUntilIdle()

        var state = viewModel.state.value as MediaBrowseViewModel.UiState.Success
        assertNull(state.content.pageData.single().mediaListEntry)

        mediaListStore.apply(
            MediaListStoreChange.EntryUpserted(
                aMediaList(id = 1L, mediaId = 100L, progress = 11, media = media).toMediaListRecord(
                    revision = 2L,
                    ownerUserName = "max",
                ),
            ),
        )
        advanceUntilIdle()

        state = viewModel.state.value as MediaBrowseViewModel.UiState.Success
        assertEquals(11, state.content.pageData.single().mediaListEntry?.progress)
        collector.cancel()
    }

    @Test
    fun `public owner cache never replaces the viewer browse entry`() = runTest(testDispatcher) {
        val media = anAnimeMediaBase(id = 100L).apply {
            mediaListEntry = aMediaList(id = 5L, mediaId = 100L, status = KeyUtil.CURRENT, progress = 4)
        }
        stubBrowsePage(page = 1, media)
        mediaListStore.apply(
            MediaListStoreChange.EntryUpserted(
                aMediaListRecord(id = 88L, mediaId = 100L, status = KeyUtil.PLANNING, progress = 99)
                    .copy(ownerUserId = 84L, ownerUserName = "public-owner"),
            ),
        )
        val viewModel = MediaBrowseViewModel(
            baseRepository = baseRepository,
            browseRepository = browseRepository,
            mediaListStore = mediaListStore,
            userRepository = userRepository,
            ioDispatcher = testDispatcher,
        )
        val collector = backgroundScope.launch { viewModel.state.collect {} }

        loadBrowsePage(viewModel, page = 1)
        advanceUntilIdle()

        val entry = (viewModel.state.value as MediaBrowseViewModel.UiState.Success).content.pageData.single().mediaListEntry
        assertEquals(5L, entry?.id)
        assertEquals(KeyUtil.CURRENT, entry?.status)
        assertEquals(4, entry?.progress)
        assertEquals(84L, mediaListStore.state.value.entriesById.getValue(88L).ownerUserId)
        collector.cancel()
    }

    @Test
    fun `committed deletion clears an initial viewer browse entry without a full canonical record`() = runTest(testDispatcher) {
        val media = anAnimeMediaBase(id = 100L).apply {
            mediaListEntry = aMediaList(id = 5L, mediaId = 100L, status = KeyUtil.CURRENT, progress = 4)
        }
        stubBrowsePage(page = 1, media)
        val viewModel = MediaBrowseViewModel(
            baseRepository = baseRepository,
            browseRepository = browseRepository,
            mediaListStore = mediaListStore,
            userRepository = userRepository,
            ioDispatcher = testDispatcher,
        )
        val collector = backgroundScope.launch { viewModel.state.collect {} }
        loadBrowsePage(viewModel, page = 1)
        advanceUntilIdle()
        assertEquals(
            5L,
            (viewModel.state.value as MediaBrowseViewModel.UiState.Success).content.pageData.single().mediaListEntry?.id,
        )

        mediaListStore.apply(MediaListStoreChange.EntryDeleted(entryId = 5L, ownerUserId = 42L, mediaId = 100L, revision = 2L))
        advanceUntilIdle()

        assertNull((viewModel.state.value as MediaBrowseViewModel.UiState.Success).content.pageData.single().mediaListEntry)
        collector.cancel()
    }

    @Test
    fun `never loaded idle state emits Loading instead of an empty Success`() = runTest(testDispatcher) {
        val viewModel = MediaBrowseViewModel(
            baseRepository = baseRepository,
            browseRepository = browseRepository,
            mediaListStore = mediaListStore,
            userRepository = userRepository,
            ioDispatcher = testDispatcher,
        )
        val collector = backgroundScope.launch { viewModel.state.collect {} }
        advanceUntilIdle()

        assertTrue(
            "Idle never-loaded state must stay Loading, not Success(empty)",
            viewModel.state.value is MediaBrowseViewModel.UiState.Loading,
        )
        collector.cancel()
    }

    @Test
    fun `genuine empty successful response emits Success with empty content`() = runTest(testDispatcher) {
        doReturn(Result.success(pageContainer())).`when`(browseRepository).getMediaBrowse(
            id = null,
            page = 1,
            perPage = 50,
            seasonYear = null,
            type = MediaType.ANIME,
            format = null,
            startDateLike = null,
            endDateLike = null,
            season = null,
            genres = null,
            genresExclude = null,
            isAdult = false,
            sort = null,
            onList = null,
            status = null,
            tags = null,
            tagsExclude = null,
        )

        val viewModel = MediaBrowseViewModel(
            baseRepository = baseRepository,
            browseRepository = browseRepository,
            mediaListStore = mediaListStore,
            userRepository = userRepository,
            ioDispatcher = testDispatcher,
        )
        val collector = backgroundScope.launch { viewModel.state.collect {} }

        viewModel.load(
            type = MediaType.ANIME,
            page = 1,
            pageLimit = 50,
            season = null,
            sort = null,
            isAdult = false,
            format = null,
            seasonYear = null,
            startDateLike = null,
            status = null,
            genres = emptyList(),
            tags = emptyList(),
        )
        advanceUntilIdle()

        val state = viewModel.state.value as MediaBrowseViewModel.UiState.Success
        assertTrue("First successful empty response must surface as an empty Success", state.content.pageData.isEmpty())
        collector.cancel()
    }

    @Test
    fun `success content is the complete deduplicated snapshot after page two`() = runTest(testDispatcher) {
        val pageOneMedia = anAnimeMediaBase(id = 100L)
        val pageTwoMedia = anAnimeMediaBase(id = 200L)
        stubBrowsePage(page = 1, pageOneMedia)
        // Page two overlaps page one: the backend may re-return previously seen items.
        stubBrowsePage(page = 2, pageOneMedia, pageTwoMedia)

        val viewModel = MediaBrowseViewModel(
            baseRepository = baseRepository,
            browseRepository = browseRepository,
            mediaListStore = mediaListStore,
            userRepository = userRepository,
            ioDispatcher = testDispatcher,
        )
        val collector = backgroundScope.launch { viewModel.state.collect {} }

        loadBrowsePage(viewModel, page = 1)
        advanceUntilIdle()
        var state = viewModel.state.value as MediaBrowseViewModel.UiState.Success
        assertEquals(listOf(100L), state.content.pageData.map { it.id })

        loadBrowsePage(viewModel, page = 2)
        advanceUntilIdle()
        state = viewModel.state.value as MediaBrowseViewModel.UiState.Success
        assertEquals(
            "Success must carry the complete page one plus page two snapshot, deduplicated",
            listOf(100L, 200L),
            state.content.pageData.map { it.id },
        )
        collector.cancel()
    }

    @Test
    fun `store recombination keeps the complete multi page snapshot`() = runTest(testDispatcher) {
        val pageOneMedia = anAnimeMediaBase(id = 100L)
        val pageTwoMedia = anAnimeMediaBase(id = 200L)
        stubBrowsePage(page = 1, pageOneMedia)
        stubBrowsePage(page = 2, pageTwoMedia)

        val viewModel = MediaBrowseViewModel(
            baseRepository = baseRepository,
            browseRepository = browseRepository,
            mediaListStore = mediaListStore,
            userRepository = userRepository,
            ioDispatcher = testDispatcher,
        )
        val collector = backgroundScope.launch { viewModel.state.collect {} }

        loadBrowsePage(viewModel, page = 1)
        advanceUntilIdle()
        loadBrowsePage(viewModel, page = 2)
        advanceUntilIdle()

        mediaListStore.apply(
            MediaListStoreChange.EntryUpserted(
                aMediaList(id = 1L, mediaId = 100L, progress = 11, media = pageOneMedia)
                    .toMediaListRecord(revision = 2L, ownerUserName = "max"),
            ),
        )
        advanceUntilIdle()

        val state = viewModel.state.value as MediaBrowseViewModel.UiState.Success
        assertEquals(
            "Recombination must re-emit the full snapshot, not a single page",
            listOf(100L, 200L),
            state.content.pageData.map { it.id },
        )
        assertEquals(11, state.content.pageData.first { it.id == 100L }.mediaListEntry?.progress)
        collector.cancel()
    }

    @Test
    fun `seasonal anime query forwards the selected season and associated year`() = runTest(testDispatcher) {
        stubBrowseRequest(
            type = MediaType.ANIME,
            season = MediaSeason.WINTER,
            seasonYear = 2026,
            startDateLike = null,
        )
        val viewModel = MediaBrowseViewModel(
            baseRepository = baseRepository,
            browseRepository = browseRepository,
            mediaListStore = mediaListStore,
            userRepository = userRepository,
            ioDispatcher = testDispatcher,
        )
        val collector = backgroundScope.launch { viewModel.state.collect {} }

        viewModel.load(
            type = MediaType.ANIME,
            page = 1,
            pageLimit = 50,
            season = KeyUtil.WINTER,
            sort = null,
            isAdult = false,
            format = null,
            seasonYear = 2026,
            startDateLike = null,
            status = null,
            genres = emptyList(),
            tags = emptyList(),
        )
        advanceUntilIdle()

        verify(browseRepository).getMediaBrowse(
            id = null,
            page = 1,
            perPage = 50,
            seasonYear = 2026,
            type = MediaType.ANIME,
            format = null,
            startDateLike = null,
            endDateLike = null,
            season = MediaSeason.WINTER,
            genres = null,
            genresExclude = null,
            isAdult = false,
            sort = null,
            onList = null,
            status = null,
            tags = null,
            tagsExclude = null,
        )
        collector.cancel()
    }

    @Test
    fun `manga request retains year-date filtering without anime season filters`() = runTest(testDispatcher) {
        stubBrowseRequest(
            type = MediaType.MANGA,
            season = null,
            seasonYear = null,
            startDateLike = "2025%",
        )
        val viewModel = MediaBrowseViewModel(
            baseRepository = baseRepository,
            browseRepository = browseRepository,
            mediaListStore = mediaListStore,
            userRepository = userRepository,
            ioDispatcher = testDispatcher,
        )
        val collector = backgroundScope.launch { viewModel.state.collect {} }

        viewModel.load(
            type = MediaType.MANGA,
            page = 1,
            pageLimit = 50,
            season = null,
            sort = null,
            isAdult = false,
            format = null,
            seasonYear = null,
            startDateLike = "2025%",
            status = null,
            genres = emptyList(),
            tags = emptyList(),
        )
        advanceUntilIdle()

        verify(browseRepository).getMediaBrowse(
            id = null,
            page = 1,
            perPage = 50,
            seasonYear = null,
            type = MediaType.MANGA,
            format = null,
            startDateLike = "2025%",
            endDateLike = null,
            season = null,
            genres = null,
            genresExclude = null,
            isAdult = false,
            sort = null,
            onList = null,
            status = null,
            tags = null,
            tagsExclude = null,
        )
        collector.cancel()
    }

    @Test
    fun `clearing an empty store invalidates browse network entries before cached account replacement`() = runTest(testDispatcher) {
        stubBrowsePage(
            1,
            anAnimeMediaBase(id = 100L).apply { mediaListEntry = aMediaList(id = 5L, userId = 42L) },
        )
        val viewModel = MediaBrowseViewModel(baseRepository, browseRepository, mediaListStore, userRepository, testDispatcher)
        val collector = backgroundScope.launch { viewModel.state.collect {} }
        loadBrowsePage(viewModel, 1)
        advanceUntilIdle()
        assertEquals(5L, (viewModel.state.value as MediaBrowseViewModel.UiState.Success).content.pageData.single().mediaListEntry?.id)

        mediaListStore.clear()
        advanceUntilIdle()

        assertNull((viewModel.state.value as MediaBrowseViewModel.UiState.Success).content.pageData.single().mediaListEntry)
        collector.cancel()
    }

    @Test
    fun `append under a new owner never reassigns previous rows network entries`() = runTest(testDispatcher) {
        stubBrowsePage(
            1,
            anAnimeMediaBase(id = 100L).apply { mediaListEntry = aMediaList(id = 5L, userId = 42L) },
        )
        val viewModel = MediaBrowseViewModel(baseRepository, browseRepository, mediaListStore, userRepository, testDispatcher)
        val collector = backgroundScope.launch { viewModel.state.collect {} }
        loadBrowsePage(viewModel, 1)
        advanceUntilIdle()
        doReturn(User().apply { id = 84L }).`when`(userRepository).cachedCurrentUser
        val newOwnerMedia = anAnimeMediaBase(id = 200L).apply {
            mediaListEntry = aMediaList(id = 88L, mediaId = 200L, userId = 84L, status = KeyUtil.PLANNING)
        }
        stubBrowsePage(2, newOwnerMedia)

        loadBrowsePage(viewModel, 2)
        advanceUntilIdle()

        val state = viewModel.state.value as MediaBrowseViewModel.UiState.Success
        assertEquals(listOf(100L, 200L), state.content.pageData.map { it.id })
        assertEquals(setOf(1, 2), state.loadedPages)
        assertNull(state.content.pageData.first { it.id == 100L }.mediaListEntry)
        assertEquals(84L, state.content.pageData.first { it.id == 200L }.mediaListEntry?.userId)
        assertEquals(88L, state.content.pageData.first { it.id == 200L }.mediaListEntry?.id)
        collector.cancel()
    }

    @Test
    fun `local query filters only rendered items and updates after append`() = runTest(testDispatcher) {
        val firstPageMedia = anAnimeMediaBase(id = 301L).apply {
            title = MediaTitle(null, null, null, "First Browse Series")
        }
        val matchingAppendMedia = anAnimeMediaBase(id = 302L).apply {
            title = MediaTitle(null, null, null, "Second Browse Series")
        }
        stubBrowsePage(page = 1, firstPageMedia)
        stubBrowsePage(page = 2, matchingAppendMedia)

        val viewModel = MediaBrowseViewModel(
            baseRepository = baseRepository,
            browseRepository = browseRepository,
            mediaListStore = mediaListStore,
            userRepository = userRepository,
            ioDispatcher = testDispatcher,
        )
        val collector = backgroundScope.launch { viewModel.state.collect {} }

        loadBrowsePage(viewModel, page = 1)
        advanceUntilIdle()

        viewModel.applySearchQuery("  SECOND ")
        advanceUntilIdle()
        var state = viewModel.state.value as MediaBrowseViewModel.UiState.Success
        assertEquals(listOf(301L), state.content.pageData.map { it.id })
        assertTrue(state.renderItems.isEmpty())
        verify(browseRepository, times(1)).getMediaBrowse(
            id = null,
            page = 1,
            perPage = 50,
            seasonYear = null,
            type = MediaType.ANIME,
            format = null,
            startDateLike = null,
            endDateLike = null,
            season = null,
            genres = null,
            genresExclude = null,
            isAdult = false,
            sort = null,
            onList = null,
            status = null,
            tags = null,
            tagsExclude = null,
        )

        loadBrowsePage(viewModel, page = 2)
        advanceUntilIdle()
        state = viewModel.state.value as MediaBrowseViewModel.UiState.Success
        assertEquals(listOf(301L, 302L), state.content.pageData.map { it.id })
        assertEquals(listOf(302L), state.renderItems.map { it.id })
        assertEquals(setOf(1, 2), state.loadedPages)

        viewModel.applySearchQuery("")
        advanceUntilIdle()
        state = viewModel.state.value as MediaBrowseViewModel.UiState.Success
        assertEquals(state.content.pageData.map { it.id }, state.renderItems.map { it.id })
        collector.cancel()
    }

    @Test
    fun `page one failure retains source and reprojects the active query`() = runTest(testDispatcher) {
        val retainedMedia = anAnimeMediaBase(id = 401L).apply {
            title = MediaTitle(null, null, null, "Retained Browse Series")
        }
        stubBrowsePage(page = 1, retainedMedia)

        val viewModel = MediaBrowseViewModel(
            baseRepository = baseRepository,
            browseRepository = browseRepository,
            mediaListStore = mediaListStore,
            userRepository = userRepository,
            ioDispatcher = testDispatcher,
        )
        val collector = backgroundScope.launch { viewModel.state.collect {} }

        loadBrowsePage(viewModel, page = 1)
        advanceUntilIdle()
        viewModel.applySearchQuery("retained")
        advanceUntilIdle()

        doReturn(Result.failure<PageContainer<MediaBase>>(IllegalStateException("offline"))).`when`(browseRepository).getMediaBrowse(
            id = null,
            page = 1,
            perPage = 50,
            seasonYear = null,
            type = MediaType.ANIME,
            format = null,
            startDateLike = null,
            endDateLike = null,
            season = null,
            genres = null,
            genresExclude = null,
            isAdult = false,
            sort = null,
            onList = null,
            status = null,
            tags = null,
            tagsExclude = null,
        )
        loadBrowsePage(viewModel, page = 1)
        advanceUntilIdle()

        var state = viewModel.state.value as MediaBrowseViewModel.UiState.Error
        assertEquals("offline", state.message)
        assertEquals(listOf(401L), state.content?.pageData?.map { it.id })
        assertEquals(listOf(401L), state.renderItems.map { it.id })

        viewModel.applySearchQuery("no match")
        advanceUntilIdle()
        state = viewModel.state.value as MediaBrowseViewModel.UiState.Error
        assertEquals(listOf(401L), state.content?.pageData?.map { it.id })
        assertTrue(state.renderItems.isEmpty())
        collector.cancel()
    }

    private suspend fun stubBrowseRequest(
        type: MediaType,
        season: MediaSeason?,
        seasonYear: Int?,
        startDateLike: String?,
    ) {
        doReturn(Result.success(pageContainer())).`when`(browseRepository).getMediaBrowse(
            id = null,
            page = 1,
            perPage = 50,
            seasonYear = seasonYear,
            type = type,
            format = null,
            startDateLike = startDateLike,
            endDateLike = null,
            season = season,
            genres = null,
            genresExclude = null,
            isAdult = false,
            sort = null,
            onList = null,
            status = null,
            tags = null,
            tagsExclude = null,
        )
    }

    private suspend fun stubBrowsePage(
        page: Int,
        vararg media: MediaBase,
    ) {
        doReturn(Result.success(pageContainer(*media))).`when`(browseRepository).getMediaBrowse(
            id = null,
            page = page,
            perPage = 50,
            seasonYear = null,
            type = MediaType.ANIME,
            format = null,
            startDateLike = null,
            endDateLike = null,
            season = null,
            genres = null,
            genresExclude = null,
            isAdult = false,
            sort = null,
            onList = null,
            status = null,
            tags = null,
            tagsExclude = null,
        )
    }

    private fun loadBrowsePage(
        viewModel: MediaBrowseViewModel,
        page: Int,
    ) {
        viewModel.load(
            type = MediaType.ANIME,
            page = page,
            pageLimit = 50,
            season = null,
            sort = null,
            isAdult = false,
            format = null,
            seasonYear = null,
            startDateLike = null,
            status = null,
            genres = emptyList(),
            tags = emptyList(),
        )
    }

    private fun pageContainer(vararg media: MediaBase): PageContainer<MediaBase> = PageContainer<MediaBase>().apply {
        pageData = media.toList()
    }
}
