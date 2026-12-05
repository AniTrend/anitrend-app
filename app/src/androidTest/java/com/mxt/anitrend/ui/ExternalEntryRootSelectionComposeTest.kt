package com.mxt.anitrend.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.R
import com.mxt.anitrend.view.activity.index.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExternalEntryRootSelectionComposeTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun explicitRootSelectionEndsOwnershipWhenTheExternalEntryIsRestored() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        TestSessionUtil.setAuthenticated(context, authenticated = false)
        val launchIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://anilist.co/anime/1"))
            .setClass(context, MainActivity::class.java)
        ActivityScenario.launch<MainActivity>(launchIntent).use { scenario ->
            var originalEntryId: String? = null
            scenario.onActivity { activity ->
                val controller = navController(activity)
                assertEquals(R.id.mediaFragment, controller.currentDestination?.id)
                originalEntryId = requireNotNull(controller.currentBackStackEntry).id
                activity.findViewById<DrawerLayout>(R.id.drawer_layout).openDrawer(GravityCompat.START, false)
            }
            compose.onNodeWithText(context.getString(R.string.drawer_title_manga)).assertIsDisplayed().performClick()
            compose.waitUntil(timeoutMillis = 10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    ready = navController(activity).currentDestination?.id == R.id.mangaFragment &&
                        !activity.findViewById<DrawerLayout>(R.id.drawer_layout).isDrawerOpen(GravityCompat.START)
                }
                ready
            }
            scenario.onActivity { activity ->
                activity.findViewById<DrawerLayout>(R.id.drawer_layout).openDrawer(GravityCompat.START, false)
            }
            compose.onNodeWithText(context.getString(R.string.drawer_title_anime)).assertIsDisplayed().performClick()
            compose.waitUntil(timeoutMillis = 10_000L) {
                var ready = false
                scenario.onActivity { activity ->
                    ready = navController(activity).currentDestination?.id == R.id.mediaFragment &&
                        !activity.findViewById<DrawerLayout>(R.id.drawer_layout).isDrawerOpen(GravityCompat.START)
                }
                ready
            }
            scenario.recreate()
            scenario.onActivity { activity ->
                val controller = navController(activity)
                assertEquals(originalEntryId, controller.currentBackStackEntry?.id)
                val caller = controller.previousBackStackEntry?.destination?.id
                assertNotNull("the restored entry must retain its normal root caller", caller)
                activity.onBackPressedDispatcher.onBackPressed()
                assertFalse("root selection must end external task ownership", activity.isFinishing)
                assertEquals(caller, controller.currentDestination?.id)
            }
        }
    }

    private fun navController(activity: MainActivity): NavController {
        val host = activity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
        return host.navController
    }
}
