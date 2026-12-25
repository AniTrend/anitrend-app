package com.mxt.anitrend.view.fragment.settings

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.mxt.anitrend.util.Settings
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

class SettingsPreferenceChangeHandlerTest {

    @Test
    fun `privacy preferences update initialized Firebase collection settings`() {
        val context = mock(Context::class.java)
        val settings = mock(Settings::class.java)
        val firebaseApp = mock(FirebaseApp::class.java)
        val analytics = mock(FirebaseAnalytics::class.java)
        val crashlytics = mock(FirebaseCrashlytics::class.java)
        `when`(settings.isUsageAnalyticsEnabled).thenReturn(true)
        `when`(settings.isCrashReportsEnabled).thenReturn(false)

        mockStatic(FirebaseApp::class.java).use { firebaseAppFactory ->
            mockStatic(FirebaseAnalytics::class.java).use { analyticsFactory ->
                mockStatic(FirebaseCrashlytics::class.java).use { crashlyticsFactory ->
                    firebaseAppFactory.`when`<List<FirebaseApp>> { FirebaseApp.getApps(context) }
                        .thenReturn(listOf(firebaseApp))
                    analyticsFactory.`when`<FirebaseAnalytics> { FirebaseAnalytics.getInstance(context) }
                        .thenReturn(analytics)
                    crashlyticsFactory.`when`<FirebaseCrashlytics> { FirebaseCrashlytics.getInstance() }
                        .thenReturn(crashlytics)

                    applyFirebaseCollectionPreferences(context, settings)

                    verify(analytics).setAnalyticsCollectionEnabled(true)
                    verify(crashlytics).setCrashlyticsCollectionEnabled(false)
                }
            }
        }
    }
}
