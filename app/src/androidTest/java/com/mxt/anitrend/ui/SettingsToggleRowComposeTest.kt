@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.ui

import android.content.Context
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn

import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.core.content.edit
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.R
import com.mxt.anitrend.navigation.extension.asBundle
import com.mxt.anitrend.navigation.model.SettingsCategoryScreenParam
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.view.activity.index.MainActivity
import com.mxt.anitrend.view.fragment.settings.SettingsCategoryRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsToggleRowComposeTest {

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun notificationPreferencesExposeOsStateAndPersistRealUserChoices() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        TestSessionUtil.setAuthenticated(context, authenticated = false)
        val settings = Settings(context)
        settings.theme = KeyUtil.THEME_LIGHT
        val messageKey = context.getString(R.string.pref_key_new_message_notifications)
        val clearOnDismissKey = context.getString(R.string.pref_key_clear_notification_on_dismiss)
        settings.edit {
            putBoolean(messageKey, true)
            putBoolean(clearOnDismissKey, false)
        }

        runAndroidComposeUiTest<MainActivity> {
            val mainActivity = requireNotNull(activity)
            val navHost =
                mainActivity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
            runOnUiThread {
                navHost.navController.navigate(
                    R.id.settingsCategoryFragment,
                    SettingsCategoryScreenParam(categoryId = SettingsCategoryRegistry.NOTIFICATIONS).asBundle(),
                )
            }
            waitForIdle()

            onAllNodesWithTag("settings-toggle-row").assertCountEquals(2)
            onNodeWithText(mainActivity.getString(R.string.settings_notifications_device_permission))
                .assertIsDisplayed()
            onNodeWithText(mainActivity.getString(R.string.settings_notifications_action_settings))
                .assertIsDisplayed()
                .assertHasClickAction()
            onNodeWithText("Coming soon").assertDoesNotExist()

            val messageTitle = mainActivity.getString(R.string.pref_title_new_message_notifications)
            val messageOnDescription =
                mainActivity.getString(
                    R.string.settings_toggle_content_description,
                    messageTitle,
                    mainActivity.getString(R.string.accessibility_switch_on),
                )
            onNodeWithContentDescription(messageOnDescription)
                .assertIsDisplayed()
                .assertIsOn()
                .assertHasClickAction()
                .performClick()

            waitForIdle()
            assertFalse(settings.getBoolean(messageKey, true))
            val messageOffDescription =
                mainActivity.getString(
                    R.string.settings_toggle_content_description,
                    messageTitle,
                    mainActivity.getString(R.string.accessibility_switch_off),
                )
            onNodeWithContentDescription(messageOffDescription).assertIsOff()

            val clearTitle = mainActivity.getString(R.string.pref_title_clear_notification_on_dismiss)
            val clearOffDescription =
                mainActivity.getString(
                    R.string.settings_toggle_content_description,
                    clearTitle,
                    mainActivity.getString(R.string.accessibility_switch_off),
                )
            onNodeWithContentDescription(clearOffDescription)
                .assertIsDisplayed()
                .assertIsOff()
                .performClick()

            waitForIdle()
            assertTrue(settings.getBoolean(clearOnDismissKey, false))
        }
    }
}
