package com.mxt.anitrend.view.fragment.settings

import android.content.Context
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.fragment.app.FragmentActivity
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.mxt.anitrend.R
import com.mxt.anitrend.presenter.base.BasePresenter
import com.mxt.anitrend.util.JobSchedulerUtil
import com.mxt.anitrend.util.Settings
import timber.log.Timber

/** Applies existing settings side effects at the point their rows are changed. */
class SettingsPreferenceChangeHandler(
    private val settings: Settings,
    private val scheduler: JobSchedulerUtil,
    private val presenter: BasePresenter,
) {

    fun handle(
        fragmentActivity: FragmentActivity,
        key: String?,
    ) {
        when (key) {
            fragmentActivity.getString(R.string.pref_key_crash_reports),
            fragmentActivity.getString(R.string.pref_key_usage_analytics),
            -> applyFirebaseCollectionPreferences(fragmentActivity, settings)

            fragmentActivity.getString(R.string.pref_key_selected_language) -> {
                val locales = LocaleListCompat.forLanguageTags(settings.userLanguage)
                AppCompatDelegate.setApplicationLocales(locales)
            }

            fragmentActivity.getString(R.string.pref_key_startup_page) -> {
                if (!settings.isAuthenticated) {
                    Toast.makeText(fragmentActivity, R.string.info_login_req, Toast.LENGTH_SHORT).show()
                }
            }

            fragmentActivity.getString(R.string.pref_key_sync_frequency) -> {
                scheduler.cancelNotificationJob(fragmentActivity.applicationContext)
                scheduler.cancelTagJob(fragmentActivity.applicationContext)
                scheduler.cancelGenreJob(fragmentActivity.applicationContext)
                scheduler.scheduleNotificationJob(fragmentActivity.applicationContext)
                scheduler.scheduleGenreJob(fragmentActivity.applicationContext)
                scheduler.scheduleTagJob(fragmentActivity.applicationContext)
            }

            fragmentActivity.getString(R.string.pref_key_new_message_notifications) -> {
                if (settings.isNotificationEnabled) {
                    scheduler.scheduleNotificationJob(fragmentActivity.applicationContext)
                } else {
                    scheduler.cancelNotificationJob(fragmentActivity.applicationContext)
                }
            }

            fragmentActivity.getString(R.string.pref_key_update_channel) -> {
                presenter.database.remoteVersion = null
            }

            fragmentActivity.getString(R.string.pref_key_clear_notification_on_dismiss) -> Unit

            else -> Timber.i("$key not registered in this settings side-effect handler")
        }
    }
}

internal fun applyFirebaseCollectionPreferences(context: Context, settings: Settings) {
    if (FirebaseApp.getApps(context).isEmpty()) return

    FirebaseAnalytics.getInstance(context)
        .setAnalyticsCollectionEnabled(settings.isUsageAnalyticsEnabled)
    FirebaseCrashlytics.getInstance()
        .setCrashlyticsCollectionEnabled(settings.isCrashReportsEnabled)
}
