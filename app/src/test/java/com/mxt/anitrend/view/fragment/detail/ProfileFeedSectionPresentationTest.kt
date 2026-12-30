package com.mxt.anitrend.view.fragment.detail

import org.junit.Assert.assertEquals
import org.junit.Test

class ProfileFeedSectionPresentationTest {
    @Test
    fun `cached rows remain visible while refresh is pending or fails`() {
        assertEquals(
            ProfileFeedSection.SurfaceState.Content,
            profileFeedSurfaceState(hasItems = true, isLoading = true),
        )
        assertEquals(
            ProfileFeedSection.SurfaceState.Content,
            profileFeedSurfaceState(hasItems = true, isLoading = false, errorMessage = "Offline"),
        )
    }

    @Test
    fun `empty feed keeps its loading and error presentations`() {
        assertEquals(
            ProfileFeedSection.SurfaceState.Loading,
            profileFeedSurfaceState(hasItems = false, isLoading = true),
        )
        assertEquals(
            ProfileFeedSection.SurfaceState.Error("Offline"),
            profileFeedSurfaceState(hasItems = false, isLoading = false, errorMessage = "Offline"),
        )
    }
}
