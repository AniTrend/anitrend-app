package com.mxt.anitrend.viewmodel

import com.mxt.anitrend.data.store.mutation.MutationResult
import com.mxt.anitrend.domain.model.ToggleUserFollowCommand
import com.mxt.anitrend.domain.user.interactor.ToggleUserFollowInteractor
import com.mxt.anitrend.model.entity.base.UserBase
import com.mxt.anitrend.model.entity.container.body.PageContainer
import com.mxt.anitrend.repository.UserRepository
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify

@OptIn(ExperimentalCoroutinesApi::class)
class UserListViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var userRepository: UserRepository
    private lateinit var toggleUserFollowInteractor: ToggleUserFollowInteractor

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        userRepository = mock(UserRepository::class.java)
        toggleUserFollowInteractor = mock(ToggleUserFollowInteractor::class.java)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `loadFollowers emits tagged Success from repository result`() = runTest {
        val query = UserListViewModel.Query(
            userId = 9L,
            listType = UserListViewModel.ListType.FOLLOWERS,
            perPage = 50,
        )
        val page = PageContainer<UserBase>().apply {
            pageData = listOf(
                UserBase().apply {
                    id = 1L
                    name = "Follower"
                },
            )
        }
        doReturn(Result.success(page))
            .`when`(userRepository)
            .getFollowers(id = 9L, page = 1, perPage = 50)

        val vm = UserListViewModel(
            userRepository = userRepository,
            toggleUserFollowInteractor = toggleUserFollowInteractor,
        )

        vm.load(query = query, page = 1)

        val state = vm.state.value as UserListViewModel.UiState.Success
        assertEquals(query, state.request.query)
        assertEquals(1, state.request.page)
        assertEquals(1L, state.container.pageData.first().id)
        verify(userRepository).getFollowers(id = 9L, page = 1, perPage = 50)
    }

    @Test
    fun `loadFollowing emits tagged Success from repository result`() = runTest {
        val query = UserListViewModel.Query(
            userId = 9L,
            listType = UserListViewModel.ListType.FOLLOWING,
            perPage = 50,
        )
        val page = PageContainer<UserBase>().apply {
            pageData = listOf(
                UserBase().apply {
                    id = 2L
                    name = "Following"
                },
            )
        }
        doReturn(Result.success(page))
            .`when`(userRepository)
            .getFollowing(id = 9L, page = 2, perPage = 50)

        val vm = UserListViewModel(
            userRepository = userRepository,
            toggleUserFollowInteractor = toggleUserFollowInteractor,
        )

        vm.load(query = query, page = 2)

        val state = vm.state.value as UserListViewModel.UiState.Success
        assertEquals(query, state.request.query)
        assertEquals(2, state.request.page)
        assertEquals(2L, state.container.pageData.first().id)
        verify(userRepository).getFollowing(id = 9L, page = 2, perPage = 50)
    }

    @Test
    fun `loadFollowers emits tagged Error from repository failure`() = runTest {
        val query = UserListViewModel.Query(
            userId = 9L,
            listType = UserListViewModel.ListType.FOLLOWERS,
            perPage = 50,
        )
        doReturn(Result.failure<PageContainer<UserBase>>(RuntimeException("Followers failed")))
            .`when`(userRepository)
            .getFollowers(id = 9L, page = 1, perPage = 50)

        val vm = UserListViewModel(
            userRepository = userRepository,
            toggleUserFollowInteractor = toggleUserFollowInteractor,
        )

        vm.load(query = query, page = 1)

        val state = vm.state.value as UserListViewModel.UiState.Error
        assertEquals(query, state.request.query)
        assertEquals(1, state.request.page)
        assertEquals("Followers failed", state.message)
    }

    @Test
    fun `loadFollowing emits tagged Error from repository failure`() = runTest {
        val query = UserListViewModel.Query(
            userId = 9L,
            listType = UserListViewModel.ListType.FOLLOWING,
            perPage = 50,
        )
        doReturn(Result.failure<PageContainer<UserBase>>(RuntimeException("Network failed")))
            .`when`(userRepository)
            .getFollowing(id = 9L, page = 1, perPage = 50)

        val vm = UserListViewModel(
            userRepository = userRepository,
            toggleUserFollowInteractor = toggleUserFollowInteractor,
        )

        vm.load(query = query, page = 1)

        val state = vm.state.value as UserListViewModel.UiState.Error
        assertEquals(query, state.request.query)
        assertEquals(1, state.request.page)
        assertEquals("Network failed", state.message)
    }

    @Test
    fun `late old user and category success cannot replace the active query`() = runTest(testDispatcher) {
        val oldResponse = CompletableDeferred<Result<PageContainer<UserBase>>>()
        doAnswer { invocation ->
            val continuation =
                invocation.rawArguments.last() as Continuation<Result<PageContainer<UserBase>>>
            backgroundScope.launch { continuation.resume(oldResponse.await()) }
            COROUTINE_SUSPENDED
        }.`when`(userRepository)
            .getFollowers(id = 9L, page = 1, perPage = 50)
        val currentPage = PageContainer<UserBase>().apply {
            pageData = listOf(
                UserBase().apply {
                    id = 20L
                    name = "Current following"
                },
            )
        }
        doReturn(Result.success(currentPage))
            .`when`(userRepository)
            .getFollowing(id = 20L, page = 1, perPage = 50)

        val vm = UserListViewModel(userRepository, toggleUserFollowInteractor)
        val oldRequest = vm.load(
            query = UserListViewModel.Query(9L, UserListViewModel.ListType.FOLLOWERS, 50),
            page = 1,
        )
        val currentRequest = vm.load(
            query = UserListViewModel.Query(20L, UserListViewModel.ListType.FOLLOWING, 50),
            page = 1,
        )
        assertTrue(currentRequest.requestId > oldRequest.requestId)
        assertEquals(currentRequest, (vm.state.value as UserListViewModel.UiState.Success).request)

        oldResponse.complete(
            Result.success(
                PageContainer<UserBase>().apply {
                    pageData = listOf(
                        UserBase().apply {
                            id = 9L
                            name = "Stale follower"
                        },
                    )
                },
            ),
        )
        advanceUntilIdle()

        val finalState = vm.state.value as UserListViewModel.UiState.Success
        assertEquals(currentRequest, finalState.request)
        assertEquals(20L, finalState.container.pageData.single().id)
    }

    @Test
    fun `late failed append cannot replace a newer same-query refresh`() = runTest(testDispatcher) {
        val latePageFailure = CompletableDeferred<Result<PageContainer<UserBase>>>()
        doAnswer { invocation ->
            val continuation =
                invocation.rawArguments.last() as Continuation<Result<PageContainer<UserBase>>>
            backgroundScope.launch { continuation.resume(latePageFailure.await()) }
            COROUTINE_SUSPENDED
        }.`when`(userRepository)
            .getFollowers(id = 9L, page = 2, perPage = 50)
        val refreshedPage = PageContainer<UserBase>().apply {
            pageData = listOf(
                UserBase().apply {
                    id = 99L
                    name = "Refreshed"
                },
            )
        }
        doReturn(Result.success(refreshedPage))
            .`when`(userRepository)
            .getFollowers(id = 9L, page = 1, perPage = 50)

        val vm = UserListViewModel(userRepository, toggleUserFollowInteractor)
        val query = UserListViewModel.Query(9L, UserListViewModel.ListType.FOLLOWERS, 50)
        val failedAppend = vm.load(query = query, page = 2)
        val refresh = vm.load(query = query, page = 1)
        assertTrue(refresh.requestId > failedAppend.requestId)

        latePageFailure.complete(Result.failure(RuntimeException("late append failure")))
        advanceUntilIdle()

        val finalState = vm.state.value as UserListViewModel.UiState.Success
        assertEquals(refresh, finalState.request)
        assertEquals(99L, finalState.container.pageData.single().id)
    }

    @Test
    fun `pending follow toggles are independent by user and repeated requests are ignored`() = runTest(testDispatcher) {
        val firstResult = CompletableDeferred<MutationResult>()
        val secondResult = CompletableDeferred<MutationResult>()
        doAnswer { invocation ->
            val continuation = invocation.rawArguments.last() as Continuation<MutationResult>
            backgroundScope.launch { continuation.resume(firstResult.await()) }
            COROUTINE_SUSPENDED
        }.`when`(toggleUserFollowInteractor).invoke(ToggleUserFollowCommand(userId = 7L))
        doAnswer { invocation ->
            val continuation = invocation.rawArguments.last() as Continuation<MutationResult>
            backgroundScope.launch { continuation.resume(secondResult.await()) }
            COROUTINE_SUSPENDED
        }.`when`(toggleUserFollowInteractor).invoke(ToggleUserFollowCommand(userId = 9L))

        val viewModel = UserListViewModel(userRepository, toggleUserFollowInteractor)
        val firstToggle = viewModel.toggleFollow(7L)
        val duplicateToggle = viewModel.toggleFollow(7L)
        val unrelatedToggle = viewModel.toggleFollow(9L)
        advanceUntilIdle()

        assertTrue(firstToggle != null)
        assertNull(duplicateToggle)
        assertTrue(unrelatedToggle != null)
        assertEquals(setOf(7L, 9L), viewModel.pendingFollowIds.value)
        verify(toggleUserFollowInteractor, times(1)).invoke(ToggleUserFollowCommand(userId = 7L))
        verify(toggleUserFollowInteractor, times(1)).invoke(ToggleUserFollowCommand(userId = 9L))

        firstResult.complete(MutationResult.Failure(message = "offline"))
        advanceUntilIdle()
        assertEquals(setOf(9L), viewModel.pendingFollowIds.value)

        secondResult.complete(MutationResult.Success)
        advanceUntilIdle()
        assertTrue(viewModel.pendingFollowIds.value.isEmpty())
    }
}
