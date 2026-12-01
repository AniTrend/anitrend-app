package com.mxt.anitrend.ui

import android.content.Context
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import com.mxt.anitrend.widget.ProgressLayoutTestActivity
import com.mxt.anitrend.widget.installComposeContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.onboarding.OnboardingScreen
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.view.activity.base.OnboardingViewModel.OnboardingPage
import com.mxt.anitrend.view.activity.base.WelcomeActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OnboardingPagerComposeTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun swipeDirectionFollowsLtrAndRtlLayoutDirection() {
        assertSwipeAdvances(LayoutDirection.Ltr, nextIsLeft = true)
        assertSwipeAdvances(LayoutDirection.Rtl, nextIsLeft = false)
    }

    private fun assertSwipeAdvances(layoutDirection: LayoutDirection, nextIsLeft: Boolean) {
        var page by mutableStateOf(OnboardingPage.DISCOVER)
        ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
            lateinit var host: ProgressLayoutTestActivity
            scenario.onActivity { host = it }
            host.installComposeContent {
                CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                    AniTrendTheme(theme = "light") {
                        OnboardingScreen(
                            currentPage = page,
                            authenticated = false,
                            connecting = false,
                            onPageChanged = { page = it },
                            onConnect = {},
                            onGuest = {},
                            onContinue = {},
                            onPrivacy = {},
                        )
                    }
                }
            }

            compose.onNodeWithTag("onboarding-page:DISCOVER", useUnmergedTree = true).assertIsDisplayed()
            compose.onNodeWithTag("onboarding-pager").performTouchInput {
                if (nextIsLeft) swipeLeft() else swipeRight()
            }
            compose.waitForIdle()
            compose.onNodeWithTag("onboarding-page:TRACK", useUnmergedTree = true).assertIsDisplayed()
            compose.onNodeWithTag("onboarding-pager").performTouchInput {
                if (nextIsLeft) swipeRight() else swipeLeft()
            }
            compose.waitForIdle()
            compose.onNodeWithTag("onboarding-page:DISCOVER", useUnmergedTree = true).assertIsDisplayed()
        }
    }

    @Test
    fun pageAndControlsRestoreAfterSwipingAndRecreation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        TestSessionUtil.setAuthenticated(context, authenticated = false)
        val settings = Settings(context).apply { isFreshInstall = true }
        try {
            ActivityScenario.launch(WelcomeActivity::class.java).use { scenario ->
                lateinit var next: String
                lateinit var previous: String
                lateinit var lastPagePosition: String
                var nextIsLeft = true
                scenario.onActivity {
                    next = it.getString(R.string.action_onboarding_next)
                    previous = it.getString(R.string.action_onboarding_previous)
                    lastPagePosition = it.getString(R.string.label_onboarding_page, 4, 4)
                    nextIsLeft = it.resources.configuration.layoutDirection != View.LAYOUT_DIRECTION_RTL
                }
                compose.waitForIdle()
                assertPage("DISCOVER")
                compose.onNodeWithTag("onboarding-pager").performTouchInput { if (nextIsLeft) swipeLeft() else swipeRight() }
                compose.waitForIdle()
                assertPage("TRACK")
                compose.onNodeWithText(next).performClick()
                compose.waitForIdle()
                assertPage("SOCIAL")
                compose.onNodeWithText(previous).performClick()
                compose.waitForIdle()
                assertPage("TRACK")

                scenario.recreate()
                compose.waitForIdle()
                assertPage("TRACK")
                compose.onNodeWithTag("onboarding-pager").performTouchInput { if (nextIsLeft) swipeLeft() else swipeRight() }
                compose.waitForIdle()
                assertPage("SOCIAL")
                compose.onNodeWithText(next).performClick()
                compose.waitForIdle()
                assertPage("START")
                compose.onNodeWithText(lastPagePosition).assertIsDisplayed()
            }
        } finally {
            settings.isFreshInstall = false
        }
    }

    private fun assertPage(id: String) {
        compose.onNodeWithTag("onboarding-page:$id", useUnmergedTree = true).assertIsDisplayed()
    }
}
