package com.mxt.anitrend.viewmodel

import com.mxt.anitrend.model.entity.anilist.edge.MediaEdge
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.model.entity.container.attribute.PageInfo
import com.mxt.anitrend.model.entity.container.body.ConnectionContainer
import com.mxt.anitrend.model.entity.container.body.EdgeContainer
import com.mxt.anitrend.repository.StaffRepository
import com.mxt.anitrend.util.KeyUtil
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.never

@OptIn(ExperimentalCoroutinesApi::class)
class MediaStaffRoleViewModelTest {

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
    fun `snapshot preserves distinct staff role groups across pages`() = runTest {
        val pageOne = staffPage(1, true, mediaRoleEdge(10L, "Story"))
        val pageTwo =
            staffPage(
                2,
                true,
                mediaRoleEdge(10L, "Story"),
                mediaRoleEdge(10L, "Art"),
                mediaRoleEdge(20L, "Story"),
            )
        doReturn(Result.success(pageOne))
            .`when`(staffRepository)
            .getStaffRoles(id = 1L, onList = false, page = 1, perPage = KeyUtil.PAGING_LIMIT)
        doReturn(Result.success(pageTwo))
            .`when`(staffRepository)
            .getStaffRoles(id = 1L, onList = false, page = 2, perPage = KeyUtil.PAGING_LIMIT)
        val vm = MediaStaffRoleViewModel(staffRepository = staffRepository)
        val query = MediaStaffRoleViewModel.Query(staffId = 1L, onList = false)

        vm.load(query, page = 1)
        vm.load(query, page = 2)

        val state = vm.state.value as MediaStaffRoleViewModel.UiState.Success
        assertEquals(
            setOf("Story" to 10L, "Art" to 10L, "Story" to 20L),
            state.content.connection?.edges.orEmpty().map { it.staffRole.orEmpty() to it.node.id }.toSet(),
        )
        assertEquals(2, state.page)
        assertTrue(vm.currentSectionState(query)?.canRequestNextPage == true)
    }

    @Test
    fun `failed continuation reports its page and retains the accepted snapshot`() = runTest {
        doReturn(Result.success(staffPage(1, true, mediaRoleEdge(10L, "Story"))))
            .`when`(staffRepository)
            .getStaffRoles(id = 1L, onList = false, page = 1, perPage = KeyUtil.PAGING_LIMIT)
        doReturn(Result.failure<ConnectionContainer<EdgeContainer<MediaEdge>>>(RuntimeException("Staff role failed")))
            .`when`(staffRepository)
            .getStaffRoles(id = 1L, onList = false, page = 2, perPage = KeyUtil.PAGING_LIMIT)
        val vm = MediaStaffRoleViewModel(staffRepository = staffRepository)
        val query = MediaStaffRoleViewModel.Query(staffId = 1L, onList = false)

        vm.load(query, page = 1)
        vm.load(query, page = 2)

        val state = vm.state.value as MediaStaffRoleViewModel.UiState.Error
        assertEquals("Staff role failed", state.message)
        assertEquals(2, state.page)
        assertEquals(query, state.query)
        assertEquals(2, vm.currentSectionState(query)?.currentPage)
    }

    @Test
    fun `higher page cannot start a query or skip the next accepted page`() = runTest {
        doReturn(Result.success(staffPage(1, true, mediaRoleEdge(10L, "Story"))))
            .`when`(staffRepository)
            .getStaffRoles(id = 1L, onList = true, page = 1, perPage = KeyUtil.PAGING_LIMIT)
        val vm = MediaStaffRoleViewModel(staffRepository)
        val query = MediaStaffRoleViewModel.Query(staffId = 1L, onList = true)

        vm.load(query, page = 3)
        assertTrue(vm.currentSectionState(query) == null)
        vm.load(query, page = 1)
        vm.load(query, page = 3)

        val state = vm.state.value as MediaStaffRoleViewModel.UiState.Success
        assertEquals(1, state.page)
        assertEquals(listOf("Story" to 10L), state.content.connection?.edges.orEmpty().map { it.staffRole.orEmpty() to it.node.id })
        verify(staffRepository, never()).getStaffRoles(id = 1L, onList = true, page = 3, perPage = KeyUtil.PAGING_LIMIT)
    }

    @Test
    fun `duplicate-only page closes the continuation gate`() = runTest {
        doReturn(Result.success(staffPage(1, true, mediaRoleEdge(10L, "Story"))))
            .`when`(staffRepository)
            .getStaffRoles(id = 1L, onList = false, page = 1, perPage = KeyUtil.PAGING_LIMIT)
        doReturn(Result.success(staffPage(2, true, mediaRoleEdge(10L, "Story"))))
            .`when`(staffRepository)
            .getStaffRoles(id = 1L, onList = false, page = 2, perPage = KeyUtil.PAGING_LIMIT)
        val vm = MediaStaffRoleViewModel(staffRepository)
        val query = MediaStaffRoleViewModel.Query(staffId = 1L, onList = false)

        vm.load(query, page = 1)
        vm.load(query, page = 2)
        vm.load(query, page = 3)

        val state = requireNotNull(vm.currentSectionState(query))
        assertEquals(2, state.currentPage)
        assertFalse(state.canRequestNextPage)
        verify(staffRepository, never()).getStaffRoles(id = 1L, onList = false, page = 3, perPage = KeyUtil.PAGING_LIMIT)
    }

    @Test
    fun `invalidating a changed on list query clears its current snapshot`() = runTest {
        doReturn(Result.success(staffPage(1, true, mediaRoleEdge(10L, "Story"))))
            .`when`(staffRepository)
            .getStaffRoles(id = 1L, onList = true, page = 1, perPage = KeyUtil.PAGING_LIMIT)
        val vm = MediaStaffRoleViewModel(staffRepository = staffRepository)
        val query = MediaStaffRoleViewModel.Query(staffId = 1L, onList = true)

        vm.load(query, page = 1)
        assertTrue(vm.currentSectionState(query) != null)

        vm.invalidate()

        assertFalse(vm.currentSectionState(query) != null)
        assertTrue(vm.state.value is MediaStaffRoleViewModel.UiState.Loading)
    }

    @Test
    fun `late response for previous on list filter cannot replace active role snapshot`() = runTest(testDispatcher) {
        val oldResponse = CompletableDeferred<Result<ConnectionContainer<EdgeContainer<MediaEdge>>>>()
        doAnswer { invocation ->
            @Suppress("UNCHECKED_CAST")
            val continuation =
                invocation.rawArguments.last() as Continuation<Result<ConnectionContainer<EdgeContainer<MediaEdge>>>>
            backgroundScope.launch { continuation.resume(oldResponse.await()) }
            COROUTINE_SUSPENDED
        }.`when`(staffRepository)
            .getStaffRoles(id = 1L, onList = false, page = 1, perPage = KeyUtil.PAGING_LIMIT)
        doReturn(Result.success(staffPage(1, false, mediaRoleEdge(20L, "Art"))))
            .`when`(staffRepository)
            .getStaffRoles(id = 1L, onList = true, page = 1, perPage = KeyUtil.PAGING_LIMIT)
        val vm = MediaStaffRoleViewModel(staffRepository)
        val activeQuery = MediaStaffRoleViewModel.Query(staffId = 1L, onList = true)

        vm.load(MediaStaffRoleViewModel.Query(staffId = 1L, onList = false), page = 1)
        vm.load(activeQuery, page = 1)
        oldResponse.complete(Result.success(staffPage(1, false, mediaRoleEdge(10L, "Story"))))
        runCurrent()

        val state = vm.state.value as MediaStaffRoleViewModel.UiState.Success
        assertEquals(activeQuery, state.query)
        assertEquals(
            listOf("Art" to 20L),
            state.content.connection?.edges.orEmpty().map { it.staffRole.orEmpty() to it.node.id },
        )
        assertEquals(null, vm.currentSectionState(MediaStaffRoleViewModel.Query(staffId = 1L, onList = false)))
    }
    private fun mediaRoleEdge(mediaId: Long, staffRole: String): MediaEdge = MediaEdge().apply {
        node = MediaBase().apply {
            id = mediaId
            type = "MANGA"
            format = "MANGA"
        }
        this.staffRole = staffRole
    }

    private fun staffPage(
        page: Int,
        hasNextPage: Boolean,
        vararg edges: MediaEdge,
    ): ConnectionContainer<EdgeContainer<MediaEdge>> = ConnectionContainer<EdgeContainer<MediaEdge>>().apply {
        connection = EdgeContainer<MediaEdge>().apply {
            this.edges = edges.toList()
            pageInfo = PageInfo(total = 80, perPage = KeyUtil.PAGING_LIMIT, currentPage = page, hasNextPageValue = hasNextPage)
        }
    }
}
