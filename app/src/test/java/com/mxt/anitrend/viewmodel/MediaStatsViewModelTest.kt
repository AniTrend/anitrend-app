package com.mxt.anitrend.viewmodel

import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.model.entity.anilist.Media
import com.mxt.anitrend.repository.MediaRepository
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
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock

@OptIn(ExperimentalCoroutinesApi::class)
class MediaStatsViewModelTest {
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
    fun `effective adult filter and media identity invalidate successful statistics cache`() = runTest(dispatcher) {
        val restricted = Media().apply { id = 1L }
        val unrestricted = Media().apply { id = 1L }
        val otherMedia = Media().apply { id = 2L }
        doReturn(Result.success(restricted)).`when`(repository).getMediaStats(1L, MediaType.ANIME, false)
        doReturn(Result.success(unrestricted)).`when`(repository).getMediaStats(1L, MediaType.ANIME, null)
        doReturn(Result.success(otherMedia)).`when`(repository).getMediaStats(2L, MediaType.MANGA, null)
        val model = MediaStatsViewModel(repository)
        model.load(1L, MediaType.ANIME, false)
        assertSame(restricted, (model.state.value as MediaStatsViewModel.UiState.Success).media)
        model.load(1L, MediaType.ANIME, null)
        assertSame(unrestricted, (model.state.value as MediaStatsViewModel.UiState.Success).media)
        model.load(2L, MediaType.MANGA, null)
        assertSame(otherMedia, (model.state.value as MediaStatsViewModel.UiState.Success).media)
    }

    @Test
    fun `switching back while a filter request is pending rejects the late response`() = runTest(dispatcher) {
        val initial = Media().apply { id = 1L }
        val restored = Media().apply { id = 1L }
        doReturn(Result.success(initial), Result.success(restored)).`when`(repository).getMediaStats(1L, MediaType.ANIME, false)
        val deferred = CompletableDeferred<Result<Media>>()
        doAnswer { invocation ->
            @Suppress("UNCHECKED_CAST")
            val continuation = invocation.rawArguments.last() as Continuation<Result<Media>>
            backgroundScope.launch { continuation.resume(deferred.await()) }
            COROUTINE_SUSPENDED
        }.`when`(repository).getMediaStats(1L, MediaType.ANIME, null)
        val model = MediaStatsViewModel(repository)
        model.load(1L, MediaType.ANIME, false)
        model.load(1L, MediaType.ANIME, null)
        model.load(1L, MediaType.ANIME, false)
        deferred.complete(Result.success(Media().apply { id = 99L }))
        runCurrent()
        assertSame(restored, (model.state.value as MediaStatsViewModel.UiState.Success).media)
    }

    @Test
    fun `failed statistics load can retry the same query`() = runTest(dispatcher) {
        val result = Media().apply { id = 1L }
        doReturn(Result.failure<Media>(IllegalStateException("failed")), Result.success(result))
            .`when`(repository).getMediaStats(1L, MediaType.ANIME, false)
        val model = MediaStatsViewModel(repository)
        model.load(1L, MediaType.ANIME, false)
        assertEquals("failed", (model.state.value as MediaStatsViewModel.UiState.Error).message)
        model.load(1L, MediaType.ANIME, false)
        assertSame(result, (model.state.value as MediaStatsViewModel.UiState.Success).media)
    }
}
