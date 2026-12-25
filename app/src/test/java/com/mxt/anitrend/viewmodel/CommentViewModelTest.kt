package com.mxt.anitrend.viewmodel

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.SavedStateHandle
import com.mxt.anitrend.data.mapper.toFeedRecord
import com.mxt.anitrend.data.mapper.toFeedReplyRecord
import com.mxt.anitrend.data.store.feed.FeedStoreChange
import com.mxt.anitrend.data.store.feed.InMemoryFeedStore
import com.mxt.anitrend.data.store.mutation.DefaultMutationExecutor
import com.mxt.anitrend.data.store.mutation.DefaultMutationRegistry
import com.mxt.anitrend.data.store.mutation.DefaultOperationIdGenerator
import com.mxt.anitrend.data.store.mutation.KeyedMutex
import com.mxt.anitrend.data.store.mutation.MutationResult
import com.mxt.anitrend.data.store.mutation.RequestSequence
import com.mxt.anitrend.data.store.mutation.SessionEpoch
import com.mxt.anitrend.domain.feed.interactor.DeleteFeedInteractor
import com.mxt.anitrend.domain.feed.interactor.DeleteReplyInteractor
import com.mxt.anitrend.domain.feed.interactor.SaveFeedInteractor
import com.mxt.anitrend.domain.feed.interactor.SaveReplyInteractor
import com.mxt.anitrend.domain.like.interactor.ToggleLikeInteractor
import com.mxt.anitrend.graphql.generated.LikeableType
import com.mxt.anitrend.model.entity.anilist.FeedList
import com.mxt.anitrend.model.entity.anilist.FeedReply
import com.mxt.anitrend.model.entity.anilist.meta.DeleteState
import com.mxt.anitrend.model.entity.anilist.meta.ImageBase
import com.mxt.anitrend.model.entity.base.UserBase
import com.mxt.anitrend.repository.BaseRepository
import com.mxt.anitrend.repository.FeedDetailResult
import com.mxt.anitrend.ui.composer.ComposerError
import io.wax911.emojify.EmojiManager
import com.mxt.anitrend.fixture.EmojiFixtures
import com.mxt.anitrend.repository.FeedRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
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
import org.mockito.ArgumentMatchers.anyBoolean
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify

@OptIn(ExperimentalCoroutinesApi::class)
class CommentViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var feedRepository: FeedRepository
    private lateinit var baseRepository: BaseRepository
    private lateinit var store: InMemoryFeedStore
    private lateinit var registry: DefaultMutationRegistry
    private lateinit var applicationScope: CoroutineScope
    private lateinit var mutationExecutor: DefaultMutationExecutor
    private lateinit var toggleLikeInteractor: ToggleLikeInteractor
    private lateinit var saveReplyInteractor: SaveReplyInteractor
    private lateinit var deleteReplyInteractor: DeleteReplyInteractor
    private lateinit var deleteFeedInteractor: DeleteFeedInteractor
    private lateinit var saveFeedInteractor: SaveFeedInteractor
    private lateinit var requestSequence: RequestSequence
    private lateinit var savedStateHandle: SavedStateHandle
    private lateinit var emojiManager: EmojiManager
    private lateinit var viewModel: CommentViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        feedRepository = mock(FeedRepository::class.java)
        baseRepository = mock(BaseRepository::class.java)
        store = InMemoryFeedStore()
        registry = DefaultMutationRegistry()
        applicationScope = CoroutineScope(SupervisorJob() + dispatcher)
        mutationExecutor = DefaultMutationExecutor(
            applicationScope = applicationScope,
            keyedMutex = KeyedMutex(applicationScope),
            mutationRegistry = registry,
            operationIdGenerator = DefaultOperationIdGenerator(),
            sessionEpoch = SessionEpoch(),
        )
        toggleLikeInteractor = ToggleLikeInteractor(baseRepository, mutationExecutor, store, RequestSequence())
        saveReplyInteractor = SaveReplyInteractor(feedRepository, mutationExecutor, store, RequestSequence())
        deleteReplyInteractor = DeleteReplyInteractor(feedRepository, mutationExecutor, store, RequestSequence())
        deleteFeedInteractor = DeleteFeedInteractor(feedRepository, mutationExecutor, store, RequestSequence())
        saveFeedInteractor = SaveFeedInteractor(feedRepository, mutationExecutor, store, RequestSequence())
        requestSequence = RequestSequence()
        savedStateHandle = SavedStateHandle()
        emojiManager = EmojiFixtures.managerWithoutEmojiEntries()
        viewModel = createViewModel(savedStateHandle)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `load feed detail from store backed repository hydration`() = runTest {
        val collector = backgroundScope.launch { viewModel.state.collect {} }
        val feed = feed(1L, replyCount = 1)
        val reply = reply(10L, activityId = 1L, text = "first")
        stubDetailLoad(feed, listOf(reply))

        viewModel.load(1L)
        advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals(1L, state.feed?.id)
        assertEquals(listOf(10L), state.replies.map { it.id })
        collector.cancel()
    }

    @Test
    fun `failed initial load is an error and only an observed feed removal is deletion`() = runTest {
        val collector = backgroundScope.launch { viewModel.state.collect {} }
        doReturn(Result.failure<FeedDetailResult>(IllegalStateException("Offline")))
            .`when`(feedRepository)
            .getFeedListReplyRecords(1L, false, true, 0L, 1L)

        viewModel.load(1L)
        advanceUntilIdle()
        assertEquals("Offline", viewModel.state.value.errorMessage)
        assertFalse(viewModel.state.value.isDeleted)

        store.apply(FeedStoreChange.FeedUpserted(feed(1L, replyCount = 0).toFeedRecord(revision = 1L)))
        advanceUntilIdle()
        assertEquals(1L, viewModel.state.value.feed?.id)
        assertFalse(viewModel.state.value.isDeleted)

        store.apply(FeedStoreChange.FeedDeleted(feedId = 1L, revision = 2L))
        advanceUntilIdle()
        assertTrue(viewModel.state.value.isDeleted)
        collector.cancel()
    }

    @Test
    fun `canonical feed item precomputes like state from current user id`() = runTest {
        val collector = backgroundScope.launch { viewModel.state.collect {} }
        val feed = feed(1L, replyCount = 0).apply {
            likes = listOf(userWithAvatar(99L, "max"), userWithAvatar(5L, "other"))
        }
        stubDetailLoad(feed, emptyList())

        viewModel.load(1L, currentUserId = 99L)
        advanceUntilIdle()

        val state = viewModel.state.value
        assertTrue(state.feedItem?.isLikedByCurrentUser == true)
        assertEquals(2, state.feedItem?.likeCount)
        assertEquals(listOf(99L, 5L), state.feedItem?.likes?.map { it.id })
        collector.cancel()
    }

    @Test
    fun `reply like state is precomputed from current user id`() = runTest {
        val collector = backgroundScope.launch { viewModel.state.collect {} }
        val feed = feed(1L, replyCount = 1)
        val reply = reply(10L, activityId = 1L, text = "first").apply {
            likes = listOf(userWithAvatar(99L, "max"), userWithAvatar(5L, "other"))
        }
        stubDetailLoad(feed, listOf(reply))

        viewModel.load(1L, currentUserId = 99L)
        advanceUntilIdle()

        val replyModel = viewModel.state.value.replies.first()
        assertTrue(replyModel.isLikedByCurrentUser)
        assertEquals(2, replyModel.likeCount)

        // A different current user renders the same row as not liked.
        doReturn(
            Result.success(
                FeedDetailResult(
                    feed = feed.toFeedRecord(revision = 2L),
                    replies = listOf(reply.toFeedReplyRecord(activityId = 1L, revision = 2L)),
                ),
            ),
        )
            .`when`(feedRepository)
            .getFeedListReplyRecords(1L, false, true, 0L, 2L)
        viewModel.load(1L, currentUserId = 7L)
        advanceUntilIdle()
        assertFalse(viewModel.state.value.replies.first().isLikedByCurrentUser)
        collector.cancel()
    }

    @Test
    fun `reply ordering follows store order and new replies append`() = runTest {
        val collector = backgroundScope.launch { viewModel.state.collect {} }
        val feed = feed(1L, replyCount = 2)
        val first = reply(10L, activityId = 1L, text = "first")
        val second = reply(11L, activityId = 1L, text = "second")
        stubDetailLoad(feed, listOf(first, second))

        viewModel.load(1L)
        advanceUntilIdle()
        assertEquals(listOf(10L, 11L), viewModel.state.value.replies.map { it.id })

        doReturn(Result.success(reply(12L, activityId = 1L, text = "new reply")))
            .`when`(feedRepository)
            .saveActivityReply(null, 1L, "new reply", false, false, 1L)

        val result = viewModel.submitReply(feedId = 1L, text = "new reply")
        advanceUntilIdle()

        assertEquals(MutationResult.Success, result)
        assertEquals(listOf(10L, 11L, 12L), viewModel.state.value.replies.map { it.id })
        collector.cancel()
    }

    @Test
    fun `submit reply commits store update`() = runTest {
        val collector = backgroundScope.launch { viewModel.state.collect {} }
        val feed = feed(1L, replyCount = 0)
        stubDetailLoad(feed, emptyList())
        doReturn(Result.success(reply(11L, activityId = 1L, text = "new reply")))
            .`when`(feedRepository)
            .saveActivityReply(null, 1L, "new reply", false, false, 1L)

        viewModel.load(1L)
        advanceUntilIdle()

        val result = viewModel.submitReply(feedId = 1L, text = "new reply")
        advanceUntilIdle()

        assertEquals(MutationResult.Success, result)
        assertEquals(listOf(11L), store.state.value.replyIdsByFeedId.getValue(1L))
        assertEquals(1, store.state.value.feedsById.getValue(1L).replyCount)
        collector.cancel()
    }

    @Test
    fun `delete reply commits store update and converges state`() = runTest {
        val collector = backgroundScope.launch { viewModel.state.collect {} }
        val feed = feed(1L, replyCount = 1)
        val reply = reply(10L, activityId = 1L, text = "reply")
        stubDetailLoad(feed, listOf(reply))
        doReturn(Result.success(DeleteState(isDeleted = true)))
            .`when`(feedRepository)
            .deleteActivityReply(10L, 1L, false, 1L)

        viewModel.load(1L)
        advanceUntilIdle()

        val result = viewModel.deleteReply(10L)
        advanceUntilIdle()

        assertEquals(MutationResult.Success, result)
        assertFalse(store.state.value.repliesById.containsKey(10L))
        assertEquals(0, store.state.value.feedsById.getValue(1L).replyCount)
        assertTrue(viewModel.state.value.replies.isEmpty())
        collector.cancel()
    }

    @Test
    fun `like reply commits store update and converges like state`() = runTest {
        val collector = backgroundScope.launch { viewModel.state.collect {} }
        val feed = feed(1L, replyCount = 1)
        val reply = reply(10L, activityId = 1L, text = "reply")
        stubDetailLoad(feed, listOf(reply))
        val likes = listOf(user(77L, "liked"))
        doReturn(Result.success(likes))
            .`when`(baseRepository)
            .toggleLike(10L, LikeableType.ACTIVITY_REPLY, false, 1L, 1L)

        viewModel.load(1L, currentUserId = 77L)
        advanceUntilIdle()

        val result = viewModel.toggleReplyLike(10L)
        advanceUntilIdle()

        assertEquals(MutationResult.Success, result)
        assertEquals(listOf(77L), store.state.value.repliesById.getValue(10L).likes.map { it.id })
        val replyModel = viewModel.state.value.replies.first()
        assertEquals(1, replyModel.likeCount)
        assertTrue(replyModel.isLikedByCurrentUser)
        collector.cancel()
    }

    @Test
    fun `delete feed commits store update`() = runTest {
        val collector = backgroundScope.launch { viewModel.state.collect {} }
        val feed = feed(1L, replyCount = 0)
        stubDetailLoad(feed, emptyList())
        doReturn(Result.success(DeleteState(isDeleted = true)))
            .`when`(feedRepository)
            .deleteActivity(1L, false, 1L)

        viewModel.load(1L)
        advanceUntilIdle()

        val result = viewModel.deleteFeed(1L)
        advanceUntilIdle()

        assertEquals(MutationResult.Success, result)
        assertTrue(viewModel.state.value.isDeleted)
        assertFalse(store.state.value.feedsById.containsKey(1L))
        collector.cancel()
    }

    @Test
    fun `detail response with fresh request token is not rejected as stale after revision 1 feed list commit`() = runTest {
        val collector = backgroundScope.launch { viewModel.state.collect {} }
        val feed = feed(1L, replyCount = 1)
        val reply = reply(10L, activityId = 1L, text = "first")

        // A feed list query previously committed this feed at revision 1 (the
        // FeedListViewModel RequestSequence token). A detail response stamped
        // with the default token 0 is rejected by the store staleness guard,
        // which is the reply loading bug under test.
        runBlocking {
            store.apply(FeedStoreChange.FeedUpserted(feed = feed.toFeedRecord(revision = 1L)))
        }

        // The comment detail commit carries a fresh RequestSequence token (1L)
        // and must not be rejected as stale over the existing revision 1 feed.
        runBlocking {
            store.apply(
                FeedStoreChange.FeedDetailLoaded(
                    feed = feed.toFeedRecord(revision = 1L),
                    replies = listOf(reply.toFeedReplyRecord(activityId = feed.id, revision = 1L)),
                ),
            )
        }
        assertEquals(1L, store.state.value.feedsById.getValue(1L).revision)
        assertEquals(listOf(10L), store.state.value.replyIdsByFeedId.getValue(1L))

        // The ViewModel must request the detail with that same fresh token so
        // a real repository commit carries revision >= 1 and clears the guard.
        doReturn(
            Result.success(
                FeedDetailResult(
                    feed = feed.toFeedRecord(revision = 1L),
                    replies = listOf(reply.toFeedReplyRecord(activityId = feed.id, revision = 1L)),
                ),
            ),
        )
            .`when`(feedRepository)
            .getFeedListReplyRecords(1L, false, true, 0L, 1L)

        viewModel.load(1L)
        advanceUntilIdle()

        verify(feedRepository).getFeedListReplyRecords(1L, false, true, 0L, 1L)
        assertFalse(viewModel.state.value.isLoading)
        assertEquals(listOf(10L), viewModel.state.value.replies.map { it.id })
        collector.cancel()
    }

    @Test
    fun `refresh issues a fresh request token instead of being suppressed`() = runTest {
        val collector = backgroundScope.launch { viewModel.state.collect {} }
        val feed = feed(1L, replyCount = 1)
        stubDetailLoad(feed, listOf(reply(10L, activityId = 1L, text = "first")))

        viewModel.load(1L)
        advanceUntilIdle()

        doReturn(
            Result.success(
                FeedDetailResult(
                    feed = feed.toFeedRecord(revision = 2L),
                    replies = listOf(reply(11L, activityId = 1L, text = "second").toFeedReplyRecord(activityId = 1L, revision = 2L)),
                ),
            ),
        )
            .`when`(feedRepository)
            .getFeedListReplyRecords(1L, false, true, 0L, 2L)

        viewModel.load(1L)
        advanceUntilIdle()

        // Pull-to-refresh is not gated behind isLoading: a second load issues
        // a new request token, and the newer token is used for the request.
        verify(feedRepository).getFeedListReplyRecords(1L, false, true, 0L, 1L)
        verify(feedRepository).getFeedListReplyRecords(1L, false, true, 0L, 2L)
        assertFalse(viewModel.state.value.isLoading)
        collector.cancel()
    }

    @Test
    fun `non positive feed id exposes error without issuing a request`() = runTest {
        val collector = backgroundScope.launch { viewModel.state.collect {} }

        viewModel.load(0L)
        advanceUntilIdle()

        // Notification rows without a usable activity id must never reach the
        // repository: the notification click handler guards the id, and the
        // ViewModel is the last line of defense against loading id 0.
        verify(feedRepository, never()).getFeedListReplyRecords(anyLong(), anyBoolean(), anyBoolean(), anyLong(), anyLong())
        assertEquals("Invalid feed id", viewModel.state.value.errorMessage)
        assertFalse(viewModel.state.value.isLoading)
        assertNull(viewModel.state.value.feed)
        collector.cancel()
    }

    @Test
    fun `later valid load recovers after a non positive feed id`() = runTest {
        val collector = backgroundScope.launch { viewModel.state.collect {} }
        viewModel.load(0L)
        advanceUntilIdle()
        assertEquals("Invalid feed id", viewModel.state.value.errorMessage)

        val feed = feed(1L, replyCount = 1)
        val reply = reply(10L, activityId = 1L, text = "first")
        stubDetailLoad(feed, listOf(reply))
        viewModel.load(1L)
        advanceUntilIdle()

        assertEquals(1L, viewModel.state.value.feed?.id)
        assertEquals(listOf(10L), viewModel.state.value.replies.map { it.id })
        assertNull(viewModel.state.value.errorMessage)
        collector.cancel()
    }

    @Test
    fun `first thread binding retains an offline draft and its selection after restoration`() {
        viewModel.onComposerValueChange(TextFieldValue("offline draft", selection = TextRange(2, 7)))

        val restored = createViewModel(savedStateHandle)
        restored.beginReply(feedId = 71L, replyTo = "Parent")

        val draft = restored.composerState.value
        assertEquals(71L, draft.feedId)
        assertEquals("Parent", draft.replyTo)
        assertEquals("offline draft", draft.value.text)
        assertEquals(TextRange(2, 7), draft.value.selection)
        assertTrue(draft.isDirty)
    }

    @Test
    fun `binding a different thread does not carry the previous reply draft`() {
        viewModel.beginReply(feedId = 71L, replyTo = "First")
        viewModel.onComposerValueChange(TextFieldValue("first draft", selection = TextRange(3)))

        viewModel.beginReply(feedId = 72L, replyTo = "Second")

        val draft = viewModel.composerState.value
        assertEquals(72L, draft.feedId)
        assertEquals("Second", draft.replyTo)
        assertEquals("", draft.value.text)
        assertFalse(draft.isDirty)
    }

    @Test
    fun `restored thread draft keeps parent identity mode and selection`() {
        viewModel.beginReply(feedId = 71L, replyTo = "Parent")
        viewModel.onComposerValueChange(TextFieldValue("reply draft", selection = TextRange(2, 7)))

        val restored = createViewModel(savedStateHandle)
        restored.beginReply(feedId = 71L, replyTo = "Different parent")

        val draft = restored.composerState.value
        assertEquals(CommentViewModel.ComposerMode.Reply, draft.mode)
        assertEquals(71L, draft.feedId)
        assertEquals("Parent", draft.replyTo)
        assertEquals("reply draft", draft.value.text)
        assertEquals(TextRange(2, 7), draft.value.selection)
    }

    @Test
    fun `failed reply save retains draft parent mode and selection`() = runTest {
        val collector = backgroundScope.launch { viewModel.state.collect {} }
        stubDetailLoad(feed(1L, replyCount = 0), emptyList())
        viewModel.load(1L)
        advanceUntilIdle()
        doReturn(Result.failure<FeedReply>(IllegalStateException("Offline")))
            .`when`(feedRepository)
            .saveActivityReply(null, 1L, "draft", false, false, 1L)
        viewModel.beginReply(feedId = 1L, replyTo = "Parent")
        viewModel.onComposerValueChange(TextFieldValue("draft", selection = TextRange(2)))

        viewModel.submitComposer()
        advanceUntilIdle()

        val draft = viewModel.composerState.value
        assertEquals(CommentViewModel.ComposerMode.Reply, draft.mode)
        assertEquals(1L, draft.feedId)
        assertEquals("draft", draft.value.text)
        assertEquals(TextRange(2), draft.value.selection)
        assertFalse(draft.isSubmitting)
        assertEquals(ComposerError.SubmissionFailed, draft.error)
        collector.cancel()
    }

    @Test
    fun `pending reply save ignores a duplicate submit and success returns to reply mode`() = runTest {
        val collector = backgroundScope.launch { viewModel.state.collect {} }
        stubDetailLoad(feed(1L, replyCount = 0), emptyList())
        viewModel.load(1L)
        advanceUntilIdle()
        doReturn(Result.success(reply(12L, activityId = 1L, text = "draft")))
            .`when`(feedRepository)
            .saveActivityReply(null, 1L, "draft", false, false, 1L)
        viewModel.beginReply(feedId = 1L, replyTo = "Parent")
        viewModel.onComposerValueChange(TextFieldValue("draft", selection = TextRange(2)))

        viewModel.submitComposer()
        viewModel.submitComposer()
        advanceUntilIdle()

        verify(feedRepository, org.mockito.Mockito.times(1))
            .saveActivityReply(null, 1L, "draft", false, false, 1L)
        assertEquals(CommentViewModel.ComposerMode.Reply, viewModel.composerState.value.mode)
        assertEquals("", viewModel.composerState.value.value.text)
        assertFalse(viewModel.composerState.value.isSubmitting)
        collector.cancel()
    }

    private fun createViewModel(handle: SavedStateHandle): CommentViewModel = CommentViewModel(
        feedStore = store,
        feedRepository = feedRepository,
        mutationRegistry = registry,
        toggleLikeInteractor = toggleLikeInteractor,
        saveReplyInteractor = saveReplyInteractor,
        deleteReplyInteractor = deleteReplyInteractor,
        deleteFeedInteractor = deleteFeedInteractor,
        saveFeedInteractor = saveFeedInteractor,
        requestSequence = requestSequence,
        savedStateHandle = handle,
        emojiManager = emojiManager,
    )

    private fun stubDetailLoad(feed: FeedList, replies: List<FeedReply>) {
        runBlocking {
            store.apply(
                FeedStoreChange.FeedDetailLoaded(
                    feed = feed.toFeedRecord(revision = 1L),
                    replies = replies.map { it.toFeedReplyRecord(activityId = feed.id, revision = 1L) },
                ),
            )

            doReturn(
                Result.success(
                    FeedDetailResult(
                        feed = feed.toFeedRecord(revision = 1L),
                        replies = replies.map { it.toFeedReplyRecord(activityId = feed.id, revision = 1L) },
                    ),
                ),
            )
                .`when`(feedRepository)
                .getFeedListReplyRecords(1L, false, true, 0L, 1L)
        }
    }

    private fun feed(id: Long, replyCount: Int): FeedList = FeedList(
        id = id,
        type = "TEXT",
        status = "watched",
        text = "feed-$id",
        replyCount = replyCount,
    )

    private fun reply(id: Long, activityId: Long, text: String): FeedReply = FeedReply(
        id = id,
        text = text,
    ).apply {
        user = user(id, "user-$id")
    }

    private fun user(id: Long, name: String): UserBase = UserBase(name = name).apply {
        this.id = id
    }

    private fun userWithAvatar(id: Long, name: String): UserBase = UserBase(name = name).also {
        it.id = id
        it.avatar = ImageBase(extraLarge = null, large = "https://avatar-$id", medium = null)
    }
}
