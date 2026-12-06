package com.mxt.anitrend.view.activity.index

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.startup.StartupScreen
import com.mxt.anitrend.view.activity.CommonActivity
import com.mxt.anitrend.view.activity.base.WelcomeActivity
import com.mxt.anitrend.viewmodel.StartupViewModel
import org.koin.androidx.viewmodel.ext.android.viewModel

/** Base splash host; the startup owner performs startup once per ViewModel owner. */
class SplashActivity : CommonActivity() {
    private val startupViewModel: StartupViewModel by viewModel()
    private var routeStarted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        routeStarted = savedInstanceState?.getBoolean(KEY_ROUTE_STARTED) ?: false
        startupViewModel.start()
        setContent {
            val state by startupViewModel.state.collectAsStateWithLifecycle()
            val theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme
            LaunchedEffect(state) {
                if (state == StartupViewModel.UiState.Ready) {
                    if (routeStarted) {
                        finish()
                    } else if (startupViewModel.consumeNavigation()) {
                        routeStarted = true
                        routeAfterStartup()
                    }
                }
            }
            AniTrendTheme(theme = theme) {
                StartupScreen(
                    theme = theme,
                    migrationFailed = state == StartupViewModel.UiState.MigrationFailed,
                    onFailureAcknowledged = ::finish,
                )
            }
        }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(KEY_ROUTE_STARTED, routeStarted)
        super.onSaveInstanceState(outState)
    }

    private fun routeAfterStartup() {
        val freshInstall = settings.isFreshInstall
        val target = if (freshInstall) WelcomeActivity::class.java else MainActivity::class.java
        val launch = PendingLaunchIntent.fromIntent(intent)
        val nextIntent = if (freshInstall) {
            launch.toEnvelopeIntent(this, target)
        } else {
            launch.toExplicitIntent(this, target)
        }
        startActivity(nextIntent)
        finish()
    }

    private companion object {
        const val KEY_ROUTE_STARTED = "splash.route_started"
    }
}
