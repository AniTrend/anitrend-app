@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.widget

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.R
import com.mxt.anitrend.domain.model.MediaSummaryRecord
import com.mxt.anitrend.domain.model.ReviewRecord
import com.mxt.anitrend.domain.model.UserSummaryRecord
import com.mxt.anitrend.graphql.generated.ReviewRating
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.review.ReviewImageAction
import com.mxt.anitrend.ui.review.ReviewList
import com.mxt.anitrend.ui.markdown.createPreviewMarkwon
import com.mxt.anitrend.viewmodel.ReviewVotePendingState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReviewListComposeTest {

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun bannerReviewListKeepsVoteStateAcrossRowRemovalAndForwardsReviewIdentity() {
        runAndroidComposeUiTest<ProgressLayoutTestActivity> {
            val hostActivity = requireNotNull(activity)
            val markwon = createPreviewMarkwon(hostActivity)
            val review = review(42L, ReviewRating.UP_VOTE.name)
            val rows = mutableStateOf(listOf(review))
            val voteStates = mutableStateOf(emptyMap<Long, ReviewVotePendingState>())
            var requestedVote: Pair<Long, ReviewRating>? = null
            val imageActions = mutableListOf<ReviewImageAction>()
            val readMoreReviews = mutableListOf<Pair<Long, String?>>()

            hostActivity.installComposeContent {
                AniTrendTheme {
                    ReviewList(
                        reviews = rows.value,
                        markwon = markwon,
                        isBanner = true,
                        voteStates = voteStates.value,
                        listState = rememberLazyListState(),
                        onVote = { item, rating ->
                            if (voteStates.value[item.id]?.isLoading(rating) != true) {
                                requestedVote = item.id to rating
                            }
                        },
                        onImageAction = { action, _ -> imageActions += action },
                        onReviewClick = { item -> readMoreReviews += item.id to item.summary },
                        onLoadMore = {},
                    )
                }
            }

            val upVoteDescription = hostActivity.getString(R.string.description_review_vote_up)
            val busyDescription = hostActivity.getString(R.string.busy_please_wait)
            val readMoreLabel = hostActivity.getString(R.string.text_read_more)
            onNodeWithText("Preferred").assertIsDisplayed()
            onNodeWithText("summary").assertIsDisplayed()
            onNodeWithContentDescription(upVoteDescription).assertIsSelected().assertHasClickAction()
            onNodeWithContentDescription("Preferred").performClick()
            onNodeWithContentDescription("Preferred").performSemanticsAction(SemanticsActions.OnLongClick) { action -> action() }

            onNodeWithContentDescription(upVoteDescription).performClick()
            onNodeWithText(readMoreLabel).assertHasClickAction().performClick()
            runOnIdle {
                assertEquals(42L to ReviewRating.UP_VOTE, requestedVote)
                assertEquals(listOf(42L to "summary"), readMoreReviews)
                assertEquals(
                    listOf(ReviewImageAction.OPEN_MEDIA, ReviewImageAction.LONG_PRESS_MEDIA),
                    imageActions,
                )
                voteStates.value = mapOf(42L to ReviewVotePendingState(upVoteToken = 7L))
            }
            onNodeWithContentDescription(upVoteDescription)
                .assertIsDisplayed()
                .assertIsSelected()
                .assertIsNotEnabled()
                .assert(
                    SemanticsMatcher.expectValue(
                        SemanticsProperties.StateDescription,
                        busyDescription,
                    ),
                )

            runOnIdle { rows.value = listOf(review.copy(summary = "updated summary")) }
            onNodeWithText("updated summary").assertIsDisplayed()
            onNodeWithText(readMoreLabel).assertHasClickAction().performClick()
            runOnIdle { assertEquals(42L to "updated summary", readMoreReviews.last()) }
            runOnIdle { rows.value = emptyList() }
            onNodeWithText("Preferred").assertDoesNotExist()
            runOnIdle { rows.value = listOf(review.copy(summary = "updated summary")) }
            onNodeWithContentDescription(upVoteDescription)
                .assertIsDisplayed()
                .assertIsSelected()
                .assertIsNotEnabled()
                .assert(
                    SemanticsMatcher.expectValue(
                        SemanticsProperties.StateDescription,
                        busyDescription,
                    ),
                )

            runOnIdle { voteStates.value = emptyMap() }
            onNodeWithText("80", substring = true).assertIsDisplayed()
            onNodeWithText("20", substring = true).assertIsDisplayed()
        }
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun seriesReviewListDispatchesProfileAndCoverActionsAndUsesItsOwnRowVariant() {
        runAndroidComposeUiTest<ProgressLayoutTestActivity> {
            val hostActivity = requireNotNull(activity)
            val markwon = createPreviewMarkwon(hostActivity)
            val review = review(51L, null)
            val actions = mutableListOf<ReviewImageAction>()
            val readMoreReviewIds = mutableListOf<Long>()

            hostActivity.installComposeContent {
                AniTrendTheme {
                    ReviewList(
                        reviews = listOf(review),
                        markwon = markwon,
                        isBanner = false,
                        voteStates = emptyMap(),
                        listState = rememberLazyListState(),
                        onVote = { _, _ -> },
                        onImageAction = { action, _ -> actions += action },
                        onReviewClick = { item -> readMoreReviewIds += item.id },
                        onLoadMore = {},
                    )
                }
            }

            val profileDescription = hostActivity.getString(R.string.description_review_open_profile, "alice")
            val readMoreLabel = hostActivity.getString(R.string.text_read_more)
            onNodeWithText("alice").assertIsDisplayed()
            onNodeWithContentDescription(profileDescription).assertIsDisplayed().performClick()
            onNodeWithContentDescription("Preferred").performSemanticsAction(SemanticsActions.OnLongClick) { action -> action() }
            onNodeWithText(readMoreLabel).assertHasClickAction().performClick()
            runOnIdle {
                assertEquals(
                    listOf(ReviewImageAction.OPEN_PROFILE, ReviewImageAction.LONG_PRESS_MEDIA),
                    actions,
                )
                assertEquals(listOf(51L), readMoreReviewIds)
            }
        }
    }

    @Test
    fun seriesReviewReadMoreKeepsItsIntrinsicLabelBesideThreeDigitVotes() {
        assertSeriesReviewActionLayout(fontScale = 1f, layoutDirection = LayoutDirection.Ltr)
    }

    @Test
    fun largeRtlSeriesReviewActionsWrapWithoutFracturingTheReadMoreLabel() {
        assertSeriesReviewActionLayout(fontScale = 2f, layoutDirection = LayoutDirection.Rtl)
    }

    @OptIn(ExperimentalTestApi::class)
    private fun assertSeriesReviewActionLayout(fontScale: Float, layoutDirection: LayoutDirection) {
        runAndroidComposeUiTest<ProgressLayoutTestActivity> {
            val hostActivity = requireNotNull(activity)
            val markwon = createPreviewMarkwon(hostActivity)
            val row = review(51L, null).copy(rating = 279, ratingAmount = 545)
            hostActivity.installComposeContent {
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density, fontScale),
                    LocalLayoutDirection provides layoutDirection,
                ) {
                    AniTrendTheme {
                        Box(Modifier.width(304.dp)) {
                            ReviewList(
                                reviews = listOf(row),
                                markwon = markwon,
                                isBanner = false,
                                voteStates = emptyMap(),
                                listState = rememberLazyListState(),
                                onVote = { _, _ -> },
                                onImageAction = { _, _ -> },
                                onReviewClick = {},
                                onLoadMore = {},
                            )
                        }
                    }
                }
            }
            val label = hostActivity.getString(R.string.text_read_more)
            val layouts = mutableListOf<TextLayoutResult>()
            onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action -> action(layouts) }
            assertEquals("the action must have its full natural label width at $fontScale", 1, layouts.single().lineCount)
            val labelLayout = layouts.single()
            val glyphWidth = labelLayout.getLineRight(0) - labelLayout.getLineLeft(0)
            assertTrue(
                "the complete action glyphs fit its measured width: size=${labelLayout.size}, glyphWidth=$glyphWidth",
                glyphWidth <= labelLayout.size.width + 1f,
            )
            assertFalse("the action label must not be ellipsized", labelLayout.isLineEllipsized(0))
            val readBounds = onNodeWithText(label).fetchSemanticsNode().touchBoundsInRoot
            val upBounds = onNodeWithContentDescription(hostActivity.getString(R.string.description_review_vote_up))
                .assertIsDisplayed().fetchSemanticsNode().touchBoundsInRoot
            val downBounds = onNodeWithContentDescription(hostActivity.getString(R.string.description_review_vote_down))
                .assertIsDisplayed().fetchSemanticsNode().touchBoundsInRoot
            val minimumTarget = 48f * hostActivity.resources.displayMetrics.density
            assertTrue("Read More retains its touch width", readBounds.width >= minimumTarget)
            assertTrue("Read More retains its touch height", readBounds.height >= minimumTarget)
            assertFalse("Read More and up-vote targets must not overlap", readBounds.overlaps(upBounds))
            assertFalse("Read More and down-vote targets must not overlap", readBounds.overlaps(downBounds))
            onNodeWithText("279", substring = true).assertIsDisplayed()
            onNodeWithText("266", substring = true).assertIsDisplayed()
        }
    }

    private fun review(id: Long, userRating: String?) = ReviewRecord(
        id = id,
        summary = "summary",
        mediaType = "ANIME",
        body = "body",
        rating = 80,
        ratingAmount = 100,
        userRating = userRating,
        score = 80,
        isPrivate = false,
        createdAt = 1_600_000_000L,
        user = UserSummaryRecord(
            id = 7L,
            name = "alice",
            avatar = null,
            siteUrl = null,
        ),
        media = MediaSummaryRecord(
            id = 44L,
            titleUserPreferred = "Preferred",
            titleRomaji = null,
            titleEnglish = null,
            titleOriginal = null,
            coverImage = null,
            bannerImage = null,
            type = "ANIME",
            format = null,
            episodes = 12,
            chapters = 0,
            volumes = 0,
            status = null,
            siteUrl = null,
        ),
        revision = 1L,
    )
}
