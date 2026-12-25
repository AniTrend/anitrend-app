package com.mxt.anitrend.viewmodel

import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Shared preference keys backing the Appearance settings category. */
data class AppearancePreferenceKeys(
    val themeKey: String,
    val languageKey: String,
    val listViewStyleKey: String,
)

/** Observes the three committed Appearance choices across retained owners. */
class AppearanceSettingsViewModel(
    private val settings: Settings,
    private val keys: AppearancePreferenceKeys,
) : ViewModel() {

    private val _state = MutableStateFlow(readPreferences())

    val state: StateFlow<AppearanceSettingsUiState> = _state.asStateFlow()

    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == keys.themeKey || key == keys.languageKey || key == keys.listViewStyleKey) {
            _state.value = readPreferences()
        }
    }

    init {
        settings.registerOnSharedPreferenceChangeListener(preferenceListener)
    }

    fun setTheme(value: String) {
        settings.edit { putString(keys.themeKey, value) }
    }

    fun setLanguage(value: String) {
        settings.edit { putString(keys.languageKey, value) }
    }

    fun setListViewStyle(value: String) {
        settings.edit { putString(keys.listViewStyleKey, value) }
    }

    private fun readPreferences() = AppearanceSettingsUiState(
        theme = settings.getString(keys.themeKey, KeyUtil.THEME_LIGHT) ?: KeyUtil.THEME_LIGHT,
        language = settings.getString(keys.languageKey, DEFAULT_LANGUAGE) ?: DEFAULT_LANGUAGE,
        listViewStyle = settings.getString(keys.listViewStyleKey, DEFAULT_LIST_VIEW_STYLE) ?: DEFAULT_LIST_VIEW_STYLE,
    )

    override fun onCleared() {
        settings.unregisterOnSharedPreferenceChangeListener(preferenceListener)
        super.onCleared()
    }

    companion object {
        const val DEFAULT_LANGUAGE = "en"
        const val DEFAULT_LIST_VIEW_STYLE = "0"
    }
}
