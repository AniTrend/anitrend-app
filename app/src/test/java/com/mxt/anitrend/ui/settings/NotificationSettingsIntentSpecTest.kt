package com.mxt.anitrend.ui.settings

import android.os.Build
import android.provider.Settings as SystemSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationSettingsIntentSpecTest {

    @Test
    fun `API 26 and newer opens the app notification settings screen`() {
        val packageName = "com.example.app"

        assertEquals(
            NotificationSettingsIntentSpec(
                action = SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS,
                packageName = packageName,
                packageExtra = SystemSettings.EXTRA_APP_PACKAGE,
                packageUri = null,
            ),
            notificationSettingsIntentSpec(packageName, Build.VERSION_CODES.O),
        )
    }

    @Test
    fun `pre API 26 falls back to the supported app details screen`() {
        val packageName = "com.example.app"

        assertEquals(
            NotificationSettingsIntentSpec(
                action = SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
                packageName = packageName,
                packageExtra = null,
                packageUri = "package:$packageName",
            ),
            notificationSettingsIntentSpec(packageName, Build.VERSION_CODES.N),
        )
    }
}
