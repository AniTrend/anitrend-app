package com.mxt.anitrend.viewmodel

import androidx.paging.testing.asSnapshot
import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.data.store.feed.InMemoryFeedStore
import com.mxt.anitrend.domain.model.RecommendationPageResult
import com.mxt.anitrend.model.entity.anilist.Media
import com.mxt.anitrend.model.entity.anilist.edge.CharacterEdge
import com.mxt.anitrend.model.entity.anilist.edge.MediaEdge
import com.mxt.anitrend.model.entity.anilist.edge.StaffEdge
import com.mxt.anitrend.model.entity.base.CharacterBase
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.model.entity.base.StaffBase
import com.mxt.anitrend.model.entity.container.attribute.PageInfo
import com.mxt.anitrend.model.entity.container.body.ConnectionContainer
import com.mxt.anitrend.model.entity.container.body.EdgeContainer
import com.mxt.anitrend.repository.MediaRepository
import com.mxt.anitrend.util.KeyUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.mockito.ArgumentMatchers.eq
import org.mockito.ArgumentMatchers.isNull
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify

@OptIn(ExperimentalCoroutinesApi::class)
class MediaDetailViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var mediaRepository: MediaRepository
    private lateinit var feedStore: InMemoryFeedStore

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        mediaRepository = mock(MediaRepository::class.java)
        feedStore = InMemoryFeedStore()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `MediaCharacterViewModel keeps role-scoped duplicate identities across pages`() = runTest {
        val query = MediaCharacterViewModel.Query(2L, MediaType.MANGA, null)
        doReturn(Result.success(characterPage(1, true, characterEdge(20L, "Main"))))
            .`when`(mediaRepository)
            .getMediaCharacters(2L, MediaType.MANGA, null, 1, KeyUtil.PAGING_LIMIT)
        doReturn(Result.success(characterPage(2, true, characterEdge(20L, "Main"), characterEdge(20L, "Supporting"), characterEdge(21L, "Main"))))
            .`when`(mediaRepository)
            .getMediaCharacters(2L, MediaType.MANGA, null, 2, KeyUtil.PAGING_LIMIT)
        val viewModel = MediaCharacterViewModel(mediaRepository = mediaRepository)

        viewModel.load(query, page = 1)
        viewModel.load(query, page = 2)

        val replay = requireNotNull(viewModel.currentSectionState(query))
        val edges = requireNotNull(replay.content).connection?.edges.orEmpty()
        assertEquals(
            setOf("Main" to 20L, "Supporting" to 20L, "Main" to 21L),
            edges.map { it.role.orEmpty() to it.node.id }.toSet(),
        )
        assertEquals(2, replay.currentPage)
        assertTrue(replay.canRequestNextPage)
        assertTrue(viewModel.currentSectionState(query.copy(isAdult = false)) == null)
    }

    @Test
    fun `MediaStaffViewModel keeps role-scoped staff identities across pages`() = runTest {
        val query = MediaStaffViewModel.Query(3L, MediaType.ANIME, false)
        doReturn(Result.success(staffPage(1, true, staffEdge(30L, "Director"))))
            .`when`(mediaRepository)
            .getMediaStaff(3L, MediaType.ANIME, false, 1, KeyUtil.PAGING_LIMIT)
        doReturn(Result.success(staffPage(2, true, staffEdge(30L, "Director"), staffEdge(30L, "Producer"), staffEdge(31L, "Director"))))
            .`when`(mediaRepository)
            .getMediaStaff(3L, MediaType.ANIME, false, 2, KeyUtil.PAGING_LIMIT)
        val viewModel = MediaStaffViewModel(mediaRepository = mediaRepository)

        viewModel.load(query, page = 1)
        viewModel.load(query, page = 2)

        val replay = requireNotNull(viewModel.currentSectionState(query))
        val edges = requireNotNull(replay.content).connection?.edges.orEmpty()
        assertEquals(
            setOf("Director" to 30L, "Producer" to 30L, "Director" to 31L),
            edges.map { it.role.orEmpty() to it.node.id }.toSet(),
        )
        assertEquals(2, replay.currentPage)
        assertTrue(replay.canRequestNextPage)
        assertTrue(viewModel.currentSectionState(query.copy(isAdult = null)) == null)
    }

    @Test
    fun `MediaCharacterViewModel rejects gaps and closes duplicate-only continuations`() = runTest {
        val query = MediaCharacterViewModel.Query(2L, MediaType.MANGA, null)
        doReturn(Result.success(characterPage(1, true, characterEdge(20L, "Main"))))
            .`when`(mediaRepository)
            .getMediaCharacters(2L, MediaType.MANGA, null, 1, KeyUtil.PAGING_LIMIT)
        doReturn(Result.success(characterPage(2, true, characterEdge(20L, "Main"))))
            .`when`(mediaRepository)
            .getMediaCharacters(2L, MediaType.MANGA, null, 2, KeyUtil.PAGING_LIMIT)
        val viewModel = MediaCharacterViewModel(mediaRepository)

        viewModel.load(query, page = 3)
        assertTrue(viewModel.currentSectionState(query) == null)
        viewModel.load(query, page = 1)
        viewModel.load(query, page = 3)
        viewModel.load(query, page = 2)
        viewModel.load(query, page = 3)

        val state = requireNotNull(viewModel.currentSectionState(query))
        assertEquals(2, state.currentPage)
        assertFalse(state.canRequestNextPage)
        assertEquals(listOf("Main" to 20L), state.content?.connection?.edges.orEmpty().map { it.role.orEmpty() to it.node.id })
        verify(mediaRepository, never()).getMediaCharacters(2L, MediaType.MANGA, null, 3, KeyUtil.PAGING_LIMIT)
    }

    @Test
    fun `MediaStaffViewModel rejects gaps and closes duplicate-only continuations`() = runTest {
        val query = MediaStaffViewModel.Query(3L, MediaType.ANIME, false)
        doReturn(Result.success(staffPage(1, true, staffEdge(30L, "Director"))))
            .`when`(mediaRepository)
            .getMediaStaff(3L, MediaType.ANIME, false, 1, KeyUtil.PAGING_LIMIT)
        doReturn(Result.success(staffPage(2, true, staffEdge(30L, "Director"))))
            .`when`(mediaRepository)
            .getMediaStaff(3L, MediaType.ANIME, false, 2, KeyUtil.PAGING_LIMIT)
        val viewModel = MediaStaffViewModel(mediaRepository)

        viewModel.load(query, page = 3)
        assertTrue(viewModel.currentSectionState(query) == null)
        viewModel.load(query, page = 1)
        viewModel.load(query, page = 3)
        viewModel.load(query, page = 2)
        viewModel.load(query, page = 3)

        val state = requireNotNull(viewModel.currentSectionState(query))
        assertEquals(2, state.currentPage)
        assertFalse(state.canRequestNextPage)
        assertEquals(listOf("Director" to 30L), state.content?.connection?.edges.orEmpty().map { it.role.orEmpty() to it.node.id })
        verify(mediaRepository, never()).getMediaStaff(3L, MediaType.ANIME, false, 3, KeyUtil.PAGING_LIMIT)
    }

    @Test
    fun `MediaRelationViewModel routes and retains its exact query snapshot`() = runTest {
        val content = relationPage(10L)
        doReturn(Result.success(content))
            .`when`(mediaRepository)
            .getMediaRelations(4L, MediaType.MANGA, false)
        val viewModel = MediaRelationViewModel(mediaRepository = mediaRepository)
        val query = MediaRelationViewModel.Query(4L, MediaType.MANGA, false)

        viewModel.load(query)

        val state = viewModel.state.value as MediaRelationViewModel.UiState.Success
        assertEquals(query, state.query)
        assertEquals(listOf(10L), state.content.connection?.edges.orEmpty().map { it.node.id })
        val replay = requireNotNull(viewModel.currentSectionState(query))
        assertEquals(1, replay.currentPage)
        assertFalse(replay.canRequestNextPage)
        assertTrue(viewModel.currentSectionState(query.copy(isAdult = true)) == null)
        verify(mediaRepository).getMediaRelations(4L, MediaType.MANGA, false)
    }

    private fun characterEdge(id: Long, role: String) = CharacterEdge().apply {
        node = CharacterBase().apply { this.id = id }
        this.role = role
    }

    private fun staffEdge(id: Long, role: String) = StaffEdge().apply {
        node = StaffBase().apply { this.id = id }
        this.role = role
    }

    private fun relationPage(id: Long) = ConnectionContainer<EdgeContainer<MediaEdge>>().apply {
        connection = EdgeContainer<MediaEdge>().apply {
            edges = listOf(MediaEdge().apply { node = MediaBase().apply { this.id = id } })
            pageInfo = PageInfo(total = 1, perPage = 1, currentPage = 1, hasNextPageValue = false)
        }
    }

    private fun characterPage(
        page: Int,
        hasNextPage: Boolean,
        vararg edges: CharacterEdge,
    ) = ConnectionContainer<EdgeContainer<CharacterEdge>>().apply {
        connection = EdgeContainer<CharacterEdge>().apply {
            this.edges = edges.toList()
            pageInfo = PageInfo(total = 80, perPage = KeyUtil.PAGING_LIMIT, currentPage = page, hasNextPageValue = hasNextPage)
        }
    }

    private fun staffPage(
        page: Int,
        hasNextPage: Boolean,
        vararg edges: StaffEdge,
    ) = ConnectionContainer<EdgeContainer<StaffEdge>>().apply {
        connection = EdgeContainer<StaffEdge>().apply {
            this.edges = edges.toList()
            pageInfo = PageInfo(total = 80, perPage = KeyUtil.PAGING_LIMIT, currentPage = page, hasNextPageValue = hasNextPage)
        }
    }

    @Test
    fun `MediaStatsViewModel routes load through MediaRepository`() = runTest {
        val content = Media()
        doReturn(Result.success(content))
            .`when`(mediaRepository)
            .getMediaStats(5L, MediaType.ANIME, null)
        val viewModel = MediaStatsViewModel(mediaRepository = mediaRepository)

        viewModel.load(mediaId = 5L, type = MediaType.ANIME, isAdult = null)

        val state = viewModel.state.value as MediaStatsViewModel.UiState.Success
        assertSame(content, state.media)
        verify(mediaRepository).getMediaStats(5L, MediaType.ANIME, null)
    }

    @Test
    fun `MediaRecommendationsViewModel routes load through MediaRepository and projects UI items`() = runTest {
        val content = RecommendationPageResult(recommendations = emptyList(), pageInfo = null)
        doReturn(Result.success(content))
            .`when`(mediaRepository)
            .getMediaRecommendations(
                eq(7L),
                eq(MediaType.MANGA),
                eq(false),
                eq(1),
                eq(21),
                isNull(),
            )
        val viewModel = MediaRecommendationsViewModel(mediaRepository = mediaRepository)

        viewModel.load(mediaId = 7L, type = MediaType.MANGA, isAdult = false)

        // Paging owns the paging pipeline now: the ViewModel exposes the cached
        // PagingData stream and the repository is hit with the refresh page one.
        val items = viewModel.pagingDataFlow.asSnapshot()
        assertTrue(items.isEmpty())
        verify(mediaRepository).getMediaRecommendations(
            eq(7L),
            eq(MediaType.MANGA),
            eq(false),
            eq(1),
            eq(21),
            isNull(),
        )
    }
}
