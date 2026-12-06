package com.mxt.anitrend.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.view.activity.index.LoginActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LoginOAuthColdRedirectTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun coldOAuthErrorCallbackIsHandledAfterLoginReachesStartedWithoutCompletingFirstRun() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        TestSessionUtil.setAuthenticated(context, authenticated = false)
        val settings = Settings(context).apply { isFreshInstall = true }
        val callback = Uri.parse(
            "intent://com.mxt.anitrend?error=access_denied&error_description=cancelled#Intent;scheme=intent;end",
        )
        val launchIntent = Intent(Intent.ACTION_VIEW, callback).setClass(context, LoginActivity::class.java)

        try {
            ActivityScenario.launch<LoginActivity>(launchIntent).use { scenario ->
                scenario.onActivity { activity ->
                    assertEquals(callback, activity.intent.data)
                    assertTrue(activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
                }
                val errorText = "cancelled"
                compose.waitUntil(timeoutMillis = 15_000L) {
                    compose.onAllNodesWithText(errorText, substring = true).fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText(errorText, substring = true).assertIsDisplayed()
                assertTrue(settings.isFreshInstall)
                assertFalse("an OAuth error must not authenticate the user", settings.isAuthenticated)
            }
        } finally {
            settings.isFreshInstall = false
        }
    }
}
