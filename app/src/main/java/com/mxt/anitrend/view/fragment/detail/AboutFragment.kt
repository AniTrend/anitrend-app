package com.mxt.anitrend.view.fragment.detail

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.mxt.anitrend.BuildConfig
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.activity.checkUpdate
import com.mxt.anitrend.navigation.extension.navigateToChangelog
import com.mxt.anitrend.navigation.extension.navigateToLogging
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.preferences.observedUiPreferences
import com.mxt.anitrend.ui.settings.AboutAction
import com.mxt.anitrend.ui.settings.AboutScreen
import com.mxt.anitrend.view.activity.index.MainActivity

class AboutFragment : Fragment() {

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = ComposeView(requireContext()).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            AniTrendTheme(theme = observedUiPreferences().theme) {
                AboutScreen(
                    versionName = BuildConfig.versionName,
                    onAction = ::onAboutAction,
                    isUpdateChannelVisible = resources.getBoolean(R.bool.display_update_channel_pref),
                )
            }
        }
    }

    private fun onAboutAction(action: AboutAction) {
        when (action) {
            AboutAction.CHANGELOG -> findNavController().navigateToChangelog()
            AboutAction.LOGGING -> findNavController().navigateToLogging()
            AboutAction.CHECK_UPDATES -> (activity as? MainActivity)?.checkUpdate()
            AboutAction.SUPPORT -> openExternal(getString(R.string.patreon))
            else -> openExternal(requireNotNull(action.uri))
        }
    }

    private fun openExternal(uri: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(requireContext(), R.string.text_unknown_error, Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        fun newInstance(): AboutFragment = AboutFragment()
    }
}
