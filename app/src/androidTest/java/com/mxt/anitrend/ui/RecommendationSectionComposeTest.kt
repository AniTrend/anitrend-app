package com.mxt.anitrend.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.R
import java.util.concurrent.atomic.AtomicInteger
import com.mxt.anitrend.domain.model.FuzzyDateRecord
import com.mxt.anitrend.domain.model.MediaSummaryRecord
import com.mxt.anitrend.domain.model.RecommendationPageResult
import com.mxt.anitrend.domain.model.RecommendationRecord
import com.mxt.anitrend.repository.MediaRepository
import com.mxt.anitrend.view.fragment.detail.MediaRecommendationsSection
import com.mxt.anitrend.viewmodel.MediaRecommendationsViewModel
import com.mxt.anitrend.widget.ProgressLayoutTestActivity
import io.mockk.coEvery
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RecommendationSectionComposeTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun refreshErrorKeepsRetryOnTheFailedPagingRequest() {
        val calls = AtomicInteger()
        val repository = mockk<MediaRepository>()
        coEvery {
            repository.getMediaRecommendations(any(), any(), any(), any(), any(), any())
        } coAnswers {
            if (calls.incrementAndGet() == 1) {
                Result.failure(IllegalStateException("first request failed"))
            } else {
                Result.success(RecommendationPageResult(listOf(recommendation(3L, "Recovered recommendation")), null))
            }
        }
        ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
            scenario.onActivity { host ->
                val viewModel = MediaRecommendationsViewModel(repository)
                host.viewModelStore.put("recommendation-retry", viewModel)
                val section = MediaRecommendationsSection(
                    context = host,
                    viewModel = viewModel,
                    mediaId = 1L,
                    mediaType = "ANIME",
                    isAdultContent = false,
                    scoreFormat = null,
                    onOpenMedia = { _, _ -> },
                    onLongPressMedia = { _, _ -> false },
                )
                host.setContentView(section.createView(host.layoutInflater, null))
                section.start(host)
                section.select()
            }
            compose.waitUntil(10_000L) {
                compose.onAllNodesWithText("first request failed").fetchSemanticsNodes().isNotEmpty()
            }
            val retryLabel = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.try_again)
            compose.onNodeWithText(retryLabel).performClick()
            compose.waitUntil(10_000L) {
                compose.onAllNodesWithText("Recovered recommendation").fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(2, calls.get())
        }
    }

    @Test
    fun refreshFailureKeepsRecommendationsVisibleUntilPagingRetrySucceeds() {
        val calls = AtomicInteger()
        val repository = mockk<MediaRepository>()
        coEvery {
            repository.getMediaRecommendations(any(), any(), any(), any(), any(), any())
        } coAnswers {
            when (calls.incrementAndGet()) {
                1 -> Result.success(
                    RecommendationPageResult(listOf(recommendation(4L, "Existing recommendation")), null),
                )
                2 -> Result.failure(IllegalStateException("refresh failed"))
                else -> Result.success(
                    RecommendationPageResult(listOf(recommendation(4L, "Existing recommendation")), null),
                )
            }
        }
        ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
            lateinit var section: MediaRecommendationsSection
            scenario.onActivity { host ->
                val viewModel = MediaRecommendationsViewModel(repository)
                host.viewModelStore.put("recommendation-refresh-retry", viewModel)
                section = MediaRecommendationsSection(
                    context = host,
                    viewModel = viewModel,
                    mediaId = 1L,
                    mediaType = "ANIME",
                    isAdultContent = false,
                    scoreFormat = null,
                    onOpenMedia = { _, _ -> },
                    onLongPressMedia = { _, _ -> false },
                )
                host.setContentView(section.createView(host.layoutInflater, null))
                section.start(host)
                section.select()
            }
            compose.waitUntil(10_000L) {
                compose.onAllNodesWithText("Existing recommendation").fetchSemanticsNodes().isNotEmpty()
            }
            scenario.onActivity { section.onRefresh() }
            compose.waitUntil(10_000L) {
                compose.onAllNodesWithText("refresh failed").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Existing recommendation").assertIsDisplayed()
            val retryLabel = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.try_again)
            compose.onNodeWithText(retryLabel).performClick()
            compose.waitUntil(10_000L) { calls.get() == 3 }
            compose.waitForIdle()
            compose.onNodeWithText("Existing recommendation").assertIsDisplayed()
            assertEquals(3, calls.get())
        }
    }

    @Test
    fun recommendationsForTheSameMediaKeepDistinctKeysAndActions() {
        val repository = mockk<MediaRepository>()
        coEvery { repository.getMediaRecommendations(any(), any(), any(), any(), any(), any()) } returns Result.success(
            RecommendationPageResult(listOf(recommendation(1L, "First recommendation"), recommendation(2L, "Second recommendation")), null),
        )
        ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
            var clicked: Long? = null
            var longPressed: Long? = null
            lateinit var section: MediaRecommendationsSection
            scenario.onActivity { host ->
                val viewModel = MediaRecommendationsViewModel(repository)
                host.viewModelStore.put("recommendations", viewModel)
                section = MediaRecommendationsSection(
                    context = host,
                    viewModel = viewModel,
                    mediaId = 1L,
                    mediaType = "ANIME",
                    isAdultContent = false,
                    scoreFormat = null,
                    onOpenMedia = { _, item -> clicked = item.id },
                    onLongPressMedia = { _, item ->
                        longPressed = item.id
                        true
                    },
                )
                host.setContentView(section.createView(host.layoutInflater, null))
                section.start(host)
                section.select()
            }
            compose.waitUntil(10_000L) {
                compose.onAllNodesWithText("First recommendation").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("First recommendation").assertIsDisplayed().performClick()
            compose.onNodeWithText("Second recommendation").assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.OnLongClick) { action -> action() }
            assertEquals(1L, clicked)
            assertEquals(2L, longPressed)
            scenario.onActivity { section.select() }
            compose.waitForIdle()
            compose.onAllNodesWithText("First recommendation").assertCountEquals(1)
        }
    }

    private fun recommendation(id: Long, title: String) = RecommendationRecord(
        id = id,
        mediaRecommendation = MediaSummaryRecord(
            id = 42L,
            titleUserPreferred = title,
            titleRomaji = title,
            titleEnglish = null,
            titleOriginal = null,
            coverImage = null,
            type = "ANIME",
            format = "TV",
            episodes = 12,
            chapters = 0,
            volumes = 0,
            status = "FINISHED",
            siteUrl = null,
            isFavourite = false,
            startDate = FuzzyDateRecord(year = 2024, month = 1, day = 1),
            nextAiringEpisode = null,
            averageScore = 80,
        ),
        rating = null,
        user = null,
        userRating = null,
    )
}
