package com.mxt.anitrend.view.activity.base

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WelcomeActivityTest {
    @Test
    fun `only an incomplete non-fresh welcome launch bypasses onboarding`() {
        assertTrue(WelcomeActivity.shouldBypassOnboarding(isFreshInstall = false, onboardingCompleted = false))
        assertFalse(WelcomeActivity.shouldBypassOnboarding(isFreshInstall = true, onboardingCompleted = false))
        assertFalse(WelcomeActivity.shouldBypassOnboarding(isFreshInstall = false, onboardingCompleted = true))
    }
}
