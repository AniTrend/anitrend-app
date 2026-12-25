package com.mxt.anitrend.view.fragment.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.core.content.edit
import androidx.fragment.app.Fragment
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import com.google.firebase.FirebaseApp
import com.mxt.anitrend.R
import com.mxt.anitrend.extension.checkNotificationPermission
import com.mxt.anitrend.navigation.extension.screenParam
import com.mxt.anitrend.navigation.model.SettingsCategoryScreenParam
import com.mxt.anitrend.presenter.base.BasePresenter
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.preferences.observedUiPreferences
import com.mxt.anitrend.ui.settings.SettingsPreferenceCategoryScreen
import com.mxt.anitrend.ui.settings.notificationSettingsIntentSpec
import com.mxt.anitrend.ui.settings.settingsComposeView
import com.mxt.anitrend.util.JobSchedulerUtil
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.Settings
import org.koin.android.ext.android.inject

/** Compose host for the real shared-preference settings categories. */
class SettingsCategoryLegacyFragment : Fragment() {

    private val settings by inject<Settings>()
    private val scheduler by inject<JobSchedulerUtil>()
    private val presenter by inject<BasePresenter>()
    private val preferenceRevision = mutableIntStateOf(0)
    private val notificationPermissionGranted = mutableStateOf(false)
    private var currentSection: SettingsSection? = null
    private var dedicatedRedirect: Int? = null
    private var redirectToHub = false

    private val sideEffectHandler by lazy(LazyThreadSafetyMode.NONE) {
        SettingsPreferenceChangeHandler(settings, scheduler, presenter)
    }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            refreshNotificationPermission()
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        currentSection = null
        dedicatedRedirect = null
        redirectToHub = false
        val context = requireContext()
        val categoryId = fromBundle(arguments)?.categoryId
        val adultContentAllowed = resources.getBoolean(R.bool.display_adult_content_pref)

        when (categoryId) {
            SettingsCategoryRegistry.ANILIST -> {
                if (settings.isAuthenticated || adultContentAllowed) {
                    dedicatedRedirect = R.id.action_global_accountSettingsFragment
                } else {
                    redirectToHub = true
                }
            }

            SettingsCategoryRegistry.APPEARANCE -> {
                dedicatedRedirect = R.id.action_global_appearanceSettingsFragment
            }

            SettingsCategoryRegistry.ABOUT -> {
                dedicatedRedirect = R.id.action_global_aboutFragment
            }

            else -> {
                currentSection = SettingsCategoryRegistry.sectionFor(
                    categoryId = categoryId,
                    isFirebaseVisible = FirebaseApp.getApps(context).isNotEmpty(),
                    isUpdateChannelVisible = resources.getBoolean(R.bool.display_update_channel_pref),
                )
                if (currentSection == null) redirectToHub = true
            }
        }
        currentSection?.let { activity?.title = getString(it.titleRes) }
        refreshNotificationPermission()

        return settingsComposeView(context) {
            val preferences = observedUiPreferences()
            AniTrendTheme(theme = preferences.theme) {
                currentSection?.let { section ->
                    val revision = preferenceRevision.intValue
                    val choiceValues = remember(section, revision) {
                        section.rows
                            .filterIsInstance<SettingsRow.Choice>()
                            .associate { row ->
                                row.keyRes to (
                                    settings.getString(getString(row.keyRes), row.defaultValue)
                                        ?: row.defaultValue
                                    )
                            }
                    }
                    val toggleValues = remember(section, revision) {
                        section.rows
                            .filterIsInstance<SettingsRow.Toggle>()
                            .associate { row ->
                                row.keyRes to settings.getBoolean(
                                    getString(row.keyRes),
                                    row.defaultValue,
                                )
                            }
                    }

                    SettingsPreferenceCategoryScreen(
                        section = section,
                        iconRes = iconForSection(section.id),
                        choiceValues = choiceValues,
                        toggleValues = toggleValues,
                        notificationPermissionGranted = if (section.id == SettingsCategoryRegistry.NOTIFICATIONS) {
                            notificationPermissionGranted.value
                        } else {
                            null
                        },
                        canRequestNotificationPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                        onRequestNotificationPermission = ::requestNotificationPermission,
                        onOpenNotificationSettings = ::openNotificationSettings,
                        onChoiceSelected = { row, value ->
                            settings.edit { putString(getString(row.keyRes), value) }
                            preferenceChanged(row.keyRes)
                        },
                        onToggleChanged = { row, value ->
                            settings.edit { putBoolean(getString(row.keyRes), value) }
                            preferenceChanged(row.keyRes)
                            if (row.keyRes == R.string.pref_key_new_message_notifications && value) {
                                requestNotificationPermission()
                            }
                        },
                    )
                }
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        dedicatedRedirect?.let(::replaceCategoryWith)
        if (redirectToHub) redirectToSettingsHub()
    }

    override fun onResume() {
        super.onResume()
        preferenceRevision.intValue += 1
        refreshNotificationPermission()
        currentSection?.let { activity?.title = getString(it.titleRes) }
    }

    override fun onDestroyView() {
        currentSection = null
        super.onDestroyView()
    }

    private fun preferenceChanged(keyRes: Int) {
        activity?.let { sideEffectHandler.handle(it, getString(keyRes)) }
        preferenceRevision.intValue += 1
    }

    private fun refreshNotificationPermission() {
        if (isAdded) {
            notificationPermissionGranted.value = requireContext().checkNotificationPermission(KeyUtil.CHANNEL_ID)
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !requireContext().checkNotificationPermission(KeyUtil.CHANNEL_ID)
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun openNotificationSettings() {
        val spec = notificationSettingsIntentSpec(
            packageName = requireContext().packageName,
            apiLevel = Build.VERSION.SDK_INT,
        )
        val intent = Intent(spec.action).apply {
            spec.packageExtra?.let { putExtra(it, spec.packageName) }
            spec.packageUri?.let { data = Uri.parse(it) }
        }
        startActivity(intent)
    }

    private fun replaceCategoryWith(actionId: Int) {
        findNavController().navigate(
            actionId,
            null,
            NavOptions.Builder()
                .setPopUpTo(R.id.settingsCategoryFragment, true)
                .build(),
        )
    }

    private fun redirectToSettingsHub() {
        val navController = findNavController()
        if (!navController.popBackStack(R.id.settingsHubFragment, false)) {
            navController.navigate(
                R.id.action_global_settingsHubFragment,
                null,
                NavOptions.Builder()
                    .setPopUpTo(R.id.settingsCategoryFragment, true)
                    .build(),
            )
        }
    }

    @DrawableRes
    private fun iconForSection(categoryId: String): Int = when (categoryId) {
        SettingsCategoryRegistry.GENERAL -> R.drawable.ic_build_grey_600_24dp
        SettingsCategoryRegistry.NOTIFICATIONS -> R.drawable.ic_notifications_active_grey_600_24dp
        SettingsCategoryRegistry.DATA_SYNC -> R.drawable.ic_sync_grey_600_24dp
        SettingsCategoryRegistry.PRIVACY -> R.drawable.ic_privacy_grey_600_24dp
        else -> R.drawable.ic_build_grey_600_24dp
    }

    companion object {

        /** Resolves typed and legacy settings category arguments to canonical IDs. */
        fun fromBundle(bundle: Bundle?): SettingsCategoryScreenParam? = resolve(
            typed = bundle?.screenParam<SettingsCategoryScreenParam>(),
            legacyCategoryId = bundle?.getString(SettingsCategoryRegistry.ARG_CATEGORY_ID),
        )

        @VisibleForTesting
        internal fun resolve(
            typed: SettingsCategoryScreenParam?,
            legacyCategoryId: String?,
        ): SettingsCategoryScreenParam? {
            val canonicalId = SettingsCategoryRegistry.normalizeCategoryId(typed?.categoryId ?: legacyCategoryId)
                ?: return null
            return SettingsCategoryScreenParam(categoryId = canonicalId)
        }
    }
}
