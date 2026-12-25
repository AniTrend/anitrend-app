package com.mxt.anitrend.view.fragment.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.google.firebase.FirebaseApp
import com.mxt.anitrend.R
import com.mxt.anitrend.navigation.extension.asBundle
import com.mxt.anitrend.navigation.extension.navigateToAbout
import com.mxt.anitrend.navigation.model.SettingsCategoryScreenParam
import com.mxt.anitrend.ui.designsystem.AniTrendLayout
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.preferences.observedUiPreferences
import com.mxt.anitrend.ui.settings.SettingsCategoryCard
import com.mxt.anitrend.ui.settings.settingsComposeView
import com.mxt.anitrend.util.Settings
import org.koin.android.ext.android.inject

/**
 * Root destination of the settings navigation graph.
 *
 * Renders the stable category list and forwards canonical category identities
 * to their Compose destinations. AniList and Appearance have dedicated routes;
 * About shares the existing changelog and logging destinations.
 */
class SettingsHubFragment : Fragment() {

    private val settings by inject<Settings>()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val context = requireContext()
        val categories =
            SettingsCategoryRegistry.categories(
                isFirebaseVisible = FirebaseApp.getApps(context).isNotEmpty(),
                isAuthenticated = settings.isAuthenticated,
                isAdultContentAllowed = resources.getBoolean(R.bool.display_adult_content_pref),
            )
        return settingsComposeView(context) {
            AniTrendTheme(theme = observedUiPreferences().theme) {
                SettingsHubContent(
                    categories = categories,
                    onOpenCategory = ::openCategory,
                )
            }
        }
    }

    private fun openCategory(categoryId: String) {
        val navController = findNavController()
        when (categoryId) {
            SettingsCategoryRegistry.ANILIST ->
                navController.navigate(R.id.action_settings_hub_to_anilist)
            SettingsCategoryRegistry.APPEARANCE ->
                navController.navigate(R.id.action_settings_hub_to_appearance)
            SettingsCategoryRegistry.ABOUT -> navController.navigateToAbout()
            else -> navController.navigate(
                R.id.action_settings_hub_to_category,
                SettingsCategoryScreenParam(categoryId = categoryId).asBundle(),
            )
        }
    }
}

@Composable
private fun SettingsHubContent(
    categories: List<SettingsCategory>,
    onOpenCategory: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest),
    ) {
        Column(
            modifier =
            Modifier
                .widthIn(max = AniTrendLayout.contentMaxWidth)
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .verticalScroll(rememberScrollState())
                .padding(
                    horizontal = AniTrendLayout.screenInset,
                    vertical = AniTrendLayout.screenInset,
                ),
        ) {
            categories.forEach { category ->
                SettingsCategoryCard(
                    title = stringResource(category.titleRes),
                    summary = stringResource(category.summaryRes),
                    iconRes = settingsCategoryIcon(category.id),
                    onClick = { onOpenCategory(category.id) },
                )
            }
        }
    }
}

@DrawableRes
private fun settingsCategoryIcon(categoryId: String): Int = when (categoryId) {
    SettingsCategoryRegistry.ANILIST -> R.drawable.ic_account_circle_grey_600_24dp
    SettingsCategoryRegistry.APPEARANCE -> R.drawable.ic_format_color_fill_grey_600_24dp
    SettingsCategoryRegistry.GENERAL -> R.drawable.ic_build_grey_600_24dp
    SettingsCategoryRegistry.NOTIFICATIONS -> R.drawable.ic_notifications_active_grey_600_24dp
    SettingsCategoryRegistry.DATA_SYNC -> R.drawable.ic_sync_grey_600_24dp
    SettingsCategoryRegistry.PRIVACY -> R.drawable.ic_privacy_grey_600_24dp
    SettingsCategoryRegistry.ABOUT -> R.drawable.ic_help_grey_600_24dp
    else -> R.drawable.ic_build_grey_600_24dp
}

@Preview(name = "Settings hub", showBackground = true)
@Composable
private fun SettingsHubContentPreview() {
    AniTrendTheme {
        SettingsHubContent(
            categories = SettingsCategoryRegistry.categories(
                isFirebaseVisible = false,
                isAuthenticated = true,
            ),
            onOpenCategory = {},
        )
    }
}
