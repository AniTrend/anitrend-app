package com.mxt.anitrend.view.activity.base

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.firebase.FirebaseApp
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.onboarding.OnboardingScreen
import com.mxt.anitrend.view.activity.CommonActivity
import com.mxt.anitrend.view.activity.index.LoginActivity
import com.mxt.anitrend.view.activity.index.MainActivity
import com.mxt.anitrend.view.activity.index.PendingLaunchIntent
import com.mxt.anitrend.view.fragment.settings.SettingsCategoryRegistry
import org.koin.androidx.viewmodel.ext.android.viewModel

/** First-run presentation. Completion is committed only by an explicit successful choice. */
class WelcomeActivity : CommonActivity() {
    private val onboardingViewModel by viewModel<OnboardingViewModel>()
    private var pendingLaunch: PendingLaunchIntent? = null
    private var mainLaunchStarted = false
    private val connection = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        onboardingViewModel.onConnectionResult(result.resultCode == RESULT_OK)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mainLaunchStarted = savedInstanceState?.getBoolean(KEY_MAIN_LAUNCH_STARTED) ?: false
        pendingLaunch = savedInstanceState?.getBundle(KEY_PENDING_LAUNCH)?.let(PendingLaunchIntent::fromBundle)
            ?: PendingLaunchIntent.fromIntent(intent)
        if (shouldBypassOnboarding(settings.isFreshInstall, onboardingViewModel.state.value.completed)) {
            if (!mainLaunchStarted) {
                mainLaunchStarted = true
                startActivity(requireNotNull(pendingLaunch).toExplicitIntent(this, MainActivity::class.java))
            }
            finish()
            return
        }
        setContent {
            val state by onboardingViewModel.state.collectAsStateWithLifecycle()
            LaunchedEffect(state.completed) {
                if (mainLaunchStarted) {
                    finish()
                } else if (onboardingViewModel.consumeNavigation()) {
                    mainLaunchStarted = true
                    val mainIntent = requireNotNull(pendingLaunch).toExplicitIntent(this@WelcomeActivity, MainActivity::class.java)
                    startActivity(mainIntent)
                    finish()
                }
            }
            val theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme
            AniTrendTheme(theme = theme) {
                OnboardingScreen(
                    currentPage = state.page,
                    authenticated = state.authenticated,
                    connecting = state.connecting,
                    onPageChanged = onboardingViewModel::onPageChanged,
                    onConnect = {
                        if (onboardingViewModel.beginConnection()) {
                            connection.launch(Intent(this@WelcomeActivity, LoginActivity::class.java))
                        }
                    },
                    onGuest = onboardingViewModel::continueAsGuest,
                    onContinue = onboardingViewModel::continueAuthenticated,
                    onPrivacy = if (FirebaseApp.getApps(applicationContext).isNotEmpty()) ::openPrivacySettings else null,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        onboardingViewModel.onResume()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        pendingLaunch?.let { outState.putBundle(KEY_PENDING_LAUNCH, it.toBundle()) }
        outState.putBoolean(KEY_MAIN_LAUNCH_STARTED, mainLaunchStarted)
        super.onSaveInstanceState(outState)
    }

    private fun openPrivacySettings() {
        startActivity(
            Intent(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_ROUTE, MainActivity.ROUTE_SETTINGS)
                .putExtra(SettingsCategoryRegistry.ARG_CATEGORY_ID, SettingsCategoryRegistry.PRIVACY),
        )
    }

    companion object {
        private const val KEY_PENDING_LAUNCH = "welcome.pending_launch"
        private const val KEY_MAIN_LAUNCH_STARTED = "welcome.main_launch_started"

        internal fun shouldBypassOnboarding(isFreshInstall: Boolean, onboardingCompleted: Boolean): Boolean = !isFreshInstall && !onboardingCompleted
    }
}
