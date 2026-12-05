package com.mxt.anitrend.viewmodel

import com.mxt.anitrend.data.mapper.toReviewRecord
import com.mxt.anitrend.data.store.mutation.RequestSequence
import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.data.store.review.InMemoryReviewStore
import com.mxt.anitrend.data.store.review.ReviewQueryKey
import com.mxt.anitrend.data.store.review.ReviewStoreChange
import com.mxt.anitrend.domain.review.interactor.RateReviewInteractor
import com.mxt.anitrend.domain.model.PageInfoRecord
import com.mxt.anitrend.model.entity.anilist.Review
import com.mxt.anitrend.model.entity.container.body.PageContainer
import com.mxt.anitrend.repository.BrowseRepository
import com.mxt.anitrend.util.KeyUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
import org.mockito.Mockito.verify

@OptIn(ExperimentalCoroutinesApi::class)
class ReviewViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var browseRepository: BrowseRepository
    private lateinit var reviewStore: InMemoryReviewStore
    private lateinit var rateReviewInteractor: RateReviewInteractor

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        browseRepository = mock(BrowseRepository::class.java)
        reviewStore = InMemoryReviewStore()
        rateReviewInteractor = mock(RateReviewInteractor::class.java)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `load exposes committed canonical rows and passes media id`() = runTest {
        val review = Review().apply {
            id = 33L
            media.id = 100L
            media.type = MediaType.ANIME.name
        }
        val content = PageContainer<Review>().apply { pageData = listOf(review) }
        val queryKey = ReviewQueryKey(mediaId = 100L, mediaType = MediaType.ANIME, sort = null)
        reviewStore.apply(
            ReviewStoreChange.PageLoaded(
                queryKey = queryKey,
                page = 1,
                token = 1L,
                reviews = listOf(review.toReviewRecord(revision = 1L)),
                pageInfo = null,
            ),
        )
        doReturn(Result.success(content))
            .`when`(browseRepository)
            .getReviewBrowse(
                mediaId = 100L,
                page = 1,
                perPage = KeyUtil.PAGING_LIMIT,
                type = MediaType.ANIME,
                asHtml = false,
                commitToStore = true,
                queryKey = queryKey,
                readToken = 1L,
            )
        val vm = ReviewViewModel(browseRepository = browseRepository, reviewStore = reviewStore, requestSequence = RequestSequence(), rateReviewInteractor = rateReviewInteractor)
        val collector = backgroundScope.launch { vm.state.collect {} }

        vm.load(mediaId = 100L, type = MediaType.ANIME, page = 1)
        advanceUntilIdle()

        val state = requireNotNull(vm.state.value)
        assertEquals(listOf(33L), state.content.pageData.map { it.id })
        verify(browseRepository).getReviewBrowse(
            mediaId = 100L,
            page = 1,
            perPage = KeyUtil.PAGING_LIMIT,
            type = MediaType.ANIME,
            asHtml = false,
            commitToStore = true,
            queryKey = queryKey,
            readToken = 1L,
        )
        collector.cancel()
    }

    @Test
    fun `load exposes repository failure in section state`() = runTest {
        val queryKey = ReviewQueryKey(mediaId = 100L, mediaType = null, sort = null)
        doReturn(Result.failure<PageContainer<Review>>(RuntimeException("Review failed")))
            .`when`(browseRepository)
            .getReviewBrowse(
                mediaId = 100L,
                page = 1,
                perPage = KeyUtil.PAGING_LIMIT,
                type = null,
                asHtml = false,
                commitToStore = true,
                queryKey = queryKey,
                readToken = 1L,
            )
        val vm = ReviewViewModel(browseRepository = browseRepository, reviewStore = reviewStore, requestSequence = RequestSequence(), rateReviewInteractor = rateReviewInteractor)
        val collector = backgroundScope.launch { vm.state.collect {} }

        vm.load(mediaId = 100L, type = null, page = 1)
        advanceUntilIdle()

        val state = requireNotNull(vm.state.value)
        assertEquals("Review failed", state.errorMessage)
        collector.cancel()
    }

    @Test
    fun `section binding recognizes a committed empty page without treating it as unloaded`() = runTest {
        val queryKey = ReviewQueryKey(mediaId = 100L, mediaType = MediaType.ANIME, sort = null)
        reviewStore.apply(
            ReviewStoreChange.PageLoaded(
                queryKey = queryKey,
                page = 1,
                token = 1L,
                reviews = emptyList(),
                pageInfo = PageInfoRecord(
                    currentPage = 1,
                    lastPage = 1,
                    perPage = KeyUtil.PAGING_LIMIT,
                    total = 0,
                    hasNextPage = false,
                    hasPreviousPage = false,
                ),
            ),
        )
        val vm = ReviewViewModel(
            browseRepository = browseRepository,
            reviewStore = reviewStore,
            requestSequence = RequestSequence(),
            rateReviewInteractor = rateReviewInteractor,
        )

        val section = vm.bindSectionState(mediaId = 100L, type = MediaType.ANIME)

        assertEquals(queryKey, section.query)
        assertTrue(section.hasLoaded)
        assertTrue(section.content.pageData.isEmpty())
        assertFalse(section.isLoading)
        assertNull(section.errorMessage)
        assertFalse(section.canRequestNextPage)
        assertEquals(0, section.lastPageAddedReviewCount)
    }

    @Test
    fun `section binding preserves committed rows and failed append page`() = runTest {
        val queryKey = ReviewQueryKey(mediaId = 100L, mediaType = MediaType.ANIME, sort = null)
        val firstPageReview = Review().apply {
            id = 33L
            media.id = 100L
            media.type = MediaType.ANIME.name
        }
        reviewStore.apply(
            ReviewStoreChange.PageLoaded(
                queryKey = queryKey,
                page = 1,
                token = 5L,
                reviews = listOf(firstPageReview.toReviewRecord(revision = 5L)),
                pageInfo = PageInfoRecord(
                    currentPage = 1,
                    lastPage = 3,
                    perPage = KeyUtil.PAGING_LIMIT,
                    total = 30,
                    hasNextPage = true,
                    hasPreviousPage = false,
                ),
            ),
        )
        doReturn(Result.failure<PageContainer<Review>>(RuntimeException("Review append failed")))
            .`when`(browseRepository)
            .getReviewBrowse(
                mediaId = 100L,
                page = 2,
                perPage = KeyUtil.PAGING_LIMIT,
                type = MediaType.ANIME,
                asHtml = false,
                commitToStore = true,
                queryKey = queryKey,
                readToken = 5L,
            )
        val vm = ReviewViewModel(
            browseRepository = browseRepository,
            reviewStore = reviewStore,
            requestSequence = RequestSequence(),
            rateReviewInteractor = rateReviewInteractor,
        )
        val bound = vm.bindSectionState(mediaId = 100L, type = MediaType.ANIME)
        assertTrue(bound.canRequestNextPage)

        vm.load(mediaId = 100L, type = MediaType.ANIME, page = 2)
        advanceUntilIdle()

        val failed = requireNotNull(vm.currentSectionState(mediaId = 100L, type = MediaType.ANIME))
        assertEquals(queryKey, failed.query)
        assertEquals(listOf(33L), failed.content.pageData.map { it.id })
        assertEquals(2, failed.currentPage)
        assertFalse(failed.isLoading)
        assertEquals("Review append failed", failed.errorMessage)
        assertEquals(5L, failed.requestToken)
        assertEquals(1L, failed.lastCompletedRequestId)
        assertFalse(failed.canRequestNextPage)
    }

    @Test
    fun `section binding does not expose another query request state`() = runTest {
        val vm = ReviewViewModel(
            browseRepository = browseRepository,
            reviewStore = reviewStore,
            requestSequence = RequestSequence(),
            rateReviewInteractor = rateReviewInteractor,
        )
        val animeState = vm.bindSectionState(mediaId = 100L, type = MediaType.ANIME)
        val mangaState = vm.bindSectionState(mediaId = 101L, type = MediaType.MANGA)

        assertEquals(ReviewQueryKey(mediaId = 100L, mediaType = MediaType.ANIME, sort = null), animeState.query)
        assertEquals(ReviewQueryKey(mediaId = 101L, mediaType = MediaType.MANGA, sort = null), mangaState.query)
        assertNull(vm.currentSectionState(mediaId = 100L, type = MediaType.ANIME))
        assertFalse(mangaState.hasLoaded)
        assertTrue(mangaState.content.pageData.isEmpty())
    }

    @Test
    fun `store delete removes review from rendered state`() = runTest {
        val queryKey = ReviewQueryKey(mediaId = 100L, mediaType = MediaType.ANIME, sort = null)
        val review = Review().apply {
            id = 7L
            media.id = 100L
            media.type = MediaType.ANIME.name
        }
        val vm = ReviewViewModel(browseRepository = browseRepository, reviewStore = reviewStore, requestSequence = RequestSequence(), rateReviewInteractor = rateReviewInteractor)
        val collector = backgroundScope.launch { vm.state.collect {} }

        reviewStore.apply(
            ReviewStoreChange.PageLoaded(
                queryKey = queryKey,
                page = 1,
                token = 1L,
                reviews = listOf(review.toReviewRecord(revision = 1L)),
                pageInfo = null,
            ),
        )
        doReturn(Result.success(PageContainer<Review>().apply { pageData = listOf(review) }))
            .`when`(browseRepository)
            .getReviewBrowse(
                mediaId = 100L,
                page = 1,
                perPage = KeyUtil.PAGING_LIMIT,
                type = MediaType.ANIME,
                asHtml = false,
                commitToStore = true,
                queryKey = queryKey,
                readToken = 1L,
            )

        vm.load(mediaId = 100L, type = MediaType.ANIME, page = 1)
        advanceUntilIdle()
        reviewStore.apply(ReviewStoreChange.ReviewDeleted(reviewId = 7L, revision = 1L))
        advanceUntilIdle()

        val state = requireNotNull(vm.state.value)
        assertTrue(state.content.pageData.isEmpty())
        collector.cancel()
    }
}
