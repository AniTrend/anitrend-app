@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.ui

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.settings.SettingsPreferenceCategoryScreen
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.view.fragment.settings.SettingsCategoryRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotificationPermissionSettingsComposeTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun deniedPermissionOffersRuntimeEnableAndSystemSettingsActions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val section = requireNotNull(
            SettingsCategoryRegistry.sectionFor(
                categoryId = SettingsCategoryRegistry.NOTIFICATIONS,
                isFirebaseVisible = false,
                isUpdateChannelVisible = false,
            ),
        )
        var permissionRequested = false
        var settingsOpened = false

        composeTestRule.setContent {
            AniTrendTheme(theme = KeyUtil.THEME_LIGHT) {
                SettingsPreferenceCategoryScreen(
                    section = section,
                    iconRes = R.drawable.ic_notifications_active_grey_600_24dp,
                    choiceValues = emptyMap(),
                    toggleValues = emptyMap(),
                    notificationPermissionGranted = false,
                    canRequestNotificationPermission = true,
                    onRequestNotificationPermission = { permissionRequested = true },
                    onOpenNotificationSettings = { settingsOpened = true },
                    onChoiceSelected = { _, _ -> },
                    onToggleChanged = { _, _ -> },
                )
            }
        }

        composeTestRule.onNodeWithText(context.getString(R.string.settings_notifications_device_permission))
            .assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(R.string.settings_notifications_action_enable))
            .assertIsDisplayed()
            .performClick()
        composeTestRule.runOnIdle { assertTrue(permissionRequested) }
        composeTestRule.onNodeWithText(context.getString(R.string.settings_notifications_action_settings))
            .assertIsDisplayed()
            .performClick()
        composeTestRule.runOnIdle { assertTrue(settingsOpened) }
    }
}
