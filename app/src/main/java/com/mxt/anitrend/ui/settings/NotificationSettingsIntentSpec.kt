package com.mxt.anitrend.ui.settings

import android.os.Build
import android.provider.Settings as SystemSettings

internal data class NotificationSettingsIntentSpec(
    val action: String,
    val packageName: String,
    val packageExtra: String?,
    val packageUri: String?,
)

internal fun notificationSettingsIntentSpec(
    packageName: String,
    apiLevel: Int,
): NotificationSettingsIntentSpec = if (apiLevel >= Build.VERSION_CODES.O) {
    NotificationSettingsIntentSpec(
        action = SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS,
        packageName = packageName,
        packageExtra = SystemSettings.EXTRA_APP_PACKAGE,
        packageUri = null,
    )
} else {
    NotificationSettingsIntentSpec(
        action = SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
        packageName = packageName,
        packageExtra = null,
        packageUri = "package:$packageName",
    )
}
