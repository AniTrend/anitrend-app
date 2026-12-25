package com.mxt.anitrend.view.fragment.detail

import com.mxt.anitrend.data.store.feed.FeedQueryKey
import com.mxt.anitrend.data.store.feed.FeedScope
import com.mxt.anitrend.graphql.generated.ActivityType
import com.mxt.anitrend.viewmodel.UserFeedViewModel
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileFeedSectionIdentityTest {
    @Test
    fun `profile section accepts only its exact user category and page generation`() {
        val expectedQuery = FeedQueryKey(
            scope = FeedScope.USER,
            userId = 42L,
            mediaId = null,
            activityType = ActivityType.TEXT,
            isFollowing = null,
            isMixed = null,
        )
        val expectedRequest = UserFeedViewModel.FeedRequestIdentity(
            queryKey = expectedQuery,
            requestToken = 5L,
            generation = 8L,
            page = 2,
        )

        assertTrue(
            UserFeedViewModel.UiState.Loading(expectedRequest)
                .matchesProfileRequest(expectedQuery, expectedRequest),
        )
        assertFalse(
            UserFeedViewModel.UiState.Loading(expectedRequest.copy(queryKey = expectedQuery.copy(userId = 99L)))
                .matchesProfileRequest(expectedQuery, expectedRequest),
        )
        assertFalse(
            UserFeedViewModel.UiState.Loading(expectedRequest.copy(queryKey = expectedQuery.copy(activityType = ActivityType.MEDIA_LIST)))
                .matchesProfileRequest(expectedQuery, expectedRequest),
        )
        assertFalse(
            UserFeedViewModel.UiState.Loading(expectedRequest.copy(generation = 9L))
                .matchesProfileRequest(expectedQuery, expectedRequest),
        )
        assertFalse(
            UserFeedViewModel.UiState.Loading(expectedRequest.copy(requestToken = 4L))
                .matchesProfileRequest(expectedQuery, expectedRequest),
        )
        assertFalse(
            UserFeedViewModel.UiState.Loading(expectedRequest.copy(page = 1))
                .matchesProfileRequest(expectedQuery, expectedRequest),
        )
        assertFalse(
            UserFeedViewModel.UiState.Loading(null)
                .matchesProfileRequest(expectedQuery, expectedRequest),
        )
        assertFalse(
            UserFeedViewModel.UiState.Loading(expectedRequest)
                .matchesProfileRequest(expectedQuery, null),
        )
    }
}
