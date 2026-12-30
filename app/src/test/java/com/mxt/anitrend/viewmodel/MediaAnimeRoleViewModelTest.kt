package com.mxt.anitrend.viewmodel

import com.mxt.anitrend.model.entity.anilist.edge.MediaEdge
import com.mxt.anitrend.model.entity.base.CharacterBase
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.model.entity.container.attribute.PageInfo
import com.mxt.anitrend.model.entity.container.body.ConnectionContainer
import com.mxt.anitrend.model.entity.container.body.EdgeContainer
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.repository.StaffRepository
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.never

@OptIn(ExperimentalCoroutinesApi::class)
class MediaAnimeRoleViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var staffRepository: StaffRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        staffRepository = mock(StaffRepository::class.java)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `load emits a full query snapshot from repository pages`() = runTest {
        val pageOne = rolePage(1, true, roleEdge(10L, 1L), roleEdge(10L, 2L))
        val pageTwo = rolePage(2, true, roleEdge(10L, 1L), roleEdge(10L, 3L), roleEdge(20L, 1L))
        doReturn(Result.success(pageOne))
            .`when`(staffRepository)
            .getStaffCharacters(id = 1L, onList = true, page = 1)
        doReturn(Result.success(pageTwo))
            .`when`(staffRepository)
            .getStaffCharacters(id = 1L, onList = true, page = 2)
        val vm = MediaAnimeRoleViewModel(staffRepository = staffRepository)
        val query = MediaAnimeRoleViewModel.Query(staffId = 1L, onList = true)

        vm.load(query, page = 1)
        vm.load(query, page = 2)

        val state = vm.state.value as MediaAnimeRoleViewModel.UiState.Success
        val edges = state.content.connection?.edges.orEmpty()
        assertEquals(
            setOf(1L to 10L, 2L to 10L, 3L to 10L, 1L to 20L),
            edges.flatMap { edge -> edge.characters.orEmpty().map { it.id to edge.node.id } }.toSet(),
        )
        assertEquals(2, state.page)
        assertEquals(query, state.query)
        val replay = requireNotNull(vm.currentSectionState(query))
        assertEquals(4, replay.content?.connection?.edges?.size)
        assertTrue(replay.canRequestNextPage)
        verify(staffRepository).getStaffCharacters(id = 1L, onList = true, page = 1)
        verify(staffRepository).getStaffCharacters(id = 1L, onList = true, page = 2)
    }

    @Test
    fun `invalidating a changed on list query clears its current snapshot`() = runTest {
        doReturn(Result.success(rolePage(1, true, roleEdge(10L, 1L))))
            .`when`(staffRepository)
            .getStaffCharacters(id = 1L, onList = true, page = 1)
        val vm = MediaAnimeRoleViewModel(staffRepository = staffRepository)
        val query = MediaAnimeRoleViewModel.Query(staffId = 1L, onList = true)

        vm.load(query, page = 1)
        assertTrue(vm.currentSectionState(query) != null)

        vm.invalidate()

        assertTrue(vm.currentSectionState(query) == null)
        assertTrue(vm.state.value is MediaAnimeRoleViewModel.UiState.Loading)
    }

    @Test
    fun `late previous on list page cannot replace the active query snapshot`() = runTest(testDispatcher) {
        val oldResponse = CompletableDeferred<Result<ConnectionContainer<EdgeContainer<MediaEdge>>>>()
        doAnswer { invocation ->
            @Suppress("UNCHECKED_CAST")
            val continuation =
                invocation.rawArguments.last() as Continuation<Result<ConnectionContainer<EdgeContainer<MediaEdge>>>>
            backgroundScope.launch { continuation.resume(oldResponse.await()) }
            COROUTINE_SUSPENDED
        }.`when`(staffRepository)
            .getStaffCharacters(id = 1L, onList = false, page = 1)
        doReturn(Result.success(rolePage(1, false, roleEdge(20L, 2L))))
            .`when`(staffRepository)
            .getStaffCharacters(id = 1L, onList = true, page = 1)
        val vm = MediaAnimeRoleViewModel(staffRepository = staffRepository)
        val activeQuery = MediaAnimeRoleViewModel.Query(staffId = 1L, onList = true)

        vm.load(MediaAnimeRoleViewModel.Query(staffId = 1L, onList = false), page = 1)
        vm.load(activeQuery, page = 1)
        oldResponse.complete(Result.success(rolePage(1, false, roleEdge(10L, 1L))))
        runCurrent()

        val state = vm.state.value as MediaAnimeRoleViewModel.UiState.Success
        assertEquals(activeQuery, state.query)
        assertEquals(
            setOf(20L to 2L),
            state.content.connection?.edges.orEmpty().flatMap { edge ->
                edge.characters.orEmpty().map { character -> edge.node.id to character.id }
            }.toSet(),
        )
    }

    @Test
    fun `higher page cannot start a query or skip the next accepted page`() = runTest {
        doReturn(Result.success(rolePage(1, true, roleEdge(10L, 1L))))
            .`when`(staffRepository)
            .getStaffCharacters(id = 1L, onList = false, page = 1)
        val vm = MediaAnimeRoleViewModel(staffRepository)
        val query = MediaAnimeRoleViewModel.Query(staffId = 1L, onList = false)

        vm.load(query, page = 3)
        assertTrue(vm.currentSectionState(query) == null)
        vm.load(query, page = 1)
        vm.load(query, page = 3)

        val state = vm.state.value as MediaAnimeRoleViewModel.UiState.Success
        assertEquals(1, state.page)
        assertEquals(
            setOf(10L to 1L),
            state.content.connection?.edges.orEmpty().flatMap { edge ->
                edge.characters.orEmpty().map { character -> edge.node.id to character.id }
            }.toSet(),
        )
        verify(staffRepository, never()).getStaffCharacters(id = 1L, onList = false, page = 3)
    }

    @Test
    fun `duplicate-only page closes the continuation gate`() = runTest {
        doReturn(Result.success(rolePage(1, true, roleEdge(10L, 1L))))
            .`when`(staffRepository)
            .getStaffCharacters(id = 1L, onList = false, page = 1)
        doReturn(Result.success(rolePage(2, true, roleEdge(10L, 1L))))
            .`when`(staffRepository)
            .getStaffCharacters(id = 1L, onList = false, page = 2)
        val vm = MediaAnimeRoleViewModel(staffRepository)
        val query = MediaAnimeRoleViewModel.Query(staffId = 1L, onList = false)

        vm.load(query, page = 1)
        vm.load(query, page = 2)
        vm.load(query, page = 3)

        val state = requireNotNull(vm.currentSectionState(query))
        assertEquals(2, state.currentPage)
        assertFalse(state.canRequestNextPage)
        verify(staffRepository, never()).getStaffCharacters(id = 1L, onList = false, page = 3)
    }

    private fun roleEdge(
        mediaId: Long,
        characterId: Long,
    ): MediaEdge = MediaEdge().apply {
        node = MediaBase().apply {
            id = mediaId
            type = "ANIME"
        }
        characters = listOf(CharacterBase().apply { id = characterId })
    }

    private fun rolePage(
        page: Int,
        hasNextPage: Boolean,
        vararg edges: MediaEdge,
    ): ConnectionContainer<EdgeContainer<MediaEdge>> = ConnectionContainer<EdgeContainer<MediaEdge>>().apply {
        connection = EdgeContainer<MediaEdge>().apply {
            this.edges = edges.toList()
            pageInfo = PageInfo(total = 80, perPage = KeyUtil.PAGING_LIMIT, currentPage = page, hasNextPageValue = hasNextPage)
        }
    }

    @Test
    fun `failed continuation reports its page and retains the accepted snapshot`() = runTest {
        doReturn(Result.success(rolePage(1, true, roleEdge(10L, 1L))))
            .`when`(staffRepository)
            .getStaffCharacters(id = 1L, onList = false, page = 1)
        doReturn(Result.failure<ConnectionContainer<EdgeContainer<MediaEdge>>>(RuntimeException("Role failed")))
            .`when`(staffRepository)
            .getStaffCharacters(id = 1L, onList = false, page = 2)
        val vm = MediaAnimeRoleViewModel(staffRepository)
        val query = MediaAnimeRoleViewModel.Query(staffId = 1L, onList = false)

        vm.load(query, page = 1)
        vm.load(query, page = 2)

        val state = vm.state.value as MediaAnimeRoleViewModel.UiState.Error
        assertEquals("Role failed", state.message)
        assertEquals(2, state.page)
        assertEquals(query, state.query)
        assertEquals(2, vm.currentSectionState(query)?.currentPage)
    }
}
