package com.mxt.anitrend.viewmodel

import com.mxt.anitrend.data.store.mutation.MutationResult
import com.mxt.anitrend.domain.model.ToggleUserFollowCommand
import com.mxt.anitrend.domain.model.UserRecord
import com.mxt.anitrend.domain.user.interactor.ToggleUserFollowInteractor
import com.mxt.anitrend.model.entity.base.UserBase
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify

@OptIn(ExperimentalCoroutinesApi::class)
class BottomSheetUsersViewModelFollowPendingTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `follow pending is per user until failure returns and committed row state stays unchanged`() = runTest(dispatcher) {
        val firstResult = CompletableDeferred<MutationResult>()
        val secondResult = CompletableDeferred<MutationResult>()
        val interactor = mock(ToggleUserFollowInteractor::class.java)
        doAnswer { invocation ->
            val continuation = invocation.rawArguments.last() as Continuation<MutationResult>
            backgroundScope.launch { continuation.resume(firstResult.await()) }
            COROUTINE_SUSPENDED
        }.`when`(interactor).invoke(ToggleUserFollowCommand(userId = 7L))
        doAnswer { invocation ->
            val continuation = invocation.rawArguments.last() as Continuation<MutationResult>
            backgroundScope.launch { continuation.resume(secondResult.await()) }
            COROUTINE_SUSPENDED
        }.`when`(interactor).invoke(ToggleUserFollowCommand(userId = 9L))

        val viewModel = BottomSheetUsersViewModel(interactor)
        viewModel.setSourceUsers(listOf(user(7L), user(9L)), emptyMap())

        val firstToggle = viewModel.toggleFollow(7L)
        val duplicateToggle = viewModel.toggleFollow(7L)
        val unrelatedToggle = viewModel.toggleFollow(9L)
        advanceUntilIdle()

        assertTrue(firstToggle != null)
        assertNull(duplicateToggle)
        assertTrue(unrelatedToggle != null)
        assertEquals(setOf(7L, 9L), viewModel.filteredRows.value.filter { it.isFollowPending }.mapTo(mutableSetOf()) { it.model.id })
        assertFalse(viewModel.filteredRows.value.any { it.isFollowing })
        verify(interactor, times(1)).invoke(ToggleUserFollowCommand(userId = 7L))
        verify(interactor, times(1)).invoke(ToggleUserFollowCommand(userId = 9L))

        firstResult.complete(MutationResult.Failure(message = "offline"))
        advanceUntilIdle()

        val afterFailure = viewModel.filteredRows.value.associateBy { it.model.id }
        assertFalse(afterFailure.getValue(7L).isFollowPending)
        assertTrue(afterFailure.getValue(9L).isFollowPending)
        assertFalse(afterFailure.getValue(7L).isFollowing)

        secondResult.complete(MutationResult.Success)
        advanceUntilIdle()

        assertTrue(viewModel.filteredRows.value.none { it.isFollowPending })
        assertFalse(viewModel.filteredRows.value.any { it.isFollowing })
    }

    @Test
    fun `source users reconcile committed follow snapshots without mutating entities`() {
        val suppliedUser = user(7L)
        val canonicalRecord = UserRecord(
            id = 7L,
            name = "user-7",
            avatar = null,
            banner = null,
            isFollowing = true,
            revision = 1L,
        )
        val viewModel = BottomSheetUsersViewModel(mock(ToggleUserFollowInteractor::class.java))

        viewModel.setSourceUsers(listOf(suppliedUser), mapOf(7L to canonicalRecord))

        assertTrue(viewModel.filteredRows.value.single().isFollowing)
        assertFalse(suppliedUser.isFollowing)
    }

    private fun user(id: Long): UserBase = UserBase(name = "user-$id", isFollowing = false).apply {
        this.id = id
    }
}
