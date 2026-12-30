package com.mxt.anitrend.viewmodel

import co.anitrend.retrofit.graphql.model.GraphQLData
import co.anitrend.retrofit.graphql.model.GraphQLResponse
import co.anitrend.retrofit.graphql.model.request.GraphQLOperationRequest
import com.mxt.anitrend.graphql.generated.CharacterActorsData
import com.mxt.anitrend.graphql.generated.CharacterActorsVariables
import com.mxt.anitrend.graphql.generated.CharacterBaseData
import com.mxt.anitrend.graphql.generated.CharacterBaseVariables
import com.mxt.anitrend.graphql.generated.CharacterMediaData
import com.mxt.anitrend.graphql.generated.CharacterMediaVariables
import com.mxt.anitrend.graphql.generated.CharacterOverviewData
import com.mxt.anitrend.graphql.generated.CharacterOverviewVariables
import com.mxt.anitrend.graphql.generated.MediaFormat
import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.model.entity.anilist.meta.MediaTitle
import com.mxt.anitrend.model.api.retro.anilist.CharacterService
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.model.entity.container.attribute.PageInfo
import com.mxt.anitrend.model.entity.container.body.ConnectionContainer
import com.mxt.anitrend.model.entity.container.body.PageContainer
import com.mxt.anitrend.model.entity.group.RecyclerHeaderItem
import com.mxt.anitrend.model.entity.group.RecyclerItem
import com.mxt.anitrend.repository.CharacterRepository
import com.mxt.anitrend.repository.StaffRepository
import com.mxt.anitrend.util.KeyUtil
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.inOrder
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class MediaFormatViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var characterRepository: CharacterRepository
    private lateinit var staffRepository: StaffRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        characterRepository = mock(CharacterRepository::class.java)
        staffRepository = mock(StaffRepository::class.java)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `section binding tracks matching query and accepted page while continuation is loading`() = runTest(testDispatcher) {
        stubCharacterPageWithInfo(id = OWNER_ID, page = 1, hasNextPage = true, media(1L, "TV"))
        stubCharacterPageWithInfo(id = OWNER_ID, page = 2, hasNextPage = true, media(2L, "TV"))
        val vm = viewModel()
        val query = characterQuery()

        vm.load(query, page = 1)
        val firstPageLoading = requireNotNull(vm.currentSectionState(query))
        assertTrue(firstPageLoading.isLoading)
        assertFalse(firstPageLoading.hasLoaded)
        assertEquals(1, firstPageLoading.currentPage)
        advanceUntilIdle()

        val firstPage = requireNotNull(vm.currentSectionState(query))
        assertEquals(1, firstPage.currentPage)
        assertTrue(firstPage.hasLoaded)
        assertTrue(firstPage.canRequestNextPage)

        vm.load(query, page = 2)
        val secondPageLoading = requireNotNull(vm.currentSectionState(query))
        assertTrue(secondPageLoading.isLoading)
        assertEquals(2, secondPageLoading.currentPage)
        assertEquals(listOf(1L), mediaIds(requireNotNull(secondPageLoading.content)))
        assertFalse(secondPageLoading.canRequestNextPage)
        advanceUntilIdle()

        val secondPage = requireNotNull(vm.currentSectionState(query))
        assertEquals(2, secondPage.currentPage)
        assertEquals(listOf(1L, 2L), mediaIds(requireNotNull(secondPage.content)))
        assertTrue(secondPage.canRequestNextPage)
        assertTrue(vm.currentSectionState(characterQuery(mediaType = MediaType.MANGA)) == null)
        assertTrue(vm.currentSectionState(characterQuery(id = OTHER_ID)) == null)
    }

    @Test
    fun `duplicate-only page replay cannot reopen the append gate`() = runTest(testDispatcher) {
        stubCharacterPageWithInfo(id = OWNER_ID, page = 1, hasNextPage = true, media(1L, "TV"))
        stubCharacterPageWithInfo(id = OWNER_ID, page = 2, hasNextPage = true, media(1L, "TV"))
        val vm = viewModel()
        val query = characterQuery()

        vm.load(query, page = 3)
        assertTrue(vm.currentSectionState(query) == null)
        vm.load(query, page = 1)
        advanceUntilIdle()
        vm.load(query, page = 2)
        vm.load(query, page = 3)
        advanceUntilIdle()

        val replay = requireNotNull(vm.currentSectionState(query))
        assertEquals(2, replay.currentPage)
        assertEquals(listOf(1L), mediaIds(requireNotNull(replay.content)))
        assertFalse(replay.canRequestNextPage)
        verify(characterRepository, never())
            .getCharacterMedia(id = OWNER_ID, page = 3, perPage = KeyUtil.PAGING_LIMIT, type = null)
    }

    @Test
    fun `page one plus overlapping page two gives each id once and correct grouped header counts`() = runTest(testDispatcher) {
        val pageOneMedia2 = media(2L, "TV")
        val pageOneMedia3 = media(3L, "MOVIE")
        stubCharacterPage(id = OWNER_ID, page = 1, media(1L, "TV"), pageOneMedia2, pageOneMedia3)
        val pageTwoMedia2 = media(2L, "TV")
        val pageTwoMedia3 = media(3L, "MOVIE")
        stubCharacterPage(id = OWNER_ID, page = 2, pageTwoMedia2, pageTwoMedia3, media(4L, "TV"))
        val vm = viewModel()

        vm.loadPage(page = 1)
        advanceUntilIdle()
        vm.loadPage(page = 2)
        advanceUntilIdle()

        val state = vm.state.value as MediaFormatViewModel.UiState.Success
        assertMediaIdsOnce(state.items, 1L, 2L, 3L, 4L)
        // Repeated ids from page two replace the page-one server objects in the snapshot.
        val mediaItems = state.items.filterIsInstance<MediaBase>()
        assertSame(pageTwoMedia2, mediaItems.first { it.id == 2L })
        assertSame(pageTwoMedia3, mediaItems.first { it.id == 3L })
        val headers = state.items.filterIsInstance<RecyclerHeaderItem>()
        // capitalizeWords appends a trailing space per word; trim for the display title.
        assertEquals(setOf("Movie", "TV"), headers.map { it.getTitle().trim() }.toSet())
        assertEquals(1, headers.first { it.getTitle().trim() == "Movie" }.size)
        assertEquals(3, headers.first { it.getTitle().trim() == "TV" }.size)
        assertEquals(6, state.items.size)
    }

    @Test
    fun `repeated page two is idempotent`() = runTest(testDispatcher) {
        stubCharacterPage(id = OWNER_ID, page = 1, media(1L, "TV"), media(2L, "TV"), media(3L, "MOVIE"))
        stubCharacterPage(id = OWNER_ID, page = 2, media(2L, "TV"), media(3L, "MOVIE"), media(4L, "TV"))
        val vm = viewModel()

        vm.loadPage(page = 1)
        advanceUntilIdle()
        vm.loadPage(page = 2)
        advanceUntilIdle()
        val afterFirstPageTwo = vm.state.value as MediaFormatViewModel.UiState.Success

        // A repeated page two after it was accepted is ignored: no duplicate request, no regression.
        vm.loadPage(page = 2)
        advanceUntilIdle()
        val afterSecondPageTwo = vm.state.value as MediaFormatViewModel.UiState.Success

        assertEquals(afterFirstPageTwo, afterSecondPageTwo)
        assertMediaIdsOnce(afterSecondPageTwo.items, 1L, 2L, 3L, 4L)
        verify(characterRepository, times(1))
            .getCharacterMedia(id = OWNER_ID, page = 2, perPage = KeyUtil.PAGING_LIMIT, type = null)
    }

    @Test
    fun `page one replaces old contents including empty success`() = runTest(testDispatcher) {
        stubCharacterPage(id = OWNER_ID, page = 1, media(1L, "TV"), media(2L, "TV"), media(3L, "MOVIE"))
        val vm = viewModel()

        vm.loadPage(page = 1)
        advanceUntilIdle()

        // Re-stub page one with an empty page to simulate an empty refresh response.
        stubCharacterEmpty(id = OWNER_ID, page = 1)
        vm.loadPage(page = 1)
        val refreshing = requireNotNull(vm.currentSectionState(characterQuery()))
        assertTrue(refreshing.isLoading)
        assertEquals(setOf(1L, 2L, 3L), mediaIds(requireNotNull(refreshing.content)).toSet())
        advanceUntilIdle()

        val state = vm.state.value as MediaFormatViewModel.UiState.Success
        assertTrue(state.items.isEmpty())
        assertTrue(state.isEmpty)
        val empty = requireNotNull(vm.currentSectionState(characterQuery()))
        assertTrue(empty.hasLoaded)
        assertTrue(requireNotNull(empty.content).isEmpty())
        assertFalse(empty.canRequestNextPage)
    }

    @Test
    fun `same id query refresh publishes updated display metadata with a new request revision`() = runTest(testDispatcher) {
        val query = characterQuery(mediaType = MediaType.ANIME)
        val oldMedia = MediaBase().apply {
            id = 1L
            format = "TV"
            title = MediaTitle(null, null, null, "Old title")
        }
        doReturn(Result.success(characterPageWithInfo(page = 1, hasNextPage = false, oldMedia)))
            .`when`(characterRepository)
            .getCharacterMedia(id = OWNER_ID, page = 1, perPage = KeyUtil.PAGING_LIMIT, type = MediaType.ANIME)
        val vm = viewModel()

        vm.load(query, page = 1)
        advanceUntilIdle()
        val previous = vm.state.value as MediaFormatViewModel.UiState.Success
        assertEquals("Old title", previous.items.filterIsInstance<MediaBase>().single().title?.userPreferred)

        val updatedMedia = MediaBase().apply {
            id = 1L
            format = "TV"
            title = MediaTitle(null, null, null, "Updated title")
        }
        doReturn(Result.success(characterPageWithInfo(page = 1, hasNextPage = false, updatedMedia)))
            .`when`(characterRepository)
            .getCharacterMedia(id = OWNER_ID, page = 1, perPage = KeyUtil.PAGING_LIMIT, type = MediaType.ANIME)
        vm.load(query, page = 1)
        val refreshing = requireNotNull(vm.currentSectionState(query))
        assertTrue(refreshing.isLoading)
        assertEquals("Old title", requireNotNull(refreshing.content).filterIsInstance<MediaBase>().single().title?.userPreferred)
        advanceUntilIdle()

        val refreshed = vm.state.value as MediaFormatViewModel.UiState.Success
        assertEquals(query, refreshed.query)
        assertTrue(refreshed.requestId > previous.requestId)
        assertEquals("Updated title", refreshed.items.filterIsInstance<MediaBase>().single().title?.userPreferred)
    }

    @Test
    fun `duplicate page one for the same active query is coalesced while the reset is in flight`() = runTest(testDispatcher) {
        stubCharacterPage(id = OWNER_ID, page = 1, media(1L, "TV"), media(2L, "TV"))
        val vm = viewModel()

        vm.loadPage(page = 1)
        vm.loadPage(page = 1)
        advanceUntilIdle()

        val state = vm.state.value as MediaFormatViewModel.UiState.Success
        assertMediaIdsOnce(state.items, 1L, 2L)
        verify(characterRepository, times(1))
            .getCharacterMedia(id = OWNER_ID, page = 1, perPage = KeyUtil.PAGING_LIMIT, type = null)
    }

    @Test
    fun `pre refresh page two success cannot overwrite refresh state`() = runTest(testDispatcher) {
        stubCharacterPage(id = OWNER_ID, page = 1, media(1L, "TV"))
        stubCharacterPage(id = OWNER_ID, page = 2, media(2L, "MOVIE"), media(3L, "TV"))
        val vm = viewModel()

        vm.loadPage(page = 1)
        advanceUntilIdle()
        vm.loadPage(page = 2)
        vm.loadPage(page = 1)
        advanceUntilIdle()

        val state = vm.state.value as MediaFormatViewModel.UiState.Success
        assertMediaIdsOnce(state.items, 1L)
        verify(characterRepository, times(2))
            .getCharacterMedia(id = OWNER_ID, page = 1, perPage = KeyUtil.PAGING_LIMIT, type = null)
        verify(characterRepository, times(1))
            .getCharacterMedia(id = OWNER_ID, page = 2, perPage = KeyUtil.PAGING_LIMIT, type = null)
    }

    @Test
    fun `pre refresh page two failure cannot overwrite refresh state`() = runTest(testDispatcher) {
        stubCharacterPage(id = OWNER_ID, page = 1, media(1L, "TV"))
        stubCharacterFailure(id = OWNER_ID, page = 2, message = "stale failure")
        val vm = viewModel()

        vm.loadPage(page = 1)
        advanceUntilIdle()
        vm.loadPage(page = 2)
        vm.loadPage(page = 1)
        advanceUntilIdle()

        val state = vm.state.value as MediaFormatViewModel.UiState.Success
        assertMediaIdsOnce(state.items, 1L)
        verify(characterRepository, times(2))
            .getCharacterMedia(id = OWNER_ID, page = 1, perPage = KeyUtil.PAGING_LIMIT, type = null)
    }

    @Test
    fun `failed page two retry succeeds and pagination continues without duplication`() = runTest(testDispatcher) {
        stubCharacterPage(id = OWNER_ID, page = 1, media(1L, "TV"))
        stubCharacterFailure(id = OWNER_ID, page = 2, message = "retry me")
        val vm = viewModel()

        vm.loadPage(page = 1)
        advanceUntilIdle()
        vm.loadPage(page = 2)
        advanceUntilIdle()

        var state: MediaFormatViewModel.UiState = vm.state.value
        assertEquals("retry me", (state as MediaFormatViewModel.UiState.Error).message)

        val failedPage = requireNotNull(vm.currentSectionState(characterQuery()))
        assertEquals(2, failedPage.currentPage)
        assertTrue(failedPage.hasLoaded)
        assertEquals("retry me", failedPage.errorMessage)
        assertEquals(listOf(1L), mediaIds(requireNotNull(failedPage.content)))
        assertFalse(failedPage.canRequestNextPage)
        // The failed page was not accepted, so it remains retryable.
        stubCharacterPageWithInfo(id = OWNER_ID, page = 2, hasNextPage = true, media(2L, "TV"))
        stubCharacterPageWithInfo(id = OWNER_ID, page = 3, hasNextPage = false, media(3L, "TV"))
        vm.loadPage(page = 2)
        advanceUntilIdle()

        state = vm.state.value as MediaFormatViewModel.UiState.Success
        assertEquals(listOf(1L, 2L), mediaIds(state.items))
        assertTrue(state.pageInfo?.hasNextPage() ?: false)

        // Continuation after the retry works normally.
        vm.loadPage(page = 3)
        advanceUntilIdle()

        state = vm.state.value as MediaFormatViewModel.UiState.Success
        assertEquals(listOf(1L, 2L, 3L), mediaIds(state.items))
        assertFalse(state.pageInfo?.hasNextPage() ?: true)
        verify(characterRepository, times(2))
            .getCharacterMedia(id = OWNER_ID, page = 2, perPage = KeyUtil.PAGING_LIMIT, type = null)
        verify(characterRepository, times(1))
            .getCharacterMedia(id = OWNER_ID, page = 3, perPage = KeyUtil.PAGING_LIMIT, type = null)
    }

    @Test
    fun `same page concurrent loads cannot duplicate or regress state`() = runTest(testDispatcher) {
        stubCharacterPage(id = OWNER_ID, page = 1, media(1L, "TV"))
        stubCharacterPage(id = OWNER_ID, page = 2, media(2L, "MOVIE"), media(3L, "TV"))
        val vm = viewModel()

        vm.loadPage(page = 1)
        advanceUntilIdle()
        vm.loadPage(page = 2)
        vm.loadPage(page = 2)
        advanceUntilIdle()

        val state = vm.state.value as MediaFormatViewModel.UiState.Success
        assertMediaIdsOnce(state.items, 1L, 2L, 3L)
        verify(characterRepository, times(1))
            .getCharacterMedia(id = OWNER_ID, page = 2, perPage = KeyUtil.PAGING_LIMIT, type = null)
    }

    @Test
    fun `page two and page three apply in order when requested sequentially`() = runTest(testDispatcher) {
        stubCharacterPage(id = OWNER_ID, page = 1, media(1L, "TV"))
        stubCharacterPageWithInfo(id = OWNER_ID, page = 2, hasNextPage = true, media(2L, "TV"))
        stubCharacterPageWithInfo(id = OWNER_ID, page = 3, hasNextPage = false, media(3L, "TV"))
        val vm = viewModel()

        vm.loadPage(page = 1)
        advanceUntilIdle()
        vm.loadPage(page = 2)
        advanceUntilIdle()

        var state = vm.state.value as MediaFormatViewModel.UiState.Success
        assertEquals(listOf(1L, 2L), mediaIds(state.items))
        assertTrue(state.pageInfo?.hasNextPage() ?: false)

        vm.loadPage(page = 3)
        advanceUntilIdle()

        state = vm.state.value as MediaFormatViewModel.UiState.Success
        assertEquals(listOf(1L, 2L, 3L), mediaIds(state.items))
        assertFalse(state.pageInfo?.hasNextPage() ?: true)
    }

    @Test
    fun `page three requested while page two is in flight is deferred and applies in order`() = runTest(testDispatcher) {
        stubCharacterPage(id = OWNER_ID, page = 1, media(1L, "TV"))
        stubCharacterPageWithInfo(id = OWNER_ID, page = 2, hasNextPage = true, media(2L, "TV"))
        stubCharacterPageWithInfo(id = OWNER_ID, page = 3, hasNextPage = false, media(3L, "TV"))
        val vm = viewModel()

        vm.loadPage(page = 1)
        advanceUntilIdle()
        vm.loadPage(page = 2)
        vm.loadPage(page = 3)
        advanceUntilIdle()

        val state = vm.state.value as MediaFormatViewModel.UiState.Success
        // Pages apply strictly in ascending order: page three cannot render before page two.
        assertEquals(listOf(1L, 2L, 3L), mediaIds(state.items))
        // Metadata belongs to the highest accepted page, never a lower page's response.
        assertFalse(state.pageInfo?.hasNextPage() ?: true)
        val order = inOrder(characterRepository)
        order.verify(characterRepository).getCharacterMedia(id = OWNER_ID, page = 2, perPage = KeyUtil.PAGING_LIMIT, type = null)
        order.verify(characterRepository).getCharacterMedia(id = OWNER_ID, page = 3, perPage = KeyUtil.PAGING_LIMIT, type = null)
    }

    @Test
    fun `page three and page four requested while page two is in flight both apply in order`() = runTest(testDispatcher) {
        stubCharacterPage(id = OWNER_ID, page = 1, media(1L, "TV"))
        stubCharacterPageWithInfo(id = OWNER_ID, page = 2, hasNextPage = true, media(2L, "TV"))
        stubCharacterPageWithInfo(id = OWNER_ID, page = 3, hasNextPage = true, media(3L, "TV"))
        stubCharacterPageWithInfo(id = OWNER_ID, page = 4, hasNextPage = false, media(4L, "TV"))
        val vm = viewModel()

        vm.loadPage(page = 1)
        advanceUntilIdle()
        vm.loadPage(page = 2)
        vm.loadPage(page = 3)
        vm.loadPage(page = 4)
        advanceUntilIdle()

        val state = vm.state.value as MediaFormatViewModel.UiState.Success
        // Neither requested page is skipped: both apply in ascending order.
        assertEquals(listOf(1L, 2L, 3L, 4L), mediaIds(state.items))
        assertFalse(state.pageInfo?.hasNextPage() ?: true)
        val order = inOrder(characterRepository)
        order.verify(characterRepository).getCharacterMedia(id = OWNER_ID, page = 2, perPage = KeyUtil.PAGING_LIMIT, type = null)
        order.verify(characterRepository).getCharacterMedia(id = OWNER_ID, page = 3, perPage = KeyUtil.PAGING_LIMIT, type = null)
        order.verify(characterRepository).getCharacterMedia(id = OWNER_ID, page = 4, perPage = KeyUtil.PAGING_LIMIT, type = null)
    }

    @Test
    fun `direct page four after settled page one is queued and pages two and three drain it in order`() = runTest(testDispatcher) {
        stubCharacterPage(id = OWNER_ID, page = 1, media(1L, "TV"))
        stubCharacterPageWithInfo(id = OWNER_ID, page = 2, hasNextPage = true, media(2L, "TV"))
        stubCharacterPageWithInfo(id = OWNER_ID, page = 3, hasNextPage = true, media(3L, "TV"))
        stubCharacterPageWithInfo(id = OWNER_ID, page = 4, hasNextPage = false, media(4L, "TV"))
        val vm = viewModel()

        vm.loadPage(page = 1)
        advanceUntilIdle()
        // Page four is not the next contiguous page, so it must be queued, not launched.
        vm.loadPage(page = 4)
        advanceUntilIdle()

        var state = vm.state.value as MediaFormatViewModel.UiState.Success
        assertEquals(listOf(1L), mediaIds(state.items))
        verify(characterRepository, never()).getCharacterMedia(id = OWNER_ID, page = 4, perPage = KeyUtil.PAGING_LIMIT, type = null)

        // Requesting the missing pages drains the queue strictly in order.
        vm.loadPage(page = 2)
        advanceUntilIdle()
        vm.loadPage(page = 3)
        advanceUntilIdle()

        state = vm.state.value as MediaFormatViewModel.UiState.Success
        assertEquals(listOf(1L, 2L, 3L, 4L), mediaIds(state.items))
        assertFalse(state.pageInfo?.hasNextPage() ?: true)
        val order = inOrder(characterRepository)
        order.verify(characterRepository).getCharacterMedia(id = OWNER_ID, page = 2, perPage = KeyUtil.PAGING_LIMIT, type = null)
        order.verify(characterRepository).getCharacterMedia(id = OWNER_ID, page = 3, perPage = KeyUtil.PAGING_LIMIT, type = null)
        order.verify(characterRepository).getCharacterMedia(id = OWNER_ID, page = 4, perPage = KeyUtil.PAGING_LIMIT, type = null)
    }

    @Test
    fun `page four without page three is retained until page three is requested`() = runTest(testDispatcher) {
        stubCharacterPage(id = OWNER_ID, page = 1, media(1L, "TV"))
        stubCharacterPageWithInfo(id = OWNER_ID, page = 2, hasNextPage = true, media(2L, "TV"))
        stubCharacterPageWithInfo(id = OWNER_ID, page = 3, hasNextPage = true, media(3L, "TV"))
        stubCharacterPageWithInfo(id = OWNER_ID, page = 4, hasNextPage = false, media(4L, "TV"))
        val vm = viewModel()

        vm.loadPage(page = 1)
        advanceUntilIdle()
        vm.loadPage(page = 2)
        vm.loadPage(page = 4)
        advanceUntilIdle()

        var state = vm.state.value as MediaFormatViewModel.UiState.Success
        assertEquals(listOf(1L, 2L), mediaIds(state.items))
        verify(characterRepository, never()).getCharacterMedia(id = OWNER_ID, page = 4, perPage = KeyUtil.PAGING_LIMIT, type = null)

        vm.loadPage(page = 3)
        advanceUntilIdle()

        state = vm.state.value as MediaFormatViewModel.UiState.Success
        assertEquals(listOf(1L, 2L, 3L, 4L), mediaIds(state.items))
        val order = inOrder(characterRepository)
        order.verify(characterRepository).getCharacterMedia(id = OWNER_ID, page = 3, perPage = KeyUtil.PAGING_LIMIT, type = null)
        order.verify(characterRepository).getCharacterMedia(id = OWNER_ID, page = 4, perPage = KeyUtil.PAGING_LIMIT, type = null)
    }

    @Test
    fun `terminal page two clears queued pages and page three is never requested`() = runTest(testDispatcher) {
        stubCharacterPage(id = OWNER_ID, page = 1, media(1L, "TV"))
        stubCharacterPageWithInfo(id = OWNER_ID, page = 2, hasNextPage = false)
        stubCharacterPage(id = OWNER_ID, page = 3, media(3L, "TV"))
        val vm = viewModel()

        vm.loadPage(page = 1)
        advanceUntilIdle()
        vm.loadPage(page = 2)
        vm.loadPage(page = 3)
        advanceUntilIdle()

        val state = vm.state.value as MediaFormatViewModel.UiState.Success
        assertMediaIdsOnce(state.items, 1L)
        assertTrue(state.isEmpty)
        assertFalse(state.pageInfo?.hasNextPage() ?: true)
        verify(characterRepository, never()).getCharacterMedia(id = OWNER_ID, page = 3, perPage = KeyUtil.PAGING_LIMIT, type = null)
    }

    @Test
    fun `page three requested after terminal page two is rejected without a repository call`() = runTest(testDispatcher) {
        stubCharacterPage(id = OWNER_ID, page = 1, media(1L, "TV"))
        stubCharacterPageWithInfo(id = OWNER_ID, page = 2, hasNextPage = false)
        stubCharacterPage(id = OWNER_ID, page = 3, media(3L, "TV"))
        val vm = viewModel()

        vm.loadPage(page = 1)
        advanceUntilIdle()
        vm.loadPage(page = 2)
        advanceUntilIdle()

        val before = vm.state.value as MediaFormatViewModel.UiState.Success
        assertTrue(before.isEmpty)
        assertFalse(before.pageInfo?.hasNextPage() ?: true)

        // The generation ended with page two: a later page three must be rejected.
        vm.loadPage(page = 3)
        advanceUntilIdle()

        val state = vm.state.value as MediaFormatViewModel.UiState.Success
        assertEquals(before, state)
        verify(characterRepository, never()).getCharacterMedia(id = OWNER_ID, page = 3, perPage = KeyUtil.PAGING_LIMIT, type = null)
    }

    @Test
    fun `lower page retry after accepted progress is ignored and metadata is preserved`() = runTest(testDispatcher) {
        stubCharacterPage(id = OWNER_ID, page = 1, media(1L, "TV"))
        stubCharacterPageWithInfo(id = OWNER_ID, page = 2, hasNextPage = true, media(2L, "TV"))
        stubCharacterPageWithInfo(id = OWNER_ID, page = 3, hasNextPage = true, media(3L, "TV"))
        val vm = viewModel()

        vm.loadPage(page = 1)
        advanceUntilIdle()
        vm.loadPage(page = 2)
        vm.loadPage(page = 3)
        advanceUntilIdle()

        val before = vm.state.value as MediaFormatViewModel.UiState.Success
        assertEquals(listOf(1L, 2L, 3L), mediaIds(before.items))
        assertTrue(before.pageInfo?.hasNextPage() ?: false)

        // A retry of the already accepted page two cannot change state or metadata.
        vm.loadPage(page = 2)
        advanceUntilIdle()

        val state = vm.state.value as MediaFormatViewModel.UiState.Success
        assertEquals(before, state)
        verify(characterRepository, times(1)).getCharacterMedia(id = OWNER_ID, page = 2, perPage = KeyUtil.PAGING_LIMIT, type = null)
        verify(characterRepository, times(1)).getCharacterMedia(id = OWNER_ID, page = 3, perPage = KeyUtil.PAGING_LIMIT, type = null)
    }

    @Test
    fun `page three is launched only after a suspended page two response is released`() = runTest(testDispatcher) {
        // A real repository over a fake service: page two's response signals entry and
        // then blocks on a latch, so it is genuinely in flight while page three is requested.
        val service = GatedCharacterService()
        characterRepository = CharacterRepository(service, testDispatcher)
        val vm = viewModel()

        service.stubPage(page = 1, data = characterMediaData(media = arrayOf(media(1L, "TV"))))
        service.stubPage(page = 2, data = characterMediaData(page = 2, hasNextPage = true, media = arrayOf(media(2L, "TV"))))
        service.stubPage(page = 3, data = characterMediaData(page = 3, hasNextPage = false, media = arrayOf(media(3L, "TV"))))
        service.holdPage(2)

        vm.loadPage(page = 1)
        advanceUntilIdle()
        vm.loadPage(page = 2)
        vm.loadPage(page = 3)

        // The scheduler is driven from a helper thread; page two's response blocks there
        // after signalling entry, so the main thread can assert and release it deterministically.
        val worker = thread { testScheduler.advanceUntilIdle() }
        assertTrue("page two response was never entered", service.awaitEntry(LATCH_TIMEOUT_MILLIS))
        assertTrue("page three must not be requested while page two is held", 3 !in service.requestedPages)
        service.releasePage()
        worker.join(LATCH_TIMEOUT_MILLIS)
        assertFalse("scheduler worker did not finish after page two was released", worker.isAlive)

        val state = vm.state.value as MediaFormatViewModel.UiState.Success
        assertEquals(listOf(1L, 2L, 3L), mediaIds(state.items))
        assertFalse(state.pageInfo?.hasNextPage() ?: true)
        // Page three was requested only after page two's response was released and applied.
        assertEquals(listOf(1, 2, 3), service.requestedPages)
    }

    @Test
    fun `unrelated query results cannot merge into the active snapshot`() = runTest(testDispatcher) {
        // Query A: character id 1. Query B: character id 2.
        stubCharacterPage(id = OWNER_ID, page = 1, media(1L, "TV"), media(2L, "TV"))
        stubCharacterPage(id = OWNER_ID, page = 2, media(3L, "TV"))
        stubCharacterPage(id = OTHER_ID, page = 1, media(10L, "TV"))
        stubCharacterPage(id = OTHER_ID, page = 2, media(11L, "TV"))
        val vm = viewModel()

        vm.loadPage(page = 1)
        advanceUntilIdle()
        // Query A page two is in flight when the host switches to query B.
        vm.loadPage(page = 2)
        vm.loadPage(id = OTHER_ID, page = 1)
        advanceUntilIdle()

        var state = vm.state.value as MediaFormatViewModel.UiState.Success
        assertMediaIdsOnce(state.items, 10L)

        // A stray page two for query A after the switch must not merge.
        vm.loadPage(page = 2)
        vm.loadPage(id = OTHER_ID, page = 2)
        advanceUntilIdle()

        state = vm.state.value as MediaFormatViewModel.UiState.Success
        assertMediaIdsOnce(state.items, 10L, 11L)
        verify(characterRepository, times(1)).getCharacterMedia(id = OWNER_ID, page = 2, perPage = KeyUtil.PAGING_LIMIT, type = null)
        verify(characterRepository, times(1)).getCharacterMedia(id = OTHER_ID, page = 2, perPage = KeyUtil.PAGING_LIMIT, type = null)
    }

    @Test
    fun `re collected state flow success renders complete snapshot by replacement not append`() = runTest(testDispatcher) {
        stubCharacterPage(id = OWNER_ID, page = 1, media(1L, "TV"), media(2L, "TV"))
        stubCharacterPage(id = OWNER_ID, page = 2, media(3L, "MOVIE"), media(4L, "TV"))
        val vm = viewModel()

        vm.loadPage(page = 1)
        advanceUntilIdle()
        vm.loadPage(page = 2)
        advanceUntilIdle()

        // A fresh collector (e.g. a fragment re-entering STARTED) replays the current
        // Success; it must be the complete snapshot, never an append delta.
        val replayed = vm.state.take(1).toList()
        val success = replayed.filterIsInstance<MediaFormatViewModel.UiState.Success>()
        assertEquals(1, success.size)
        assertEquals(vm.state.value, success.single())
        assertMediaIdsOnce(success.single().items, 1L, 2L, 3L, 4L)
    }

    @Test
    fun `staff request path preserves onList and mediaType arguments`() = runTest(testDispatcher) {
        doReturn(Result.success(staffPage(media(1L, "TV"))))
            .`when`(staffRepository)
            .getStaffMedia(id = OWNER_ID, onList = true, page = 1, perPage = KeyUtil.PAGING_LIMIT, type = MediaType.ANIME)
        val vm = viewModel()
        val query = staffQuery(OWNER_ID, onList = true, mediaType = MediaType.ANIME)

        vm.load(query, page = 1)
        advanceUntilIdle()

        val state = vm.state.value as MediaFormatViewModel.UiState.Success
        assertMediaIdsOnce(state.items, 1L)
        val replay = requireNotNull(vm.currentSectionState(query))
        assertEquals(listOf(1L), mediaIds(requireNotNull(replay.content)))
        assertTrue(vm.currentSectionState(staffQuery(OWNER_ID, onList = false, mediaType = MediaType.ANIME)) == null)
        assertTrue(vm.currentSectionState(staffQuery(OWNER_ID, onList = true, mediaType = MediaType.MANGA)) == null)
        verify(staffRepository)
            .getStaffMedia(id = OWNER_ID, onList = true, page = 1, perPage = KeyUtil.PAGING_LIMIT, type = MediaType.ANIME)
    }

    private fun viewModel() = MediaFormatViewModel(
        characterRepository = characterRepository,
        staffRepository = staffRepository,
    )

    private fun characterQuery(
        id: Long = OWNER_ID,
        mediaType: MediaType? = null,
    ) = MediaFormatViewModel.Query(MediaFormatViewModel.Owner.Character(id), mediaType)

    private fun staffQuery(
        id: Long,
        onList: Boolean?,
        mediaType: MediaType?,
    ) = MediaFormatViewModel.Query(MediaFormatViewModel.Owner.Staff(id, onList), mediaType)

    private fun MediaFormatViewModel.loadPage(
        id: Long = OWNER_ID,
        mediaType: MediaType? = null,
        page: Int,
    ) = load(characterQuery(id, mediaType), page)

    private fun media(
        id: Long,
        format: String,
    ): MediaBase = MediaBase().apply {
        this.id = id
        this.format = format
    }

    private fun characterPage(vararg media: MediaBase): ConnectionContainer<PageContainer<MediaBase>> = ConnectionContainer<PageContainer<MediaBase>>().apply {
        connection =
            PageContainer<MediaBase>().apply {
                pageData = media.toList()
            }
    }

    private fun characterPageWithInfo(
        page: Int,
        hasNextPage: Boolean,
        vararg media: MediaBase,
    ): ConnectionContainer<PageContainer<MediaBase>> = ConnectionContainer<PageContainer<MediaBase>>().apply {
        connection =
            PageContainer<MediaBase>().apply {
                pageData = media.toList()
                this.pageInfo = PageInfo(total = 0, perPage = 0, currentPage = page, hasNextPageValue = hasNextPage)
            }
    }

    private fun characterMediaData(
        page: Int? = null,
        hasNextPage: Boolean? = null,
        vararg media: MediaBase,
    ): CharacterMediaData = CharacterMediaData(
        character = CharacterMediaData.Character(
            media = CharacterMediaData.CharacterMedia(
                nodes = media.map { entity ->
                    CharacterMediaData.CharacterMediaNodes(
                        id = entity.id.toInt(),
                        title = null,
                        coverImage = null,
                        bannerImage = null,
                        type = null,
                        format = entity.format?.let { format -> MediaFormat.entries.firstOrNull { it.name == format } },
                        season = null,
                        status = null,
                        siteUrl = null,
                        meanScore = null,
                        averageScore = null,
                        startDate = null,
                        endDate = null,
                        episodes = null,
                        chapters = null,
                        volumes = null,
                        isAdult = null,
                        isFavourite = false,
                        nextAiringEpisode = null,
                        mediaListEntry = null,
                        updatedAt = null,
                    )
                },
                pageInfo = if (page != null) {
                    CharacterMediaData.CharacterMediaPageInfo(
                        currentPage = page,
                        hasNextPage = hasNextPage,
                        lastPage = null,
                        perPage = null,
                        total = null,
                    )
                } else {
                    null
                },
            ),
        ),
    )

    private fun staffPage(vararg media: MediaBase): ConnectionContainer<PageContainer<MediaBase>> = characterPage(*media)

    private suspend fun stubCharacterPage(
        id: Long,
        page: Int,
        vararg media: MediaBase,
    ) {
        doReturn(Result.success(characterPage(*media)))
            .`when`(characterRepository)
            .getCharacterMedia(id = id, page = page, perPage = KeyUtil.PAGING_LIMIT, type = null)
    }

    private suspend fun stubCharacterPageWithInfo(
        id: Long,
        page: Int,
        hasNextPage: Boolean,
        vararg media: MediaBase,
    ) {
        doReturn(Result.success(characterPageWithInfo(page = page, hasNextPage = hasNextPage, *media)))
            .`when`(characterRepository)
            .getCharacterMedia(id = id, page = page, perPage = KeyUtil.PAGING_LIMIT, type = null)
    }

    private suspend fun stubCharacterEmpty(
        id: Long,
        page: Int,
    ) {
        doReturn(Result.success(characterPage()))
            .`when`(characterRepository)
            .getCharacterMedia(id = id, page = page, perPage = KeyUtil.PAGING_LIMIT, type = null)
    }

    private suspend fun stubCharacterFailure(
        id: Long,
        page: Int,
        message: String,
    ) {
        doReturn(Result.failure<ConnectionContainer<PageContainer<MediaBase>>>(RuntimeException(message)))
            .`when`(characterRepository)
            .getCharacterMedia(id = id, page = page, perPage = KeyUtil.PAGING_LIMIT, type = null)
    }

    private fun mediaIds(items: List<RecyclerItem>): List<Long> = items.filterIsInstance<MediaBase>().map { it.id }

    private fun assertMediaIdsOnce(
        items: List<RecyclerItem>,
        vararg expectedIds: Long,
    ) {
        val ids = mediaIds(items)
        assertEquals(expectedIds.size, ids.size)
        assertEquals(expectedIds.sorted().toList(), ids.sorted())
    }

    private companion object {
        const val OWNER_ID = 1L
        const val OTHER_ID = 2L
        const val LATCH_TIMEOUT_MILLIS = 5_000L
    }
}

/**
 * Fake [CharacterService] serving per-page fixtures through a real [CharacterRepository].
 * A single page can be held mid-response: its suspend call signals entry on a latch, then
 * blocks on a release latch, so its reply is genuinely in flight while later pages
 * are requested. Requests are recorded in arrival order.
 */
private class GatedCharacterService : CharacterService {

    private val fixtures = mutableMapOf<Int, GraphQLResponse<CharacterMediaData>>()
    private var heldPage: Int? = null
    private var entry: CountDownLatch = CountDownLatch(0)
    private var release: CountDownLatch = CountDownLatch(0)

    val requestedPages = CopyOnWriteArrayList<Int>()

    fun stubPage(
        page: Int,
        data: CharacterMediaData,
    ) {
        fixtures[page] = GraphQLResponse(data = GraphQLData.Present(data), errors = emptyList())
    }

    fun holdPage(page: Int) {
        heldPage = page
        entry = CountDownLatch(1)
        release = CountDownLatch(1)
    }

    /** Blocks up to [timeoutMillis] for the held page's response to be entered; false if it never was. */
    fun awaitEntry(timeoutMillis: Long): Boolean = entry.await(timeoutMillis, TimeUnit.MILLISECONDS)

    fun releasePage() {
        release.countDown()
    }

    override suspend fun getCharacterMedia(
        request: GraphQLOperationRequest<CharacterMediaVariables>,
    ): Response<GraphQLResponse<CharacterMediaData>> {
        val page = request.variables?.page ?: 0
        requestedPages.add(page)
        if (heldPage == page) {
            entry.countDown()
            if (!release.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)) {
                error("page $page response was never released")
            }
        }
        val fixture = fixtures[page] ?: error("no fixture for page $page")
        return Response.success(fixture)
    }

    override suspend fun getCharacterBase(request: GraphQLOperationRequest<CharacterBaseVariables>): Response<GraphQLResponse<CharacterBaseData>> = error("unused")

    override suspend fun getCharacterOverview(request: GraphQLOperationRequest<CharacterOverviewVariables>): Response<GraphQLResponse<CharacterOverviewData>> = error("unused")

    override suspend fun getCharacterActors(request: GraphQLOperationRequest<CharacterActorsVariables>): Response<GraphQLResponse<CharacterActorsData>> = error("unused")

    private companion object {
        const val TIMEOUT_MILLIS = 5_000L
    }
}
