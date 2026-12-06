package com.mxt.anitrend.viewmodel

import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.model.entity.anilist.edge.CharacterEdge
import com.mxt.anitrend.model.entity.base.CharacterBase
import com.mxt.anitrend.model.entity.anilist.edge.MediaEdge
import com.mxt.anitrend.model.entity.anilist.edge.StaffEdge
import com.mxt.anitrend.model.entity.container.body.ConnectionContainer
import com.mxt.anitrend.model.entity.container.attribute.PageInfo
import com.mxt.anitrend.model.entity.container.body.EdgeContainer
import com.mxt.anitrend.repository.MediaRepository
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
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock

@OptIn(ExperimentalCoroutinesApi::class)
class MediaSectionRequestRaceTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val repository = mock(MediaRepository::class.java)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `late relation failure cannot replace a changed adult query`() = runTest(dispatcher) {
        val old = CompletableDeferred<Result<ConnectionContainer<EdgeContainer<MediaEdge>>>>()
        doAnswer { invocation ->
            @Suppress("UNCHECKED_CAST")
            val continuation = invocation.rawArguments.last() as Continuation<Result<ConnectionContainer<EdgeContainer<MediaEdge>>>>
            backgroundScope.launch { continuation.resume(old.await()) }
            COROUTINE_SUSPENDED
        }.`when`(repository).getMediaRelations(1L, MediaType.ANIME, null)
        doReturn(Result.failure<ConnectionContainer<EdgeContainer<MediaEdge>>>(IllegalStateException("current")))
            .`when`(repository).getMediaRelations(1L, MediaType.ANIME, false)
        val model = MediaRelationViewModel(repository)
        val oldQuery = MediaRelationViewModel.Query(1L, MediaType.ANIME, null)
        val currentQuery = MediaRelationViewModel.Query(1L, MediaType.ANIME, false)
        model.load(oldQuery)
        model.load(currentQuery)
        old.complete(Result.failure(IllegalStateException("stale")))
        runCurrent()
        val state = model.state.value as MediaRelationViewModel.UiState.Error
        assertEquals("current", state.message)
        assertEquals(currentQuery, state.query)
        assertEquals(null, model.currentSectionState(oldQuery))
    }

    @Test
    fun `late character append failure cannot replace the new first page query`() = runTest(dispatcher) {
        val old = CompletableDeferred<Result<ConnectionContainer<EdgeContainer<CharacterEdge>>>>()
        doReturn(Result.success(characterPage(1, true, characterEdge(11L))))
            .`when`(repository).getMediaCharacters(1L, MediaType.ANIME, null, 1, KeyUtil.PAGING_LIMIT)
        doAnswer { invocation ->
            @Suppress("UNCHECKED_CAST")
            val continuation =
                invocation.rawArguments.last() as Continuation<Result<ConnectionContainer<EdgeContainer<CharacterEdge>>>>
            backgroundScope.launch { continuation.resume(old.await()) }
            COROUTINE_SUSPENDED
        }.`when`(repository).getMediaCharacters(1L, MediaType.ANIME, null, 2, KeyUtil.PAGING_LIMIT)
        doReturn(Result.failure<ConnectionContainer<EdgeContainer<CharacterEdge>>>(IllegalStateException("current")))
            .`when`(repository).getMediaCharacters(1L, MediaType.ANIME, false, 1, KeyUtil.PAGING_LIMIT)
        val model = MediaCharacterViewModel(repository)
        val oldQuery = MediaCharacterViewModel.Query(1L, MediaType.ANIME, null)
        val currentQuery = MediaCharacterViewModel.Query(1L, MediaType.ANIME, false)
        model.load(oldQuery, page = 1)
        model.load(oldQuery, page = 2)
        model.load(currentQuery, page = 1)
        old.complete(Result.failure(IllegalStateException("stale")))
        runCurrent()
        val state = model.state.value as MediaCharacterViewModel.UiState.Error
        assertEquals("current", state.message)
        assertEquals(currentQuery, state.query)
        assertEquals(null, model.currentSectionState(oldQuery))
    }

    @Test
    fun `late staff response cannot replace the next media request`() = runTest(dispatcher) {
        val old = CompletableDeferred<Result<ConnectionContainer<EdgeContainer<StaffEdge>>>>()
        doAnswer { invocation ->
            @Suppress("UNCHECKED_CAST")
            val continuation = invocation.rawArguments.last() as Continuation<Result<ConnectionContainer<EdgeContainer<StaffEdge>>>>
            backgroundScope.launch { continuation.resume(old.await()) }
            COROUTINE_SUSPENDED
        }.`when`(repository).getMediaStaff(1L, MediaType.ANIME, null, 1, KeyUtil.PAGING_LIMIT)
        doReturn(Result.failure<ConnectionContainer<EdgeContainer<StaffEdge>>>(IllegalStateException("current")))
            .`when`(repository).getMediaStaff(2L, MediaType.MANGA, false, 1, KeyUtil.PAGING_LIMIT)
        val model = MediaStaffViewModel(repository)
        val oldQuery = MediaStaffViewModel.Query(1L, MediaType.ANIME, null)
        val currentQuery = MediaStaffViewModel.Query(2L, MediaType.MANGA, false)
        model.load(oldQuery, page = 1)
        model.load(currentQuery, page = 1)
        old.complete(Result.failure(IllegalStateException("stale")))
        runCurrent()
        val state = model.state.value as MediaStaffViewModel.UiState.Error
        assertEquals("current", state.message)
        assertEquals(currentQuery, state.query)
        assertEquals(null, model.currentSectionState(oldQuery))
    }
    private fun characterEdge(id: Long): CharacterEdge = CharacterEdge().apply {
        node = CharacterBase().apply { this.id = id }
    }

    private fun characterPage(
        page: Int,
        hasNextPage: Boolean,
        vararg edges: CharacterEdge,
    ): ConnectionContainer<EdgeContainer<CharacterEdge>> = ConnectionContainer<EdgeContainer<CharacterEdge>>().apply {
        connection =
            EdgeContainer<CharacterEdge>().apply {
                this.edges = edges.toList()
                pageInfo = PageInfo(total = 42, perPage = KeyUtil.PAGING_LIMIT, currentPage = page, hasNextPageValue = hasNextPage)
            }
    }
}
