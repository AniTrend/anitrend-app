package com.mxt.anitrend.view.fragment.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.preferences.observedUiPreferences
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.settings.AccountSettingsChoiceOptions
import com.mxt.anitrend.ui.settings.AccountSettingsScreen
import com.mxt.anitrend.ui.settings.GuestAniListSettingsScreen
import com.mxt.anitrend.ui.settings.settingsComposeView
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.viewmodel.AccountSettingsUiState
import com.mxt.anitrend.viewmodel.AccountSettingsViewModel
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel

/**
 * Account settings screen for the current signed-in user.
 *
 * The ViewModel remains the sole owner of the server-backed draft. This Fragment
 * hosts one Compose surface, forwards form actions and owns navigation events.
 */
class AccountSettingsFragment : Fragment() {

    private val settings by inject<Settings>()
    private val accountSettingsViewModel: AccountSettingsViewModel by viewModel()
    private val accountState = mutableStateOf(AccountSettingsUiState())
    private val guestAdultContent = mutableStateOf(false)
    private var wasSavingInPreviousState = false
    private val saveSuccessVersion = mutableIntStateOf(0)
    private val showDiscardConfirmation = mutableStateOf(false)

    private val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            requestClose()
        }
    }

    private val choices by lazy(LazyThreadSafetyMode.NONE) {
        AccountSettingsChoiceOptions(
            profileColorLabels = resources.getStringArray(R.array.account_profile_color_titles).toList(),
            profileColorValues = resources.getStringArray(R.array.account_profile_color_values).toList(),
            scoreFormatLabels = resources.getStringArray(R.array.account_score_format_titles).toList(),
            scoreFormatValues = resources.getStringArray(R.array.account_score_format_values).toList(),
            titleLanguageLabels = resources.getStringArray(R.array.account_title_language_titles).toList(),
            titleLanguageValues = resources.getStringArray(R.array.account_title_language_values).toList(),
            rowOrderLabels = resources.getStringArray(R.array.account_row_order_titles).toList(),
            rowOrderValues = resources.getStringArray(R.array.account_row_order_values).toList(),
            rowOrderFallbackLabel = getString(R.string.account_row_order_default),
        )
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        accountState.value = accountSettingsViewModel.state.value
        savedInstanceState?.let {
            showDiscardConfirmation.value =
                it.getBoolean(STATE_DISCARD_CONFIRMATION) &&
                settings.isAuthenticated &&
                accountState.value.hasDirtyFields
        }
        guestAdultContent.value = settings.displayAdultContent
        return settingsComposeView(requireContext()) {
            AniTrendTheme(theme = observedUiPreferences().theme) {
                if (settings.isAuthenticated) {
                    AccountSettingsScreen(
                        state = accountState.value,
                        adultContentAllowed = resources.getBoolean(R.bool.display_adult_content_pref),
                        choices = choices,
                        saveSuccessVersion = saveSuccessVersion.intValue,
                        showDiscardConfirmation = showDiscardConfirmation.value,
                        onAboutChange = accountSettingsViewModel::setAbout,
                        onProfileColorSelected = accountSettingsViewModel::setProfileColor,
                        onScoreFormatSelected = accountSettingsViewModel::setScoreFormat,
                        onTitleLanguageSelected = accountSettingsViewModel::setTitleLanguage,
                        onRowOrderSelected = accountSettingsViewModel::setRowOrder,
                        onAiringNotificationsChanged = accountSettingsViewModel::setAiringNotifications,
                        onAdultContentChanged = accountSettingsViewModel::setDisplayAdultContent,
                        onSave = accountSettingsViewModel::save,
                        onRetry = accountSettingsViewModel::retry,
                        onRequestClose = ::requestClose,
                        onDismissDiscard = { showDiscardConfirmation.value = false },
                        onDiscardAndClose = ::discardAndClose,
                    )
                } else if (resources.getBoolean(R.bool.display_adult_content_pref)) {
                    GuestAniListSettingsScreen(
                        displayAdultContent = guestAdultContent.value,
                        onAdultContentChanged = { enabled ->
                            settings.displayAdultContent = enabled
                            guestAdultContent.value = settings.displayAdultContent
                        },
                    )
                }
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backCallback)

        val seeded = accountSettingsViewModel.state.value
        accountState.value = seeded
        backCallback.isEnabled = seeded.hasDirtyFields
        wasSavingInPreviousState = seeded.isSaving
        // The ViewModel seeds from cache. When the cache looks empty (for example
        // right after login), pull the fresh server state so the form is usable.
        if (settings.isAuthenticated && seeded.profileColor == null && seeded.about.isEmpty()) {
            accountSettingsViewModel.refresh()
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                accountSettingsViewModel.state.collect { state ->
                    if (wasSavingInPreviousState && !state.isSaving && state.errorMessage == null) {
                        saveSuccessVersion.intValue += 1
                    }
                    wasSavingInPreviousState = state.isSaving
                    accountState.value = state
                    backCallback.isEnabled = state.hasDirtyFields
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_DISCARD_CONFIRMATION, showDiscardConfirmation.value)
    }

    private fun requestClose() {
        if (accountSettingsViewModel.state.value.hasDirtyFields) {
            showDiscardConfirmation.value = true
        } else {
            findNavController().popBackStack()
        }
    }

    private fun discardAndClose() {
        showDiscardConfirmation.value = false
        accountSettingsViewModel.discard()
        findNavController().popBackStack()
    }

    private companion object {
        const val STATE_DISCARD_CONFIRMATION = "discard_confirmation"
    }
}
