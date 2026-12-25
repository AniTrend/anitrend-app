package com.mxt.anitrend.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.mxt.anitrend.ui.composer.ComposerError
import com.mxt.anitrend.data.store.feed.InMemoryFeedStore
import com.mxt.anitrend.data.store.mutation.DefaultMutationExecutor
import com.mxt.anitrend.data.store.mutation.DefaultMutationRegistry
import com.mxt.anitrend.data.store.mutation.DefaultOperationIdGenerator
import com.mxt.anitrend.data.store.mutation.KeyedMutex
import com.mxt.anitrend.data.store.mutation.RequestSequence
import com.mxt.anitrend.data.store.mutation.SessionEpoch
import com.mxt.anitrend.domain.feed.interactor.SaveFeedInteractor
import com.mxt.anitrend.model.entity.anilist.FeedList
import com.mxt.anitrend.navigation.model.FeedComposerScreenParam
import com.mxt.anitrend.repository.FeedRepository
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.fixture.EmojiFixtures
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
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
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify

@OptIn(ExperimentalCoroutinesApi::class)
class FeedComposerViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `restored message draft keeps mode recipient and cursor selection`() = runTest {
        val repository = mock(FeedRepository::class.java)
        val savedStateHandle = SavedStateHandle()
        val first = composer(savedStateHandle, repository, backgroundScope)
        first.initialize(
            FeedComposerScreenParam(feedId = 5L, draftText = "original", recipientId = 9L, recipientName = "Raki"),
            KeyUtil.MUT_SAVE_MESSAGE_FEED,
        )
        first.onValueChange(TextFieldValue("edited draft", selection = TextRange(3, 8)))

        val restored = composer(savedStateHandle, repository, backgroundScope)
        restored.initialize(FeedComposerScreenParam(), KeyUtil.MUT_SAVE_TEXT_FEED)

        assertEquals("edited draft", restored.state.value.value.text)
        assertEquals(TextRange(3, 8), restored.state.value.value.selection)
        assertEquals(KeyUtil.MUT_SAVE_MESSAGE_FEED, restored.state.value.requestType)
        assertEquals(5L, restored.state.value.composerParam?.feedId)
        assertEquals(9L, restored.state.value.composerParam?.recipientId)
        assertEquals("Raki", restored.state.value.composerParam?.recipientName)
    }

    @Test
    fun `failed message save preserves draft identity selection and exposes retry state`() = runTest {
        val repository = mock(FeedRepository::class.java)
        val store = InMemoryFeedStore()
        doReturn(Result.failure<FeedList>(IllegalStateException("Offline")))
            .`when`(repository)
            .saveMessageActivity(5L, "draft", 9L, false, false, 1L)
        val viewModel = composer(SavedStateHandle(), repository, backgroundScope, store)
        viewModel.initialize(
            FeedComposerScreenParam(feedId = 5L, recipientId = 9L, recipientName = "Raki"),
            KeyUtil.MUT_SAVE_MESSAGE_FEED,
        )
        viewModel.onValueChange(TextFieldValue("draft", selection = TextRange(2)))

        viewModel.submit()
        runCurrent()

        val failed = viewModel.state.value
        assertEquals("draft", failed.value.text)
        assertEquals(TextRange(2), failed.value.selection)
        assertEquals(KeyUtil.MUT_SAVE_MESSAGE_FEED, failed.requestType)
        assertEquals(9L, failed.composerParam?.recipientId)
        assertFalse(failed.isSubmitting)
        assertFalse(failed.submissionSucceeded)
        assertEquals(ComposerError.SubmissionFailed, failed.error)
    }

    @Test
    fun `second submit while message save is pending does not start another mutation`() = runTest {
        val repository = mock(FeedRepository::class.java)
        doReturn(Result.success(FeedList(id = 5L, type = "MESSAGE", text = "sent")))
            .`when`(repository)
            .saveMessageActivity(5L, "draft", 9L, false, false, 1L)
        val viewModel = composer(SavedStateHandle(), repository, backgroundScope)
        viewModel.initialize(
            FeedComposerScreenParam(feedId = 5L, recipientId = 9L, recipientName = "Raki"),
            KeyUtil.MUT_SAVE_MESSAGE_FEED,
        )
        viewModel.onValueChange(TextFieldValue("draft", selection = TextRange(2)))

        viewModel.submit()
        viewModel.submit()
        runCurrent()

        verify(repository, times(1)).saveMessageActivity(5L, "draft", 9L, false, false, 1L)
        assertTrue(viewModel.state.value.submissionSucceeded)
        assertEquals("", viewModel.state.value.value.text)
        assertNull(viewModel.state.value.error)
    }

    @Test
    fun `pending submission freezes share source and transformation until failure`() = runTest {
        val repository = mock(FeedRepository::class.java)
        doReturn(Result.failure<FeedList>(IllegalStateException("Offline")))
            .`when`(repository).saveMessageActivity(5L, "draft", 9L, false, false, 1L)
        val viewModel = composer(SavedStateHandle(), repository, backgroundScope)
        viewModel.initialize(
            FeedComposerScreenParam(feedId = 5L, recipientId = 9L),
            KeyUtil.MUT_SAVE_MESSAGE_FEED,
            sharedText = "source",
        )
        viewModel.onValueChange(TextFieldValue("draft"))
        viewModel.submit()
        viewModel.onSharedValueChange(TextFieldValue("late source"))
        viewModel.selectShareType(KeyUtil.IMAGE_TYPE)
        viewModel.applySharedContent()
        assertEquals("source", viewModel.state.value.sharedValue.text)
        assertEquals(KeyUtil.PLAIN_TYPE, viewModel.state.value.shareType)
        assertEquals("draft", viewModel.state.value.value.text)
        runCurrent()
        assertEquals(ComposerError.SubmissionFailed, viewModel.state.value.error)
        viewModel.onSharedValueChange(TextFieldValue("retry source"))
        viewModel.selectShareType(KeyUtil.IMAGE_TYPE)
        assertEquals("retry source", viewModel.state.value.sharedValue.text)
        assertEquals(KeyUtil.IMAGE_TYPE, viewModel.state.value.shareType)
    }

    private fun composer(
        savedStateHandle: SavedStateHandle,
        repository: FeedRepository,
        applicationScope: kotlinx.coroutines.CoroutineScope,
        store: InMemoryFeedStore = InMemoryFeedStore(),
    ): FeedComposerViewModel {
        val registry = DefaultMutationRegistry()
        val executor = DefaultMutationExecutor(
            applicationScope = applicationScope,
            keyedMutex = KeyedMutex(applicationScope),
            mutationRegistry = registry,
            operationIdGenerator = DefaultOperationIdGenerator(),
            sessionEpoch = SessionEpoch(),
        )
        val emojiManager = EmojiFixtures.managerWithoutEmojiEntries()
        return FeedComposerViewModel(
            savedStateHandle = savedStateHandle,
            saveFeedInteractor = SaveFeedInteractor(repository, executor, store, RequestSequence()),
            emojiManager = emojiManager,
        )
    }
}
