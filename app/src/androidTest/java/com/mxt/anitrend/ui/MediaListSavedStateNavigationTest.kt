@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.ui

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.mxt.anitrend.R
import com.mxt.anitrend.navigation.extension.navigateToMediaList
import com.mxt.anitrend.navigation.extension.navigateToProfile
import com.mxt.anitrend.navigation.extension.navigateToSettings
import com.mxt.anitrend.navigation.extension.navigateToSettingsCategory
import com.mxt.anitrend.navigation.model.UserScreenParam
import com.mxt.anitrend.ui.format.EnumLabels
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.view.SINGLE_CHOICE_FILTER_CHIPS_TAG
import com.mxt.anitrend.view.activity.index.MainActivity
import com.mxt.anitrend.view.fragment.detail.ProfileFragment
import com.mxt.anitrend.view.fragment.list.MediaListFragment
import com.mxt.anitrend.view.fragment.list.MediaListOrigin
import com.mxt.anitrend.view.fragment.settings.SettingsCategoryRegistry
import org.hamcrest.CoreMatchers.equalTo
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ErrorCollector
import org.junit.runner.RunWith

/**
 * Drawer roots save complete stacks above the permanent navigation anchor.
 * Fresh media-list routes must never restore an earlier owner's or media type's
 * arguments from that saved state.
 *
 * The assertions deliberately expect the correct contract (the selected drawer
 * media type must win). The NFR-007 remediation makes the ROOT media-list
 * path use media-list-specific options with `restoreState(false)`, so the
 * restored stale entry is never applied and the fresh media type arguments
 * always win. These tests prove destination, ROOT origin, and selected media
 * type survive the restore-time switch in both directions.
 *
 * Public pushes must also reject a saved drawer entry: explicit owner, type and
 * PUSHED origin survive recreation, and Back returns to the immediate Profile.
 *
 * Independent Discover Appearance stacks retain their own roots and selected
 * season through viewer-list recreation, Back and explicit Anime reselection.
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class MediaListSavedStateNavigationTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    @get:Rule
    val routeFailures = ErrorCollector()

    @Before
    fun setUp() {
        TestSessionUtil.setAuthenticated(
            ApplicationProvider.getApplicationContext(),
            authenticated = true,
        )
    }

    private fun launchAuthenticatedMain(): ActivityScenario<MainActivity> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java))
    }

    /**
     * Opens the production DrawerLayout and selects a visible drawer label
     * through Compose semantics, as a user does.
     */
    private fun selectDrawerItem(scenario: ActivityScenario<MainActivity>, itemId: Int) {
        val labelId = when (itemId) {
            R.id.nav_home_feed -> R.string.drawer_title_home
            R.id.nav_anime -> R.string.drawer_title_anime
            R.id.nav_manga -> R.string.drawer_title_manga
            R.id.nav_myanime -> R.string.drawer_title_myanime
            R.id.nav_mymanga -> R.string.drawer_title_mymanga
            else -> error("Unsupported drawer item id: $itemId")
        }
        var label = ""
        scenario.onActivity { activity ->
            activity.findViewById<DrawerLayout>(R.id.drawer_layout)
                .openDrawer(GravityCompat.START, false)
            label = activity.getString(labelId)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(label).assertIsDisplayed().performClick()
        composeRule.waitUntil(5_000L) {
            var isDrawerOpen = true
            scenario.onActivity { activity ->
                isDrawerOpen = activity.findViewById<DrawerLayout>(R.id.drawer_layout)
                    .isDrawerOpen(GravityCompat.START)
            }
            !isDrawerOpen
        }
    }

    private fun navController(activity: MainActivity): NavController {
        val host = activity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
        return host.navController
    }

    private fun assertMediaListEntry(
        controller: NavController,
        expectedMediaType: String,
        step: String,
    ) {
        assertEquals(
            "$step: current destination must be the media list",
            R.id.mediaListFragment,
            controller.currentDestination?.id,
        )
        assertEquals(
            "$step: media list origin must stay ROOT for the drawer producer",
            MediaListOrigin.ROOT.name,
            controller.currentBackStackEntry?.arguments?.getString(MediaListFragment.ARG_MEDIA_LIST_ORIGIN),
        )
        assertEquals(
            "$step: NFR-007 restored media list entry must carry the selected drawer media type",
            expectedMediaType,
            controller.currentBackStackEntry?.arguments?.getString(KeyUtil.arg_mediaType),
        )
    }

    @Suppress("DEPRECATION")
    @Test
    fun myAnimeThenRootSwitchThenMyMangaRestoresSelectedMediaType() {
        launchAuthenticatedMain().use { scenario ->
            selectDrawerItem(scenario, R.id.nav_myanime)
            scenario.onActivity { activity ->
                assertMediaListEntry(navController(activity), KeyUtil.ANIME, "after My Anime")
            }

            selectDrawerItem(scenario, R.id.nav_home_feed)
            scenario.onActivity { activity ->
                assertEquals(
                    "after Feed, the current destination must be the feed root",
                    R.id.feedFragment,
                    navController(activity).currentDestination?.id,
                )
            }

            selectDrawerItem(scenario, R.id.nav_mymanga)
            scenario.onActivity { activity ->
                assertMediaListEntry(navController(activity), KeyUtil.MANGA, "after My Manga via restore")
            }
        }
    }

    @Suppress("DEPRECATION")
    @Test
    fun myMangaThenRootSwitchThenMyAnimeRestoresSelectedMediaType() {
        launchAuthenticatedMain().use { scenario ->
            selectDrawerItem(scenario, R.id.nav_mymanga)
            scenario.onActivity { activity ->
                assertMediaListEntry(navController(activity), KeyUtil.MANGA, "after My Manga")
            }

            selectDrawerItem(scenario, R.id.nav_home_feed)
            scenario.onActivity { activity ->
                assertEquals(
                    "after Feed, the current destination must be the feed root",
                    R.id.feedFragment,
                    navController(activity).currentDestination?.id,
                )
            }

            selectDrawerItem(scenario, R.id.nav_myanime)
            scenario.onActivity { activity ->
                assertMediaListEntry(navController(activity), KeyUtil.ANIME, "after My Anime via restore")
            }
        }
    }

    @Test
    fun publicMangaAfterSavedDrawerRootsKeepsOwnerAndProfileCallerAcrossRecreation() {
        fun assertPushedList(controller: NavController) {
            assertEquals(R.id.mediaListFragment, controller.currentDestination?.id)
            val arguments = requireNotNull(controller.currentBackStackEntry?.arguments)
            assertEquals("the requested public owner must replace saved viewer arguments", 9_900_033L, arguments.getLong(KeyUtil.arg_id))
            assertEquals("the requested manga type must replace saved anime arguments", KeyUtil.MANGA, arguments.getString(KeyUtil.arg_mediaType))
            assertEquals(MediaListOrigin.PUSHED.name, arguments.getString(MediaListFragment.ARG_MEDIA_LIST_ORIGIN))
            assertEquals(R.id.profileFragment, controller.previousBackStackEntry?.destination?.id)
            assertEquals(9_900_033L, ProfileFragment.fromBundle(controller.previousBackStackEntry?.arguments)?.userId)
        }

        launchAuthenticatedMain().use { scenario ->
            selectDrawerItem(scenario, R.id.nav_myanime)
            selectDrawerItem(scenario, R.id.nav_mymanga)
            scenario.onActivity { activity ->
                navController(activity).navigateToProfile(UserScreenParam(9_900_033L, "Public owner"))
            }
            composeRule.waitForIdle()
            scenario.onActivity { activity ->
                val controller = navController(activity)
                assertEquals(R.id.profileFragment, controller.currentDestination?.id)
                controller.navigateToMediaList(UserScreenParam(9_900_033L, "Public owner"), KeyUtil.MANGA)
            }
            composeRule.waitForIdle()
            scenario.onActivity { activity -> assertPushedList(navController(activity)) }

            scenario.recreate()
            composeRule.waitForIdle()
            scenario.onActivity { activity -> assertPushedList(navController(activity)) }

            pressBack()
            composeRule.waitForIdle()
            scenario.onActivity { activity ->
                val controller = navController(activity)
                assertEquals("Back must return to the immediate public profile", R.id.profileFragment, controller.currentDestination?.id)
                assertEquals(9_900_033L, ProfileFragment.fromBundle(controller.currentBackStackEntry?.arguments)?.userId)
            }
        }
    }

    @Test
    fun savedDiscoverAppearanceKeepsItsRootAfterMediaListRecreationAndAnimeReselection() {
        launchAuthenticatedMain().use { scenario ->
            val winterLabel = ApplicationProvider.getApplicationContext<Context>()
                .getString(requireNotNull(EnumLabels.mediaSeason(KeyUtil.WINTER)))
            selectDrawerItem(scenario, R.id.nav_anime)
            composeRule.onNodeWithTag(SINGLE_CHOICE_FILTER_CHIPS_TAG)
                .performScrollToNode(hasText(winterLabel, ignoreCase = true))
            composeRule.onNode(
                hasText(winterLabel, ignoreCase = true) and
                    hasAnyAncestor(hasTestTag(SINGLE_CHOICE_FILTER_CHIPS_TAG)),
            ).performClick().assertIsSelected()
            selectDrawerItem(scenario, R.id.nav_manga)
            scenario.onActivity { activity ->
                navController(activity).navigateToSettings()
                navController(activity).navigateToSettingsCategory(SettingsCategoryRegistry.APPEARANCE)
            }
            composeRule.waitForIdle()

            selectDrawerItem(scenario, R.id.nav_anime)
            scenario.onActivity { activity ->
                navController(activity).navigateToSettings()
                navController(activity).navigateToSettingsCategory(SettingsCategoryRegistry.APPEARANCE)
            }
            composeRule.waitForIdle()
            selectDrawerItem(scenario, R.id.nav_manga)
            selectDrawerItem(scenario, R.id.nav_myanime)
            scenario.onActivity { activity ->
                navController(activity).navigateToSettings()
                navController(activity).navigateToSettingsCategory(SettingsCategoryRegistry.APPEARANCE)
            }
            composeRule.waitForIdle()
            pressBack()
            composeRule.waitForIdle()
            pressBack()
            composeRule.waitForIdle()
            scenario.onActivity { activity ->
                assertMediaListEntry(navController(activity), KeyUtil.ANIME, "after list-owned Appearance")
            }

            scenario.recreate()
            composeRule.waitForIdle()
            selectDrawerItem(scenario, R.id.nav_anime)
            var restoredAppearance = false
            scenario.onActivity { activity ->
                val destination = navController(activity).currentDestination?.id
                routeFailures.checkThat(
                    "Discover Anime must restore its own saved Appearance, not the viewer list",
                    destination,
                    equalTo(R.id.appearanceSettingsFragment),
                )
                restoredAppearance = destination == R.id.appearanceSettingsFragment
            }
            if (restoredAppearance) {
                pressBack()
                composeRule.waitForIdle()
                pressBack()
                composeRule.waitForIdle()
            }
            selectDrawerItem(scenario, R.id.nav_anime)
            scenario.onActivity { activity ->
                routeFailures.checkThat(
                    "Back and explicit Discover Anime reselection must never leave Users Anime List visible",
                    navController(activity).currentDestination?.id,
                    equalTo(R.id.animeFragment),
                )
            }
            routeFailures.checkSucceeds {
                composeRule.onNode(
                    hasText(winterLabel, ignoreCase = true) and
                        hasAnyAncestor(hasTestTag(SINGLE_CHOICE_FILTER_CHIPS_TAG)),
                ).assertIsSelected()
                Unit
            }
        }
    }
}
