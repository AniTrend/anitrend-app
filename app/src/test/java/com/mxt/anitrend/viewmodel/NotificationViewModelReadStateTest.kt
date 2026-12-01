package com.mxt.anitrend.viewmodel

import com.mxt.anitrend.domain.model.NotificationPageResult
import com.mxt.anitrend.domain.model.NotificationRecord
import com.mxt.anitrend.domain.model.PageInfoRecord
import com.mxt.anitrend.repository.NotificationReadState
import com.mxt.anitrend.repository.UserRepository
import com.mxt.anitrend.util.KeyUtil
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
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
import org.mockito.ArgumentMatchers.anyCollection
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationViewModelReadStateTest {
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
    fun `empty history seeds initial rows only after the write succeeds`() = runTest(dispatcher) {
        val repository = repositoryWithPage(notificationPage())
        val write = CompletableDeferred<Result<Unit>>()
        val writes = mutableListOf<Set<Long>>()
        doReturn(Result.success(NotificationReadState(hasHistory = false, readIds = emptySet())))
            .`when`(repository).getNotificationReadState(anyCollection())
        suspendWrites(repository, write, writes)
        val model = NotificationViewModel(repository, dispatcher)

        model.load(page = 1, isRefresh = true)
        val loading = model.state.value as NotificationViewModel.UiState.Loading
        assertTrue(loading.snapshot.notifications.isEmpty())
        assertEquals(listOf(setOf(1L, 2L, 3L)), writes)

        write.complete(Result.success(Unit))
        runCurrent()
        val success = model.state.value as NotificationViewModel.UiState.Success
        assertEquals(listOf(true, true, true), success.snapshot.notifications.map { it.isRead })
    }

    @Test
    fun `same activity read flags commit only after the history write succeeds`() = runTest(dispatcher) {
        val repository = repositoryWithPage(notificationPage())
        val write = CompletableDeferred<Result<Unit>>()
        val writes = mutableListOf<Set<Long>>()
        doReturn(Result.success(NotificationReadState(hasHistory = true, readIds = setOf(99L))))
            .`when`(repository).getNotificationReadState(anyCollection())
        suspendWrites(repository, write, writes)
        val model = NotificationViewModel(repository, dispatcher)

        model.load(page = 1, isRefresh = true)
        model.markAsRead(1L)
        assertEquals(listOf(false, false), model.state.value.snapshot.notifications.take(2).map { it.isRead })
        assertEquals(listOf(setOf(1L, 2L)), writes)

        write.complete(Result.success(Unit))
        runCurrent()
        assertEquals(listOf(true, true, false), model.state.value.snapshot.notifications.map { it.isRead })
    }

    @Test
    fun `failed read persistence leaves same activity rows unread`() = runTest(dispatcher) {
        val repository = repositoryWithPage(notificationPage())
        doReturn(Result.success(NotificationReadState(hasHistory = true, readIds = setOf(99L))))
            .`when`(repository).getNotificationReadState(anyCollection())
        doReturn(Result.failure<Unit>(IllegalStateException("write failed")))
            .`when`(repository).saveNotificationReadIds(anyCollection())
        val model = NotificationViewModel(repository, dispatcher)

        model.load(page = 1, isRefresh = true)
        model.markAsRead(1L)
        assertEquals(listOf(false, false, false), model.state.value.snapshot.notifications.map { it.isRead })
    }

    private suspend fun TestScope.suspendWrites(
        repository: UserRepository,
        result: CompletableDeferred<Result<Unit>>,
        writes: MutableList<Set<Long>>,
    ) {
        doAnswer { invocation ->
            writes += invocation.getArgument<Collection<Long>>(0).toSet()
            @Suppress("UNCHECKED_CAST")
            val continuation = invocation.rawArguments.last() as Continuation<Result<Unit>>
            backgroundScope.launch { continuation.resume(result.await()) }
            COROUTINE_SUSPENDED
        }.`when`(repository).saveNotificationReadIds(anyCollection())
    }

    private suspend fun repositoryWithPage(page: NotificationPageResult): UserRepository {
        val repository = mock(UserRepository::class.java)
        doReturn(Result.success(page)).`when`(repository).getUserNotifications(
            page = 1,
            perPage = KeyUtil.PAGING_LIMIT,
            resetNotificationCount = true,
        )
        doReturn(Result.success(Unit)).`when`(repository).resetUnreadNotificationCount()
        return repository
    }

    private fun notificationPage() = NotificationPageResult(
        notifications = listOf(
            NotificationRecord(id = 1L, type = KeyUtil.ACTIVITY_MESSAGE, activityId = 42L),
            NotificationRecord(id = 2L, type = KeyUtil.ACTIVITY_REPLY, activityId = 42L),
            NotificationRecord(id = 3L, type = KeyUtil.FOLLOWING, activityId = 99L),
        ),
        pageInfo = PageInfoRecord(
            currentPage = 1,
            lastPage = 1,
            perPage = KeyUtil.PAGING_LIMIT,
            total = 3,
            hasNextPage = false,
            hasPreviousPage = false,
        ),
    )
}
