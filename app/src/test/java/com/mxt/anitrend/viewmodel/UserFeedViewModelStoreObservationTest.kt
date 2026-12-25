package com.mxt.anitrend.viewmodel

import com.mxt.anitrend.data.store.feed.FeedQueryKey
import com.mxt.anitrend.data.mapper.toFeedRecord
import com.mxt.anitrend.data.store.feed.FeedScope
import com.mxt.anitrend.data.store.feed.FeedStoreChange
import com.mxt.anitrend.data.store.feed.InMemoryFeedStore
import com.mxt.anitrend.data.store.mutation.DefaultMutationExecutor
import com.mxt.anitrend.data.store.mutation.DefaultMutationRegistry
import com.mxt.anitrend.data.store.mutation.DefaultOperationIdGenerator
import com.mxt.anitrend.data.store.mutation.KeyedMutex
import com.mxt.anitrend.data.store.mutation.RequestSequence
import com.mxt.anitrend.data.store.mutation.SessionEpoch
import com.mxt.anitrend.domain.feed.interactor.DeleteFeedInteractor
import com.mxt.anitrend.domain.like.interactor.ToggleLikeInteractor
import com.mxt.anitrend.graphql.generated.ActivityType
import com.mxt.anitrend.model.entity.anilist.FeedList
import com.mxt.anitrend.model.entity.anilist.meta.DeleteState
import com.mxt.anitrend.model.entity.anilist.meta.ImageBase
import com.mxt.anitrend.model.entity.anilist.meta.MediaTitle
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.model.entity.base.UserBase
import com.mxt.anitrend.model.entity.container.body.PageContainer
import com.mxt.anitrend.repository.BaseRepository
import com.mxt.anitrend.repository.FeedRepository
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock

@OptIn(ExperimentalCoroutinesApi::class)
class UserFeedViewModelStoreObservationTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var feedRepository: FeedRepository
    private lateinit var baseRepository: BaseRepository
    private lateinit var store: InMemoryFeedStore
    private lateinit var registry: DefaultMutationRegistry
    private lateinit var viewModel: UserFeedViewModel

    private val queryKey = FeedQueryKey(
        scope = FeedScope.USER,
        userId = 42L,
        mediaId = null,
        activityType = null,
        isFollowing = null,
        isMixed = null,
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        feedRepository = mock(FeedRepository::class.java)
        baseRepository = mock(BaseRepository::class.java)
        store = InMemoryFeedStore()
        registry = DefaultMutationRegistry()

        val applicationScope = CoroutineScope(SupervisorJob() + dispatcher)
        val mutationExecutor = DefaultMutationExecutor(applicationScope = applicationScope, keyedMutex = KeyedMutex(applicationScope), mutationRegistry = registry, operationIdGenerator = DefaultOperationIdGenerator(), sessionEpoch = SessionEpoch())
        viewModel = UserFeedViewModel(
            feedRepository = feedRepository,
            feedStore = store,
            mutationRegistry = registry,
            toggleLikeInteractor = ToggleLikeInteractor(baseRepository, mutationExecutor, store, RequestSequence()),
            deleteFeedInteractor = DeleteFeedInteractor(feedRepository, mutationExecutor, store, RequestSequence()),
            requestSequence = RequestSequence(),
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `user feed observes user query and derives record-backed items across pages`() = runTest {
        val collector = backgroundScope.launch { viewModel.state.collect {} }
        stubPage(page = 1, token = 1L, feeds = listOf(feed(1L), feed(2L)))
        stubPage(page = 2, token = 1L, feeds = listOf(feed(3L)))

        viewModel.load(userId = 42, page = 1, pageLimit = 20, isFollowing = null, type = null, isMixed = null)
        viewModel.load(userId = 42, page = 2, pageLimit = 20, isFollowing = null, type = null, isMixed = null)
        advanceUntilIdle()

        val state = viewModel.state.value as UserFeedViewModel.UiState.Success
        assertEquals(queryKey, state.identity.queryKey)
        assertEquals(1L, state.identity.requestToken)
        assertEquals(2L, state.identity.generation)
        assertEquals(2, state.identity.page)
        assertEquals(listOf(1L, 2L, 3L), state.items.map { it.id })
        assertEquals(setOf(1, 2), state.loadedPages)
        assertEquals("user-1", state.items.first().userName)
        assertEquals(101L, state.items.first().userId)
        assertEquals("https://avatar-101", state.items.first().userAvatarUrl)
        assertEquals("watched feed-1 of: Romaji-1", state.items.first().headline.toString())
        assertEquals(2, state.items.first().likeCount)
        assertEquals(5, state.items.first().replyCount)
        collector.cancel()
    }

    @Test
    fun `upserted feed record propagates to user feed items and content`() = runTest {
        val collector = backgroundScope.launch { viewModel.state.collect {} }
        stubPage(page = 1, token = 1L, feeds = listOf(feed(1L)))

        viewModel.load(userId = 42, page = 1, pageLimit = 20, isFollowing = null, type = null, isMixed = null)
        advanceUntilIdle()

        store.apply(
            FeedStoreChange.FeedUpserted(
                feed = feed(1L).toFeedRecord(revision = 2L).copy(text = "edited"),
            ),
        )
        advanceUntilIdle()

        val state = viewModel.state.value as UserFeedViewModel.UiState.Success
        assertEquals("edited", state.items.single().feedText)
        collector.cancel()
    }

    @Test
    fun `delete from user feed converges store and view model state`() = runTest {
        val collector = backgroundScope.launch { viewModel.state.collect {} }
        stubPage(page = 1, token = 1L, feeds = listOf(feed(1L), feed(2L)))
        doReturn(Result.success(DeleteState(isDeleted = true)))
            .`when`(feedRepository)
            .deleteActivity(2L, false, 1L)

        viewModel.load(userId = 42, page = 1, pageLimit = 20, isFollowing = null, type = null, isMixed = null)
        advanceUntilIdle()

        viewModel.deleteFeed(2L)
        advanceUntilIdle()

        val state = viewModel.state.value as UserFeedViewModel.UiState.Success
        assertEquals(listOf(1L), state.items.map { it.id })
        assertFalse(store.state.value.feedsById.containsKey(2L))
        collector.cancel()
    }

    @Test
    fun `load ignores invalid user ids and keeps loading state`() = runTest {
        val collector = backgroundScope.launch { viewModel.state.collect {} }

        viewModel.load(userId = null, page = 1, pageLimit = 20, isFollowing = null, type = null, isMixed = null)
        viewModel.load(userId = 0, page = 1, pageLimit = 20, isFollowing = null, type = null, isMixed = null)
        advanceUntilIdle()

        assertEquals(UserFeedViewModel.UiState.Loading(null), viewModel.state.value)
        collector.cancel()
    }

    @Test
    fun `late category response cannot replace selected feed for same profile`() = runTest {
        val collector = backgroundScope.launch { viewModel.state.collect {} }
        var mediaListResponse: Continuation<Result<PageContainer<FeedList>>>? = null
        var textResponse: Continuation<Result<PageContainer<FeedList>>>? = null
        capturePendingPage(userId = 42L, page = 1, type = ActivityType.MEDIA_LIST, readToken = 1L) {
            mediaListResponse = it
        }
        capturePendingPage(userId = 42L, page = 1, type = ActivityType.TEXT, readToken = 2L) {
            textResponse = it
        }
        runCurrent()

        viewModel.load(userId = 42, page = 1, pageLimit = 20, isFollowing = null, type = ActivityType.MEDIA_LIST, isMixed = null)
        val selectedIdentity =
            viewModel.load(userId = 42, page = 1, pageLimit = 20, isFollowing = null, type = ActivityType.TEXT, isMixed = null)
        runCurrent()

        assertEquals(selectedIdentity, (viewModel.state.value as UserFeedViewModel.UiState.Loading).identity)
        textResponse!!.resume(Result.success(PageContainer<FeedList>()))
        runCurrent()
        assertEquals(selectedIdentity, (viewModel.state.value as UserFeedViewModel.UiState.Success).identity)

        mediaListResponse!!.resume(Result.failure(IllegalStateException("stale category response")))
        runCurrent()

        val state = viewModel.state.value as UserFeedViewModel.UiState.Success
        assertEquals(selectedIdentity, state.identity)
        assertEquals(42L, state.identity.queryKey.userId)
        assertEquals(ActivityType.TEXT, state.identity.queryKey.activityType)
        collector.cancel()
    }

    @Test
    fun `late response cannot replace selected profile user`() = runTest {
        val collector = backgroundScope.launch { viewModel.state.collect {} }
        var firstUserResponse: Continuation<Result<PageContainer<FeedList>>>? = null
        var selectedUserResponse: Continuation<Result<PageContainer<FeedList>>>? = null
        capturePendingPage(userId = 42L, page = 1, type = ActivityType.TEXT, readToken = 1L) {
            firstUserResponse = it
        }
        capturePendingPage(userId = 99L, page = 1, type = ActivityType.TEXT, readToken = 2L) {
            selectedUserResponse = it
        }
        runCurrent()

        viewModel.load(userId = 42, page = 1, pageLimit = 20, isFollowing = null, type = ActivityType.TEXT, isMixed = null)
        val selectedIdentity =
            viewModel.load(userId = 99, page = 1, pageLimit = 20, isFollowing = null, type = ActivityType.TEXT, isMixed = null)
        runCurrent()

        selectedUserResponse!!.resume(Result.success(PageContainer<FeedList>()))
        runCurrent()
        firstUserResponse!!.resume(Result.failure(IllegalStateException("stale user response")))
        runCurrent()

        val state = viewModel.state.value as UserFeedViewModel.UiState.Success
        assertEquals(selectedIdentity, state.identity)
        assertEquals(99L, state.identity.queryKey.userId)
        assertEquals(ActivityType.TEXT, state.identity.queryKey.activityType)
        collector.cancel()
    }

    @Test
    fun `current request error retains its feed identity`() = runTest {
        val collector = backgroundScope.launch { viewModel.state.collect {} }
        var response: Continuation<Result<PageContainer<FeedList>>>? = null
        capturePendingPage(userId = 42L, page = 1, type = ActivityType.TEXT, readToken = 1L) {
            response = it
        }
        runCurrent()

        val identity =
            viewModel.load(userId = 42, page = 1, pageLimit = 20, isFollowing = null, type = ActivityType.TEXT, isMixed = null)
        runCurrent()
        assertEquals(identity, (viewModel.state.value as UserFeedViewModel.UiState.Loading).identity)

        response!!.resume(Result.failure(IllegalStateException("Offline")))
        runCurrent()

        val state = viewModel.state.value as UserFeedViewModel.UiState.Error
        assertEquals(identity, state.identity)
        assertEquals("Offline", state.message)
        collector.cancel()
    }

    @Test
    fun `late same-page responses cannot finish a newer pagination request`() = runTest {
        val collector = backgroundScope.launch { viewModel.state.collect {} }
        stubPage(page = 1, token = 1L, feeds = listOf(feed(1L)))
        viewModel.load(userId = 42, page = 1, pageLimit = 20, isFollowing = null, type = null, isMixed = null)
        advanceUntilIdle()

        val pageResponses = mutableListOf<Continuation<Result<PageContainer<FeedList>>>>()
        capturePendingPage(userId = 42L, page = 2, type = null, readToken = 1L) {
            pageResponses += it
        }
        val staleSuccessIdentity =
            viewModel.load(userId = 42, page = 2, pageLimit = 20, isFollowing = null, type = null, isMixed = null)
        val staleErrorIdentity =
            viewModel.load(userId = 42, page = 2, pageLimit = 20, isFollowing = null, type = null, isMixed = null)
        val currentPageIdentity =
            viewModel.load(userId = 42, page = 2, pageLimit = 20, isFollowing = null, type = null, isMixed = null)
        runCurrent()

        assertEquals(staleSuccessIdentity?.requestToken, currentPageIdentity?.requestToken)
        assertFalse(staleSuccessIdentity?.generation == staleErrorIdentity?.generation)
        assertFalse(staleErrorIdentity?.generation == currentPageIdentity?.generation)
        pageResponses[0].resume(Result.success(PageContainer<FeedList>()))
        runCurrent()
        var state = viewModel.state.value as UserFeedViewModel.UiState.Success
        assertEquals(currentPageIdentity, state.identity)
        assertTrue(state.isLoading)

        pageResponses[1].resume(Result.failure(IllegalStateException("stale page response")))
        runCurrent()
        state = viewModel.state.value as UserFeedViewModel.UiState.Success
        assertEquals(currentPageIdentity, state.identity)
        assertTrue(state.isLoading)

        pageResponses[2].resume(Result.success(PageContainer<FeedList>()))
        runCurrent()
        state = viewModel.state.value as UserFeedViewModel.UiState.Success
        assertEquals(currentPageIdentity, state.identity)
        assertFalse(state.isLoading)
        collector.cancel()
    }

    private suspend fun capturePendingPage(
        userId: Long,
        page: Int,
        type: ActivityType?,
        readToken: Long,
        capture: (Continuation<Result<PageContainer<FeedList>>>) -> Unit,
    ) {
        val key = FeedQueryKey(
            scope = FeedScope.USER,
            userId = userId,
            mediaId = null,
            activityType = type,
            isFollowing = null,
            isMixed = null,
        )
        doAnswer { invocation ->
            @Suppress("UNCHECKED_CAST")
            val continuation = invocation.rawArguments.last() as Continuation<Result<PageContainer<FeedList>>>
            capture(continuation)
            COROUTINE_SUSPENDED
        }.`when`(feedRepository).getFeedList(
            page = page,
            perPage = 20,
            id = null,
            isFollowing = null,
            userId = userId,
            type = type,
            isMixed = null,
            asHtml = false,
            commitToStore = true,
            queryKey = key,
            readToken = readToken,
        )
    }

    private fun stubPage(
        page: Int,
        token: Long,
        feeds: List<FeedList>,
    ) {
        val content = PageContainer<FeedList>().apply { pageData = feeds }
        runBlocking {
            store.apply(
                FeedStoreChange.PageLoaded(
                    queryKey = queryKey,
                    page = page,
                    token = token,
                    feeds = feeds.map { it.toFeedRecord(revision = token) },
                    pageInfo = null,
                ),
            )

            doReturn(Result.success(content))
                .`when`(feedRepository)
                .getFeedList(
                    page = page,
                    perPage = 20,
                    id = null,
                    isFollowing = null,
                    userId = 42L,
                    type = null,
                    isMixed = null,
                    asHtml = false,
                    commitToStore = true,
                    queryKey = queryKey,
                    readToken = token,
                )
        }
    }

    private fun feed(id: Long): FeedList = FeedList(
        id = id,
        replyCount = 5,
        type = "TEXT",
        status = "watched",
        text = "feed-$id",
        createdAt = id * 1000L,
        user = user(id + 100, "user-$id"),
        media = MediaBase().also {
            it.id = id
            it.title = MediaTitle("Romaji-$id", "English-$id", "Original-$id", "Preferred-$id")
        },
        likes = listOf(user(1L, "liker-a"), user(2L, "liker-b")),
    )

    private fun user(id: Long, name: String): UserBase = UserBase(name = name).also {
        it.id = id
        it.avatar = ImageBase(extraLarge = null, large = "https://avatar-$id", medium = null)
    }
}
