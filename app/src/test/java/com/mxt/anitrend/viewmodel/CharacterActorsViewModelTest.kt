package com.mxt.anitrend.viewmodel

import com.mxt.anitrend.model.entity.anilist.edge.MediaEdge
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.model.entity.base.StaffBase
import com.mxt.anitrend.model.entity.container.attribute.PageInfo
import com.mxt.anitrend.model.entity.container.body.ConnectionContainer
import com.mxt.anitrend.model.entity.container.body.EdgeContainer
import com.mxt.anitrend.repository.CharacterRepository
import com.mxt.anitrend.util.KeyUtil
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify

@OptIn(ExperimentalCoroutinesApi::class)
class CharacterActorsViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var characterRepository: CharacterRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        characterRepository = mock(CharacterRepository::class.java)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `page retry reports the requested page without losing the accepted snapshot`() = runTest {
        doReturn(Result.success(actorPage(1, true, actorEdge(10L, "Main Role"))))
            .`when`(characterRepository)
            .getCharacterActors(id = 1L, page = 1, perPage = KeyUtil.PAGING_LIMIT)
        doReturn(Result.failure<ConnectionContainer<EdgeContainer<MediaEdge>>>(RuntimeException("Actors failed")))
            .`when`(characterRepository)
            .getCharacterActors(id = 1L, page = 2, perPage = KeyUtil.PAGING_LIMIT)
        val vm = CharacterActorsViewModel(characterRepository = characterRepository)
        val query = CharacterActorsViewModel.Query(1L)

        vm.load(query, page = 1)
        vm.load(query, page = 2)

        val state = vm.state.value as CharacterActorsViewModel.UiState.Error
        assertEquals("Actors failed", state.message)
        assertEquals(2, state.page)
        assertEquals(query, state.query)
        assertEquals(2, vm.currentSectionState(query)?.currentPage)
    }

    @Test
    fun `higher page cannot start a query or skip the next accepted page`() = runTest {
        doReturn(Result.success(actorPage(1, true, actorEdge(10L, "Main Role"))))
            .`when`(characterRepository)
            .getCharacterActors(id = 9L, page = 1, perPage = KeyUtil.PAGING_LIMIT)
        val vm = CharacterActorsViewModel(characterRepository)
        val query = CharacterActorsViewModel.Query(9L)

        vm.load(query, page = 3)
        assertTrue(vm.currentSectionState(query) == null)
        vm.load(query, page = 1)
        vm.load(query, page = 3)

        val state = vm.state.value as CharacterActorsViewModel.UiState.Success
        assertEquals(1, state.page)
        assertEquals(listOf(10L), state.content.connection?.edges.orEmpty().map { it.node.id })
        verify(characterRepository, never()).getCharacterActors(id = 9L, page = 3, perPage = KeyUtil.PAGING_LIMIT)
    }

    @Test
    fun `duplicate-only page closes the continuation gate`() = runTest {
        val duplicateEdge = actorEdge(10L, "Main Role", staff(1L))
        doReturn(Result.success(actorPage(1, true, duplicateEdge)))
            .`when`(characterRepository)
            .getCharacterActors(id = 9L, page = 1, perPage = KeyUtil.PAGING_LIMIT)
        doReturn(Result.success(actorPage(2, true, actorEdge(10L, "Main Role", staff(1L)))))
            .`when`(characterRepository)
            .getCharacterActors(id = 9L, page = 2, perPage = KeyUtil.PAGING_LIMIT)
        val vm = CharacterActorsViewModel(characterRepository)
        val query = CharacterActorsViewModel.Query(9L)

        vm.load(query, page = 1)
        vm.load(query, page = 2)
        vm.load(query, page = 3)

        val state = requireNotNull(vm.currentSectionState(query))
        assertEquals(2, state.currentPage)
        assertTrue(!state.canRequestNextPage)
        verify(characterRepository, never()).getCharacterActors(id = 9L, page = 3, perPage = KeyUtil.PAGING_LIMIT)
    }

    @Test
    fun `late response for previous character cannot replace active actor snapshot`() = runTest(testDispatcher) {
        val oldResponse = CompletableDeferred<Result<ConnectionContainer<EdgeContainer<MediaEdge>>>>()
        doAnswer { invocation ->
            @Suppress("UNCHECKED_CAST")
            val continuation =
                invocation.rawArguments.last() as Continuation<Result<ConnectionContainer<EdgeContainer<MediaEdge>>>>
            backgroundScope.launch { continuation.resume(oldResponse.await()) }
            COROUTINE_SUSPENDED
        }.`when`(characterRepository)
            .getCharacterActors(id = 1L, page = 1, perPage = KeyUtil.PAGING_LIMIT)
        doReturn(Result.success(actorPage(1, hasNextPage = false, actorEdge(20L, "Main Role"))))
            .`when`(characterRepository)
            .getCharacterActors(id = 2L, page = 1, perPage = KeyUtil.PAGING_LIMIT)
        val vm = CharacterActorsViewModel(characterRepository)

        vm.load(CharacterActorsViewModel.Query(1L), page = 1)
        val activeQuery = CharacterActorsViewModel.Query(2L)
        vm.load(activeQuery, page = 1)
        oldResponse.complete(Result.success(actorPage(1, hasNextPage = false, actorEdge(10L, "Main Role"))))
        runCurrent()

        val state = vm.state.value as CharacterActorsViewModel.UiState.Success
        assertEquals(activeQuery, state.query)
        assertEquals(listOf(20L), state.content.connection?.edges.orEmpty().map { it.node.id })
        assertEquals(null, vm.currentSectionState(CharacterActorsViewModel.Query(1L)))
    }

    @Test
    fun `snapshot keeps actor roles distinct by media role and accumulates pages`() = runTest {
        val pageOne = actorPage(1, hasNextPage = true, actorEdge(10L, "Main Role", staff(1L)))
        val pageTwo = actorPage(
            2,
            hasNextPage = true,
            actorEdge(10L, "Main Role", staff(2L)),
            actorEdge(10L, "Supporting Role", staff(3L)),
        )
        val pageThree = actorPage(3, hasNextPage = true, actorEdge(10L, "Main Role", staff(4L)))
        doReturn(Result.success(pageOne))
            .`when`(characterRepository)
            .getCharacterActors(id = 9L, page = 1, perPage = KeyUtil.PAGING_LIMIT)
        doReturn(Result.success(pageTwo))
            .`when`(characterRepository)
            .getCharacterActors(id = 9L, page = 2, perPage = KeyUtil.PAGING_LIMIT)
        doReturn(Result.success(pageThree))
            .`when`(characterRepository)
            .getCharacterActors(id = 9L, page = 3, perPage = KeyUtil.PAGING_LIMIT)
        val vm = CharacterActorsViewModel(characterRepository)
        val query = CharacterActorsViewModel.Query(9L)

        vm.load(query, page = 1)
        vm.load(query, page = 2)
        vm.load(query, page = 3)

        val state = requireNotNull(vm.currentSectionState(query))
        val edges = requireNotNull(state.content).connection?.edges.orEmpty()
        assertEquals(2, edges.size)
        assertEquals(3, edges.single { it.characterRole == "Main Role" }.voiceActors?.size)
        assertEquals(3L, edges.single { it.characterRole == "Supporting Role" }.voiceActors?.single()?.id)
        assertEquals(3, state.currentPage)
        assertTrue(state.canRequestNextPage)
    }

    private fun actorPage(
        page: Int,
        hasNextPage: Boolean,
        vararg edges: MediaEdge,
    ): ConnectionContainer<EdgeContainer<MediaEdge>> = ConnectionContainer<EdgeContainer<MediaEdge>>().apply {
        connection = EdgeContainer<MediaEdge>().apply {
            this.edges = edges.toList()
            pageInfo = PageInfo(total = 60, perPage = KeyUtil.PAGING_LIMIT, currentPage = page, hasNextPageValue = hasNextPage)
        }
    }

    private fun actorEdge(
        mediaId: Long,
        role: String,
        vararg voiceActors: StaffBase,
    ): MediaEdge = MediaEdge().apply {
        node = MediaBase().apply {
            id = mediaId
            type = "ANIME"
        }
        characterRole = role
        this.voiceActors = voiceActors.toList()
    }

    private fun staff(id: Long): StaffBase = StaffBase().apply {
        this.id = id
    }
}
