package com.mxt.anitrend.view.fragment.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mxt.anitrend.R
import com.mxt.anitrend.presenter.base.BasePresenter
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.preferences.observedUiPreferences
import com.mxt.anitrend.ui.settings.SettingsPreferenceCategoryScreen
import com.mxt.anitrend.ui.settings.settingsComposeView
import com.mxt.anitrend.util.JobSchedulerUtil
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.viewmodel.AppearanceSettingsUiState
import com.mxt.anitrend.viewmodel.AppearanceSettingsViewModel
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel

/** Compose host for the Theme, Language, and List view style settings. */
class AppearanceSettingsFragment : Fragment() {

    private val settings by inject<Settings>()
    private val scheduler by inject<JobSchedulerUtil>()
    private val presenter by inject<BasePresenter>()
    private val appearanceSettingsViewModel: AppearanceSettingsViewModel by viewModel()
    private val appearanceState = mutableStateOf<AppearanceSettingsUiState?>(null)

    private val sideEffectHandler by lazy(LazyThreadSafetyMode.NONE) {
        SettingsPreferenceChangeHandler(settings, scheduler, presenter)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        appearanceState.value = appearanceSettingsViewModel.state.value
        val section = requireNotNull(
            SettingsCategoryRegistry.sectionFor(
                categoryId = SettingsCategoryRegistry.APPEARANCE,
                isFirebaseVisible = false,
                isUpdateChannelVisible = false,
            ),
        )
        return settingsComposeView(requireContext()) {
            AniTrendTheme(theme = observedUiPreferences().theme) {
                appearanceState.value?.let { state ->
                    val choiceValues = remember(state) {
                        mapOf(
                            R.string.pref_key_app_theme to state.theme,
                            R.string.pref_key_selected_language to state.language,
                            R.string.pref_key_list_view_style to state.listViewStyle,
                        )
                    }
                    SettingsPreferenceCategoryScreen(
                        section = section,
                        iconRes = R.drawable.ic_format_color_fill_grey_600_24dp,
                        choiceValues = choiceValues,
                        toggleValues = emptyMap(),
                        onChoiceSelected = { row, value ->
                            when (row.keyRes) {
                                R.string.pref_key_app_theme -> appearanceSettingsViewModel.setTheme(value)
                                R.string.pref_key_selected_language -> {
                                    appearanceSettingsViewModel.setLanguage(value)
                                    preferenceChanged(R.string.pref_key_selected_language)
                                }
                                R.string.pref_key_list_view_style -> appearanceSettingsViewModel.setListViewStyle(value)
                            }
                        },
                        onToggleChanged = { _, _ -> },
                    )
                }
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                appearanceSettingsViewModel.state.collect { appearanceState.value = it }
            }
        }
    }

    private fun preferenceChanged(keyRes: Int) {
        activity?.let { sideEffectHandler.handle(it, getString(keyRes)) }
    }
}
