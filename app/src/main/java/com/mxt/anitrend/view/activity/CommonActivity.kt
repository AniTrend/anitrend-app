package com.mxt.anitrend.view.activity

import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.mxt.anitrend.viewmodel.MainViewModel
import org.koin.androidx.viewmodel.ext.android.viewModel
import com.mxt.anitrend.ui.designsystem.AniTrendLayout
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import kotlinx.coroutines.launch
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.mxt.anitrend.R
import com.mxt.anitrend.extension.getCompatColorAttr
import com.mxt.anitrend.util.CompatUtil
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.Settings
import org.koin.android.ext.android.inject
import org.koin.android.scope.AndroidScopeComponent
import org.koin.androidx.fragment.android.setupKoinFragmentFactory
import org.koin.androidx.scope.activityScope
import org.koin.core.scope.Scope

@OptIn(ExperimentalLayoutApi::class)
abstract class CommonActivity :
    AppCompatActivity(),
    AndroidScopeComponent {

    override val scope: Scope by activityScope()
    protected val settings by inject<Settings>()

    private val preferenceModel: MainViewModel by viewModel()
    private var currentTheme: String? = null
    private var feedbackHostState: SnackbarHostState? = null

    protected fun enableEdgeToEdge() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val light = CompatUtil.isLightTheme(settings)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        currentTheme = settings.theme
        applyShellTheme()
        enableEdgeToEdge()
        setupKoinFragmentFactory()
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                preferenceModel.uiPreferences.collect { preferences ->
                    if (currentTheme != preferences.theme) {
                        currentTheme = preferences.theme
                        applyShellTheme()
                        enableEdgeToEdge()
                        window.setBackgroundDrawable(ColorDrawable(getCompatColorAttr(com.google.android.material.R.attr.colorSurface)))
                        onUiThemeChanged(preferences.theme)
                        invalidateOptionsMenu()
                    }
                }
            }
        }
    }

    private fun applyShellTheme() {
        setTheme(
            when (currentTheme) {
                KeyUtil.THEME_DARK -> R.style.AppThemeDark
                KeyUtil.THEME_BLACK -> R.style.AppThemeBlack
                else -> R.style.AppThemeLight
            },
        )
    }

    protected open fun onUiThemeChanged(theme: String) = Unit

    private fun installFeedbackHost(): SnackbarHostState {
        feedbackHostState?.let { return it }
        val hostState = SnackbarHostState()
        feedbackHostState = hostState
        val content = findViewById<FrameLayout>(android.R.id.content)
        val feedback = ComposeView(this).apply {
            consumeWindowInsets = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                    SnackbarHost(
                        hostState = hostState,
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding()
                            .padding(horizontal = AniTrendLayout.screenInset),
                    )
                }
            }
            translationZ = resources.displayMetrics.density
        }
        // Dispatch insets before a sibling consumes them; Z-order keeps the feedback above content.
        content.addView(feedback, 0, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        return hostState
    }

    fun showSnackbarMessage(message: String, duration: SnackbarDuration = SnackbarDuration.Short) {
        val hostState = installFeedbackHost()
        lifecycleScope.launch {
            hostState.showSnackbar(message = message, duration = duration, withDismissAction = duration == SnackbarDuration.Indefinite)
        }
    }
}
