package com.mxt.anitrend.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mxt.anitrend.R
import com.mxt.anitrend.navigation.extension.navigateToMedia
import com.mxt.anitrend.navigation.extension.navigateToProfile
import com.mxt.anitrend.navigation.extension.screenParam
import com.mxt.anitrend.navigation.model.MediaScreenParam
import com.mxt.anitrend.navigation.model.UserScreenParam
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.view.activity.index.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DetailIdentityNavigationTest {
    @Before
    fun setUp() {
        TestSessionUtil.setAuthenticated(ApplicationProvider.getApplicationContext(), authenticated = false)
    }

    @Test
    fun selectingAnotherProfilePreservesItsImmediateCallerAfterRecreation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use { scenario ->
            var callerEntryId: String? = null
            scenario.onActivity { activity ->
                val controller = navController(activity)
                controller.navigateToProfile(UserScreenParam(1L))
                callerEntryId = controller.currentBackStackEntry?.id
                controller.navigateToProfile(UserScreenParam(2L))
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.recreate()
            scenario.onActivity { activity ->
                val controller = navController(activity)
                assertEquals(2L, controller.currentBackStackEntry?.arguments?.screenParam<UserScreenParam>()?.userId)
                activity.onBackPressedDispatcher.onBackPressed()
                assertFalse(activity.isFinishing)
                assertEquals(R.id.profileFragment, controller.currentDestination?.id)
                assertEquals(1L, controller.currentBackStackEntry?.arguments?.screenParam<UserScreenParam>()?.userId)
                assertEquals(callerEntryId, controller.currentBackStackEntry?.id)
            }
        }
    }

    @Test
    fun selectingRelatedMediaPreservesItsImmediateCallerAfterRecreation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use { scenario ->
            var callerEntryId: String? = null
            scenario.onActivity { activity ->
                val controller = navController(activity)
                controller.navigateToMedia(MediaScreenParam(1L, KeyUtil.ANIME))
                callerEntryId = controller.currentBackStackEntry?.id
                controller.navigateToMedia(MediaScreenParam(199L, KeyUtil.ANIME))
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.recreate()
            scenario.onActivity { activity ->
                val controller = navController(activity)
                assertEquals(199L, controller.currentBackStackEntry?.arguments?.screenParam<MediaScreenParam>()?.mediaId)
                activity.onBackPressedDispatcher.onBackPressed()
                assertFalse(activity.isFinishing)
                assertEquals(R.id.mediaFragment, controller.currentDestination?.id)
                assertEquals(1L, controller.currentBackStackEntry?.arguments?.screenParam<MediaScreenParam>()?.mediaId)
                assertEquals(callerEntryId, controller.currentBackStackEntry?.id)
            }
        }
    }

    @Test
    fun repeatedProfileIdDoesNotAddABackStepWhenItsNameHintChanges() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use { scenario ->
            scenario.onActivity { activity ->
                val controller = navController(activity)
                controller.navigateToProfile(UserScreenParam(1L, "Initial name"))
                controller.navigateToProfile(UserScreenParam(1L, "Updated hint"))
                activity.onBackPressedDispatcher.onBackPressed()
                assertFalse(activity.isFinishing)
                assertEquals(R.id.animeFragment, controller.currentDestination?.id)
            }
        }
    }

    @Test
    fun repeatedMediaIdDoesNotAddABackStepWhenItsTypeHintChanges() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use { scenario ->
            scenario.onActivity { activity ->
                val controller = navController(activity)
                controller.navigateToMedia(MediaScreenParam(1L, KeyUtil.ANIME))
                controller.navigateToMedia(MediaScreenParam(1L))
                activity.onBackPressedDispatcher.onBackPressed()
                assertFalse(activity.isFinishing)
                assertEquals(R.id.animeFragment, controller.currentDestination?.id)
            }
        }
    }

    @Test
    fun nameOnlyProfilesDeduplicateOnlyTheSameConsecutiveLookupIdentity() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use { scenario ->
            scenario.onActivity { activity ->
                val controller = navController(activity)
                controller.navigateToProfile(UserScreenParam(0L, "raki"))
                controller.navigateToProfile(UserScreenParam(0L, "raki"))
                controller.navigateToProfile(UserScreenParam(0L, "AniTrend"))
                activity.onBackPressedDispatcher.onBackPressed()
                assertFalse(activity.isFinishing)
                assertEquals("raki", controller.currentBackStackEntry?.arguments?.screenParam<UserScreenParam>()?.initialName)
                activity.onBackPressedDispatcher.onBackPressed()
                assertEquals(R.id.animeFragment, controller.currentDestination?.id)
            }
        }
    }

    @Test
    fun warmMediaDeliveryRetainsThePreviousDetailAcrossRecreation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val launchIntent = Intent(context, MainActivity::class.java)
        ActivityScenario.launch<MainActivity>(launchIntent).use { scenario ->
            scenario.onActivity { activity ->
                navController(activity).navigateToMedia(MediaScreenParam(1L, KeyUtil.ANIME))
                val incoming = Intent(Intent.ACTION_VIEW, Uri.parse("https://anilist.co/anime/199"))
                    .setClass(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                // ActivityScenario cannot deliver a platform warm intent; invoke the production override.
                activity.javaClass.getDeclaredMethod("onNewIntent", Intent::class.java).apply {
                    isAccessible = true
                }.invoke(activity, incoming)
                activity.setIntent(launchIntent)
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.recreate()
            scenario.onActivity { activity ->
                val controller = navController(activity)
                assertEquals(199L, controller.currentBackStackEntry?.arguments?.screenParam<MediaScreenParam>()?.mediaId)
                activity.onBackPressedDispatcher.onBackPressed()
                assertFalse(activity.isFinishing)
                assertEquals(1L, controller.currentBackStackEntry?.arguments?.screenParam<MediaScreenParam>()?.mediaId)
            }
        }
    }

    private fun navController(activity: MainActivity): NavController {
        val host = activity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
        return host.navController
    }
}
