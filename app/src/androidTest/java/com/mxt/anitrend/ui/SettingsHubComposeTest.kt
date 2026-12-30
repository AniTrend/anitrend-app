@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.ui

import android.content.Context
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.firebase.FirebaseApp
import com.mxt.anitrend.R
import com.mxt.anitrend.navigation.extension.screenParam
import com.mxt.anitrend.navigation.model.SettingsCategoryScreenParam
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.view.activity.index.MainActivity
import com.mxt.anitrend.view.fragment.settings.SettingsCategoryRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsHubComposeTest {

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun guestHubShowsRealCategoriesAndRoutesAppearance() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        TestSessionUtil.setAuthenticated(context, authenticated = false)
        val settings = Settings(context)
        settings.theme = KeyUtil.THEME_LIGHT
        val adultContentAllowed = context.resources.getBoolean(R.bool.display_adult_content_pref)
        val categories = SettingsCategoryRegistry.categories(
            isFirebaseVisible = FirebaseApp.getApps(context).isNotEmpty(),
            isAuthenticated = false,
            isAdultContentAllowed = adultContentAllowed,
        )

        runAndroidComposeUiTest<MainActivity> {
            val mainActivity = requireNotNull(activity)
            val navHost =
                mainActivity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
            val navController = navHost.navController

            runOnUiThread { navController.navigate(R.id.action_global_settingsHubFragment) }
            waitForIdle()

            onAllNodesWithTag("settings-category-card").assertCountEquals(categories.size)
            val appearanceTitle = mainActivity.getString(R.string.pref_header_appearance)
            val appearanceSummary = mainActivity.getString(R.string.pref_header_appearance_summary)
            val appearanceCard = onNodeWithContentDescription(appearanceTitle)
            appearanceCard
                .assertIsDisplayed()
                .assertHasClickAction()
            onNodeWithText(appearanceSummary, useUnmergedTree = true).assertIsDisplayed()
            appearanceCard.performClick()
            waitForIdle()
            assertEquals(R.id.appearanceSettingsFragment, navController.currentDestination?.id)
        }
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun generalCardNavigatesWithTypedCategoryIdentity() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        TestSessionUtil.setAuthenticated(context, authenticated = false)
        Settings(context).theme = KeyUtil.THEME_LIGHT

        runAndroidComposeUiTest<MainActivity> {
            val mainActivity = requireNotNull(activity)
            val navHost =
                mainActivity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
            val navController = navHost.navController
            runOnUiThread { navController.navigate(R.id.action_global_settingsHubFragment) }
            waitForIdle()

            val generalTitle = mainActivity.getString(R.string.pref_header_general)
            onNodeWithContentDescription(generalTitle)
                .assertIsDisplayed()
                .assertHasClickAction()
                .performClick()
            waitForIdle()
            assertEquals(R.id.settingsCategoryFragment, navController.currentDestination?.id)
            assertEquals(
                SettingsCategoryRegistry.GENERAL,
                navController.currentBackStackEntry?.arguments
                    ?.screenParam<SettingsCategoryScreenParam>()
                    ?.categoryId,
            )
        }
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun guestAniListDestinationOnlyShowsDeviceLocalAdultControl() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        TestSessionUtil.setAuthenticated(context, authenticated = false)
        Settings(context).theme = KeyUtil.THEME_LIGHT
        if (!context.resources.getBoolean(R.bool.display_adult_content_pref)) return

        runAndroidComposeUiTest<MainActivity> {
            val mainActivity = requireNotNull(activity)
            val navHost =
                mainActivity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
            val navController = navHost.navController

            runOnUiThread { navController.navigate(R.id.action_global_settingsHubFragment) }
            waitForIdle()

            val aniListTitle = mainActivity.getString(R.string.label_onboarding_anilist)
            onNodeWithContentDescription(aniListTitle)
                .assertIsDisplayed()
                .performClick()
            waitForIdle()
            assertEquals(R.id.accountSettingsFragment, navController.currentDestination?.id)
            onNodeWithText(mainActivity.getString(R.string.pref_title_display_adult_content)).assertIsDisplayed()
            onNodeWithText(mainActivity.getString(R.string.account_guest_settings_summary)).assertIsDisplayed()
            onNodeWithText(mainActivity.getString(R.string.pref_summary_display_adult_content)).assertIsDisplayed()
            onNodeWithText(mainActivity.getString(R.string.account_summary_display_adult_content))
                .assertDoesNotExist()
            onNodeWithText(mainActivity.getString(R.string.account_title_about)).assertDoesNotExist()
        }
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun aboutCategoryRoutesToTheCompleteAboutScreen() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        TestSessionUtil.setAuthenticated(context, authenticated = false)
        Settings(context).theme = KeyUtil.THEME_LIGHT
        val updateChannelVisible = context.resources.getBoolean(R.bool.display_update_channel_pref)

        runAndroidComposeUiTest<MainActivity> {
            val mainActivity = requireNotNull(activity)
            val navHost =
                mainActivity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
            val navController = navHost.navController
            runOnUiThread { navController.navigate(R.id.action_global_settingsHubFragment) }
            waitForIdle()

            val aboutTitle = mainActivity.getString(R.string.menu_title_about)
            onNodeWithContentDescription(aboutTitle)
                .assertIsDisplayed()
                .performClick()
            waitForIdle()
            assertEquals(R.id.aboutFragment, navController.currentDestination?.id)
            onNodeWithText(mainActivity.getString(R.string.action_support)).performScrollTo().assertIsDisplayed()
            onNodeWithText(mainActivity.getString(R.string.title_activity_logging)).performScrollTo().assertIsDisplayed()
            onNodeWithText(mainActivity.getString(R.string.text_what_is_new)).performScrollTo().assertIsDisplayed()
            if (updateChannelVisible) {
                onNodeWithContentDescription(mainActivity.getString(R.string.drawer_title_update)).performScrollTo().assertIsDisplayed()
            } else {
                onNodeWithContentDescription(mainActivity.getString(R.string.drawer_title_update)).assertDoesNotExist()
            }
        }
    }
}
