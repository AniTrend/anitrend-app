@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.ui

import android.app.Activity
import android.content.Intent
import android.widget.ImageButton
import androidx.appcompat.widget.Toolbar
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.mxt.anitrend.BuildConfig
import com.mxt.anitrend.R
import com.mxt.anitrend.model.entity.anilist.User
import com.mxt.anitrend.model.entity.anilist.meta.MediaListOptions
import com.mxt.anitrend.model.entity.anilist.meta.UserOptions
import com.mxt.anitrend.repository.UserRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import com.mxt.anitrend.navigation.extension.navigateToRootMediaList
import com.mxt.anitrend.navigation.model.UserScreenParam
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.view.activity.index.MainActivity
import com.mxt.anitrend.view.fragment.settings.SettingsCategoryRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.koin.core.context.GlobalContext
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
class ToolbarHomeNavigationTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        TestSessionUtil.setAuthenticated(context, authenticated = true)
    }

    private fun launchEntryPoint(name: String): ActivityScenario<Activity> {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val intent =
            EntryPointFixtures.authenticated(context)
                .first { it.name == name }
                .intentProvider(context)
        @Suppress("UNCHECKED_CAST")
        return ActivityScenario.launch<Activity>(intent) as ActivityScenario<Activity>
    }

    /** AppCompat exposes no public ID for the toolbar navigation button. */
    private fun toolbarNavButton(activity: Activity): ImageButton? {
        val toolbar = activity.findViewById<Toolbar>(R.id.toolbar)
        val method = Toolbar::class.java.getDeclaredMethod("getNavButtonView")
        method.isAccessible = true
        return method.invoke(toolbar) as? ImageButton
    }

    private fun assertVisibleSecondaryBack(activity: Activity) {
        val toolbar = activity.findViewById<Toolbar>(R.id.toolbar)
        assertTrue("secondary destinations must not show a toolbar title", toolbar.title.isNullOrEmpty())
        assertEquals(activity.getString(R.string.Go_Back), toolbar.navigationContentDescription.toString())
        val navButton = toolbarNavButton(activity)
        assertNotNull("secondary destinations must expose a Back button", navButton)
        assertTrue("the Back button must be visible", navButton!!.isShown)
        assertEquals(activity.getString(R.string.Go_Back), navButton.contentDescription.toString())
        assertNotNull("the Back button must have a visible drawable", navButton.drawable)
        assertTrue("the Back drawable must mirror in RTL", navButton.drawable.isAutoMirrored)
    }

    @Test
    fun mediaDetailsKeepToolbarActionsAndBackWithoutToolbarTitle() {
        launchEntryPoint("MediaFragment").use { scenario ->
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                val toolbar = activity.findViewById<Toolbar>(R.id.toolbar)
                assertTrue("secondary destinations must not repeat their title in the toolbar", toolbar.title.isNullOrEmpty())
                assertEquals(activity.getString(R.string.Go_Back), toolbar.navigationContentDescription.toString())
                assertNotNull("secondary destinations must expose Back", toolbarNavButton(activity))
                assertTrue("the media share action must remain available", toolbar.menu.findItem(R.id.action_share).isVisible)
            }
        }
    }

    @Test
    fun rootMediaListKeepsDrawerChromeAndMediaTypeTitle() {
        launchEntryPoint("MainActivity").use { scenario ->
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                val host = (activity as MainActivity).supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
                host.navController.navigateToRootMediaList(
                    UserScreenParam(userId = 1L, initialName = "test-user"),
                    KeyUtil.ANIME,
                )
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                val toolbar = activity.findViewById<Toolbar>(R.id.toolbar)
                assertEquals(activity.getString(R.string.title_anime_list), toolbar.title.toString())
                assertEquals(activity.getString(R.string.navigation_drawer_open), toolbar.navigationContentDescription.toString())
                assertTrue("the root navigation menu must remain available", toolbar.menu.findItem(R.id.action_search).isVisible)
            }
        }
    }

    @Test
    fun pushedMediaListUsesTitleFreeBackChrome() {
        launchEntryPoint("MediaListFragment").use { scenario ->
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                val toolbar = activity.findViewById<Toolbar>(R.id.toolbar)
                assertTrue("pushed media lists must not show a toolbar title", toolbar.title.isNullOrEmpty())
                assertEquals(activity.getString(R.string.Go_Back), toolbar.navigationContentDescription.toString())
                assertNotNull("pushed media lists must expose Back", toolbarNavButton(activity))
            }
        }
    }

    @Test
    fun settingsIngressBackSurvivesChangelogReturnAndActivityRestoration() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val settings = Settings(context)
        TestSessionUtil.setAuthenticated(context, authenticated = false)
        settings.versionCode = BuildConfig.versionCode - 1
        // This scalar route reaches MainActivity after the guest onboarding handoff.
        val launchIntent = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_ROUTE, MainActivity.ROUTE_SETTINGS)
            .putExtra(SettingsCategoryRegistry.ARG_CATEGORY_ID, "customize")

        try {
            ActivityScenario.launch<MainActivity>(launchIntent).use { scenario ->
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                scenario.onActivity { activity ->
                    val host = (activity as MainActivity).supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
                    assertEquals(R.id.changelogFragment, host.navController.currentDestination?.id)
                    assertVisibleSecondaryBack(activity)
                    toolbarNavButton(activity)!!.performClick()
                    assertFalse("Back from the changelog must return to Appearance, not finish the task", activity.isFinishing)
                }
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                scenario.onActivity { activity ->
                    val host = (activity as MainActivity).supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
                    assertEquals(R.id.appearanceSettingsFragment, host.navController.currentDestination?.id)
                    assertVisibleSecondaryBack(activity)
                }

                scenario.recreate()
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                var callerDestination: Int? = null
                scenario.onActivity { activity ->
                    val host = (activity as MainActivity).supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
                    assertEquals(R.id.appearanceSettingsFragment, host.navController.currentDestination?.id)
                    callerDestination = host.navController.previousBackStackEntry?.destination?.id
                    assertNotNull("Appearance must preserve its Back destination", callerDestination)
                    assertVisibleSecondaryBack(activity)
                    toolbarNavButton(activity)!!.performClick()
                    assertFalse("restored Back must return to its caller, not finish the task", activity.isFinishing)
                }
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                scenario.onActivity { activity ->
                    val host = (activity as MainActivity).supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
                    assertEquals(callerDestination, host.navController.currentDestination?.id)
                }
            }
        } finally {
            TestSessionUtil.setAuthenticated(context, authenticated = true)
        }
    }

    /**
     * The ROUTE_MEDIA_LIST entry (media-list shortcuts and the ingress route)
     * is pushed by default (NFR-002), so the up affordance returns to the
     * caller beneath the list instead of finishing the task. This test drives
     * the production toolbar navigation listener path: clicking the toolbar
     * navigation button invokes the listener the destination listener
     * registered on the toolbar, which forwards to
     * [com.mxt.anitrend.view.activity.index.MainActivity.navigateBackFromDestination].
     * The caller is captured from the back stack because the root beneath the
     * list depends on the configured startup page.
     */
    @Test
    fun pushedMediaList_toolbarUpReturnsToPreviousDestinationWithoutFinishingTask() {
        launchEntryPoint("MediaListFragment").use { scenario ->
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            var callerDestination: Int? = null
            scenario.onActivity { activity ->
                val host = (activity as MainActivity).supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
                assertEquals(R.id.mediaListFragment, host.navController.currentDestination?.id)
                callerDestination = host.navController.previousBackStackEntry?.destination?.id
                assertFalse("pushed media list must have a caller beneath it", callerDestination == null)
                val navButton = toolbarNavButton(activity)
                assertNotNull("pushed destinations must expose the toolbar up affordance", navButton)
                navButton!!.performClick()
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                val host = (activity as MainActivity).supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
                assertEquals(callerDestination, host.navController.currentDestination?.id)
                assertFalse(
                    "toolbar up from the pushed media list must return to the caller, not finish the task",
                    activity.isFinishing,
                )
                activity.setIntent(Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java))
                activity.finish()
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        }
    }

    @Test
    fun systemBackClosesDrawerBeforeLeavingRoot() {
        launchEntryPoint("MainActivity").use { scenario ->
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            var rootDestination: Int? = null
            scenario.onActivity { activity ->
                val main = activity as MainActivity
                val host = main.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
                rootDestination = host.navController.currentDestination?.id
                main.findViewById<DrawerLayout>(R.id.drawer_layout).openDrawer(GravityCompat.START, false)
                main.onBackPressedDispatcher.onBackPressed()
            }
            compose.waitUntil(timeoutMillis = 5_000L) {
                var drawerClosed = false
                scenario.onActivity { activity ->
                    drawerClosed = !activity.findViewById<DrawerLayout>(R.id.drawer_layout)
                        .isDrawerOpen(GravityCompat.START)
                }
                drawerClosed
            }
            scenario.onActivity { activity ->
                val main = activity as MainActivity
                val host = main.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
                assertFalse("Back must dismiss the drawer", main.findViewById<DrawerLayout>(R.id.drawer_layout).isDrawerOpen(GravityCompat.START))
                assertEquals(rootDestination, host.navController.currentDestination?.id)
                assertFalse("closing the drawer must not finish the activity", main.isFinishing)
            }
        }
    }

    /**
     * System-back coverage for the same pushed-media-list contract. Kept
     * separate from the toolbar test: platform Back enters the dispatcher,
     * and both affordances must keep caller-back semantics.
     */
    @Test
    fun pushedMediaList_systemBackReturnsToPreviousDestinationWithoutFinishingTask() {
        launchEntryPoint("MediaListFragment").use { scenario ->
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            var callerDestination: Int? = null
            scenario.onActivity { activity ->
                val host = (activity as MainActivity).supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
                assertEquals(R.id.mediaListFragment, host.navController.currentDestination?.id)
                callerDestination = host.navController.previousBackStackEntry?.destination?.id
                assertFalse("pushed media list must have a caller beneath it", callerDestination == null)
                activity.onBackPressedDispatcher.onBackPressed()
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                val host = (activity as MainActivity).supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
                assertEquals(callerDestination, host.navController.currentDestination?.id)
                assertFalse(
                    "pushed media list back must return to the caller, not finish the task",
                    activity.isFinishing,
                )
                activity.setIntent(Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java))
                activity.finish()
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        }
    }

    @Test
    fun accountToolbarBackPreservesDirtyDraftUntilExplicitDiscardAfterRecreation() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val koin = GlobalContext.get()
        val originalRepository = koin.get<UserRepository>()
        val user = User().apply {
            id = 7L
            name = "account-toolbar-test"
            about = "Original account bio"
            options = UserOptions(
                titleLanguage = "ROMAJI",
                isDisplayAdultContent = false,
                isAiringNotifications = true,
                profileColor = "green",
            )
            mediaListOptions = MediaListOptions(scoreFormat = "POINT_10", rowOrder = "CUSTOM")
        }
        val repository = mockk<UserRepository>(relaxed = true)
        every { repository.cachedCurrentUser } returns user
        coEvery { repository.getCurrentUser(any()) } returns Result.success(user)
        koin.declare(repository)
        try {
            val intent = Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_ROUTE, MainActivity.ROUTE_SETTINGS)
                .putExtra(SettingsCategoryRegistry.ARG_CATEGORY_ID, "anilist")
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                compose.waitForIdle()
                var callerDestination: Int? = null
                scenario.onActivity {
                    val host = it.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
                    assertEquals(R.id.accountSettingsFragment, host.navController.currentDestination?.id)
                    callerDestination = host.navController.previousBackStackEntry?.destination?.id
                    assertNotNull(callerDestination)
                }
                val values = context.resources.getStringArray(R.array.account_profile_color_values)
                val labels = context.resources.getStringArray(R.array.account_profile_color_titles)
                val blue = labels[values.indexOf("blue")]
                compose.onNodeWithText(context.getString(R.string.account_title_profile_color)).performClick()
                compose.onNodeWithText(blue).performClick()
                scenario.onActivity { toolbarNavButton(it)!!.performClick() }
                compose.onNodeWithText(context.getString(R.string.account_dialog_discard_title)).assertIsDisplayed()
                scenario.recreate()
                compose.waitForIdle()
                compose.onNodeWithText(context.getString(R.string.account_dialog_discard_title)).assertIsDisplayed()
                compose.onNodeWithText(context.getString(R.string.account_action_keep_editing)).performClick()
                compose.onNodeWithText(blue).assertIsDisplayed()

                scenario.recreate()
                compose.waitForIdle()
                compose.onNodeWithText(context.getString(R.string.account_dialog_discard_title)).assertDoesNotExist()
                compose.onNodeWithText(blue).assertIsDisplayed()
                scenario.onActivity { toolbarNavButton(it)!!.performClick() }
                compose.onNodeWithText(context.getString(R.string.account_dialog_discard_title)).assertIsDisplayed()
                compose.onNodeWithText(context.getString(R.string.account_action_discard)).performClick()
                compose.waitForIdle()
                scenario.onActivity {
                    val host = it.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
                    assertEquals(callerDestination, host.navController.currentDestination?.id)
                    assertFalse(it.isFinishing)
                }
            }
        } finally {
            koin.declare(originalRepository)
        }
    }
}
