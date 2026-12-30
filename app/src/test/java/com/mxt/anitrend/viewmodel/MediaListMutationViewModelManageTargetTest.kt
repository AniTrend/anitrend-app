package com.mxt.anitrend.viewmodel

import com.mxt.anitrend.data.store.mutation.MutationRegistry
import com.mxt.anitrend.domain.medialist.interactor.DeleteMediaListEntryInteractor
import com.mxt.anitrend.domain.medialist.interactor.IncrementMediaProgressInteractor
import com.mxt.anitrend.domain.medialist.interactor.SaveMediaListEntryInteractor
import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.graphql.generated.ScoreFormat
import com.mxt.anitrend.model.entity.anilist.User
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.repository.BrowseRepository
import com.mxt.anitrend.repository.UserRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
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
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED
import kotlin.coroutines.resume

@OptIn(ExperimentalCoroutinesApi::class)
class MediaListMutationViewModelManageTargetTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var browseRepository: BrowseRepository
    private lateinit var userRepository: UserRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        browseRepository = mock(BrowseRepository::class.java)
        userRepository = mock(UserRepository::class.java)
        doReturn(currentUser(42L)).`when`(userRepository).cachedCurrentUser
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Suppress("UNCHECKED_CAST")
    @Test
    fun `late response for an older media target cannot overwrite the newer target`() = runTest(dispatcher) {
        val animeResult = CompletableDeferred<Result<MediaBase>>()
        val mangaResult = CompletableDeferred<Result<MediaBase>>()
        deferResult(id = 1L, type = MediaType.ANIME, result = animeResult)
        deferResult(id = 2L, type = MediaType.MANGA, result = mangaResult)
        val viewModel = createViewModel()

        viewModel.loadManageTarget(mediaId = 1L, mediaType = MediaType.ANIME.name)
        runCurrent()
        viewModel.loadManageTarget(mediaId = 2L, mediaType = MediaType.MANGA.name)
        runCurrent()

        mangaResult.complete(Result.success(media(2L, MediaType.MANGA)))
        advanceUntilIdle()
        animeResult.complete(Result.success(media(1L)))
        advanceUntilIdle()

        val loaded = viewModel.manageTarget.value as MediaListMutationViewModel.ManageTargetState.Loaded
        assertEquals(2L, loaded.request.mediaId)
        assertEquals(MediaType.MANGA.name, loaded.request.mediaType)
        assertEquals(42L, loaded.request.accountId)
        assertEquals(2L, loaded.request.generation)
        assertEquals(2L, loaded.mediaBase.id)
    }

    @Suppress("UNCHECKED_CAST")
    @Test
    fun `same target can be explicitly retried and a stale attempt cannot replace retry success`() = runTest(dispatcher) {
        val failedAttempt = CompletableDeferred<Result<MediaBase>>()
        val retryAttempt = CompletableDeferred<Result<MediaBase>>()
        var callIndex = 0
        doAnswer { invocation ->
            val continuation = invocation.rawArguments.last() as Continuation<Result<MediaBase>>
            val result = if (callIndex++ == 0) failedAttempt else retryAttempt
            backgroundScope.launch { continuation.resume(result.await()) }
            COROUTINE_SUSPENDED
        }.`when`(browseRepository).getMediaWithList(
            id = 3L,
            type = MediaType.ANIME,
            scoreFormat = ScoreFormat.POINT_100,
        )
        val viewModel = createViewModel()

        viewModel.loadManageTarget(mediaId = 3L, mediaType = MediaType.ANIME.name)
        runCurrent()
        viewModel.loadManageTarget(mediaId = 3L, mediaType = MediaType.ANIME.name)
        runCurrent()

        retryAttempt.complete(Result.success(media(3L)))
        advanceUntilIdle()
        failedAttempt.complete(Result.failure(IllegalStateException("stale retry failure")))
        advanceUntilIdle()

        val loaded = viewModel.manageTarget.value as MediaListMutationViewModel.ManageTargetState.Loaded
        assertEquals(3L, loaded.request.mediaId)
        assertEquals(2L, loaded.request.generation)
        assertEquals(3L, loaded.mediaBase.id)
    }

    @Suppress("UNCHECKED_CAST")
    @Test
    fun `account change while target is loading rejects the previous session result`() = runTest(dispatcher) {
        val result = CompletableDeferred<Result<MediaBase>>()
        deferResult(id = 4L, type = MediaType.ANIME, result = result)
        var currentAccount = currentUser(42L)
        doAnswer { currentAccount }.`when`(userRepository).cachedCurrentUser
        val viewModel = createViewModel()

        viewModel.loadManageTarget(mediaId = 4L, mediaType = MediaType.ANIME.name)
        runCurrent()
        currentAccount = currentUser(99L)
        result.complete(Result.success(media(4L)))
        advanceUntilIdle()

        val failure = viewModel.manageTarget.value as MediaListMutationViewModel.ManageTargetState.Failure
        assertEquals(4L, failure.request.mediaId)
        assertEquals(42L, failure.request.accountId)
        assertTrue(failure.message.isNullOrBlank())
    }

    @Test
    fun `retry failures receive a new outcome version after reset`() = runTest(dispatcher) {
        val saveInteractor = mock(SaveMediaListEntryInteractor::class.java)
        val command = com.mxt.anitrend.domain.model.SaveMediaListEntryCommand(
            id = null,
            mediaId = 5L,
            status = com.mxt.anitrend.graphql.generated.MediaListStatus.CURRENT,
            score = 0.0,
            progress = 0,
            progressVolumes = 0,
            repeat = 0,
            priority = 0,
            isPrivate = false,
            hiddenFromStatusLists = false,
            customLists = null,
            advancedScores = null,
            notes = "",
            startedAt = null,
            completedAt = null,
        )
        doReturn(com.mxt.anitrend.data.store.mutation.MutationResult.Failure(message = "offline"))
            .`when`(saveInteractor).invoke(command)
        val viewModel = MediaListMutationViewModel(
            saveMediaListEntryInteractor = saveInteractor,
            deleteMediaListEntryInteractor = mock(DeleteMediaListEntryInteractor::class.java),
            incrementMediaProgressInteractor = mock(IncrementMediaProgressInteractor::class.java),
            mutationRegistry = com.mxt.anitrend.data.store.mutation.DefaultMutationRegistry(),
            userRepository = userRepository,
            browseRepository = browseRepository,
        )
        var latest = MediaListMutationViewModel.TargetState()
        val collector = backgroundScope.launch {
            viewModel.observeTarget(mediaId = 5L, entryId = null).collect { latest = it }
        }
        runCurrent()

        viewModel.save(command, expectedAccountId = 42L)
        advanceUntilIdle()
        assertEquals(1, latest.outcomeVersion)

        viewModel.save(command, expectedAccountId = 42L)
        advanceUntilIdle()
        assertEquals(2, latest.outcomeVersion)
        collector.cancel()
    }

    @Test
    fun `manage target uses repository metadata and the complete current-user list entry`() = runTest(dispatcher) {
        val entry = com.mxt.anitrend.model.entity.anilist.MediaList().apply {
            id = 77L
            mediaId = 5L
            status = com.mxt.anitrend.util.KeyUtil.CURRENT
            score = 4.5f
            scoreRaw = 75
            progress = 7
            progressVolumes = 2
            repeat = 1
            notes = "server note &amp; detail"
            advancedScores = linkedMapOf("Story" to 8f)
            startedAt = com.mxt.anitrend.model.entity.anilist.meta.FuzzyDate(day = 0, month = 5, year = 2024)
        }
        val media = media(5L).apply {
            episodes = 24
            mediaListEntry = entry
        }
        doReturn(currentUser(42L).apply { mediaListOptions.scoreFormat = ScoreFormat.POINT_5.name })
            .`when`(userRepository).cachedCurrentUser
        doReturn(Result.success(media)).`when`(browseRepository).getMediaWithList(
            id = 5L,
            type = MediaType.ANIME,
            scoreFormat = ScoreFormat.POINT_5,
        )
        val viewModel = createViewModel()

        val request = viewModel.loadManageTarget(mediaId = 5L, mediaType = MediaType.ANIME.name)
        advanceUntilIdle()

        val loaded = viewModel.manageTarget.value as MediaListMutationViewModel.ManageTargetState.Loaded
        assertEquals(request, loaded.request)
        assertEquals(24, loaded.mediaBase.episodes)
        assertEquals(77L, loaded.mediaBase.mediaListEntry?.id)
        assertEquals(7, loaded.mediaBase.mediaListEntry?.progress)
        assertEquals(4.5f, loaded.mediaBase.mediaListEntry?.score)
        assertEquals("server note &amp; detail", loaded.mediaBase.mediaListEntry?.notes)
        assertEquals(mapOf("Story" to 8f), loaded.mediaBase.mediaListEntry?.advancedScores)
    }

    private fun createViewModel() = MediaListMutationViewModel(
        saveMediaListEntryInteractor = mock(SaveMediaListEntryInteractor::class.java),
        deleteMediaListEntryInteractor = mock(DeleteMediaListEntryInteractor::class.java),
        incrementMediaProgressInteractor = mock(IncrementMediaProgressInteractor::class.java),
        mutationRegistry = mock(MutationRegistry::class.java),
        userRepository = userRepository,
        browseRepository = browseRepository,
    )

    @Suppress("UNCHECKED_CAST")
    private suspend fun TestScope.deferResult(
        id: Long,
        type: MediaType,
        result: CompletableDeferred<Result<MediaBase>>,
    ) {
        doAnswer { invocation ->
            val continuation = invocation.rawArguments.last() as Continuation<Result<MediaBase>>
            backgroundScope.launch { continuation.resume(result.await()) }
            COROUTINE_SUSPENDED
        }.`when`(browseRepository).getMediaWithList(
            id = id,
            type = type,
            scoreFormat = ScoreFormat.POINT_100,
        )
    }

    private fun currentUser(id: Long) = User().apply {
        this.id = id
        mediaListOptions.scoreFormat = ScoreFormat.POINT_100.name
    }

    private fun media(id: Long, type: MediaType = MediaType.ANIME) = MediaBase().apply {
        this.id = id
        this.type = type.name
    }
}
