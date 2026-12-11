package com.mxt.anitrend.viewmodel

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Resources
import androidx.lifecycle.ViewModelStore
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.Settings
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

class AppearanceSettingsViewModelTest {

    private lateinit var preferences: SharedPreferences
    private lateinit var editor: SharedPreferences.Editor
    private val storedValues = linkedMapOf<String, String>()
    private val pendingValues = linkedMapOf<String, String>()
    private val listeners = linkedSetOf<SharedPreferences.OnSharedPreferenceChangeListener>()
    private var clearRequested = false

    private val keys = AppearancePreferenceKeys(
        themeKey = "pref_theme",
        languageKey = "pref_language",
        listViewStyleKey = "pref_list_style",
    )

    @Before
    fun setUp() {
        preferences = mock(SharedPreferences::class.java)
        editor = mock(SharedPreferences.Editor::class.java)
        `when`(preferences.edit()).thenReturn(editor)
        `when`(preferences.getString(anyString(), anyString())).thenAnswer {
            storedValues[it.getArgument<String>(0)] ?: it.getArgument<String>(1)
        }
        `when`(editor.putString(anyString(), anyString())).thenAnswer {
            pendingValues[it.getArgument(0)] = it.getArgument(1)
            editor
        }
        `when`(editor.clear()).thenAnswer {
            clearRequested = true
            editor
        }
        doAnswer {
            val cleared = clearRequested
            val changedKeys = pendingValues.keys.filter { storedValues[it] != pendingValues[it] }
            if (cleared) storedValues.clear()
            storedValues.putAll(pendingValues)
            pendingValues.clear()
            clearRequested = false
            val observers = listeners.toList()
            if (cleared) {
                observers.forEach { it.onSharedPreferenceChanged(preferences, null) }
            } else {
                changedKeys.forEach { key ->
                    observers.forEach { it.onSharedPreferenceChanged(preferences, key) }
                }
            }
            null
        }.`when`(editor).apply()
        doAnswer {
            listeners.add(it.getArgument(0))
            null
        }.`when`(preferences).registerOnSharedPreferenceChangeListener(any())
        doAnswer {
            listeners.remove(it.getArgument<SharedPreferences.OnSharedPreferenceChangeListener>(0))
            null
        }.`when`(preferences).unregisterOnSharedPreferenceChangeListener(any())
    }

    private fun createViewModel(): AppearanceSettingsViewModel = AppearanceSettingsViewModel(
        settings = Settings(
            context = mock(Context::class.java),
            resources = mock(Resources::class.java),
            preferences = preferences,
        ),
        keys = keys,
    )

    private fun stubPreference(key: String, value: String) {
        storedValues[key] = value
    }

    @Test
    fun `initial state reads persisted preference values`() {
        stubPreference(keys.themeKey, KeyUtil.THEME_DARK)
        stubPreference(keys.languageKey, "fr")
        stubPreference(keys.listViewStyleKey, "1")

        val state = createViewModel().state.value

        assertEquals(KeyUtil.THEME_DARK, state.theme)
        assertEquals("fr", state.language)
        assertEquals("1", state.listViewStyle)
    }

    @Test
    fun `removing committed choices refreshes the retained owner`() {
        stubPreference(keys.themeKey, KeyUtil.THEME_DARK)
        stubPreference(keys.languageKey, "fr")
        stubPreference(keys.listViewStyleKey, "2")
        val retained = createViewModel()

        preferences.edit().clear().apply()

        assertEquals(createViewModel().state.value, retained.state.value)
    }

    @Test
    fun `theme selection is visible to a newly created owner`() {
        val viewModel = createViewModel()

        viewModel.setTheme(KeyUtil.THEME_BLACK)

        assertEquals(KeyUtil.THEME_BLACK, createViewModel().state.value.theme)
        assertEquals(createViewModel().state.value, viewModel.state.value)
    }

    @Test
    fun `language selection is visible to a newly created owner`() {
        val viewModel = createViewModel()

        viewModel.setLanguage("sv")

        assertEquals("sv", createViewModel().state.value.language)
        assertEquals(createViewModel().state.value, viewModel.state.value)
    }

    @Test
    fun `list style selection persists its string wire value`() {
        val viewModel = createViewModel()

        viewModel.setListViewStyle("2")

        assertEquals("2", createViewModel().state.value.listViewStyle)
        assertEquals(createViewModel().state.value, viewModel.state.value)
    }

    @Test
    fun `changing one choice preserves the other committed choices`() {
        stubPreference(keys.themeKey, KeyUtil.THEME_DARK)
        stubPreference(keys.languageKey, "fr")
        stubPreference(keys.listViewStyleKey, "1")
        val viewModel = createViewModel()

        viewModel.setLanguage("es")

        assertEquals(KeyUtil.THEME_DARK, viewModel.state.value.theme)
        assertEquals("es", viewModel.state.value.language)
        assertEquals("1", viewModel.state.value.listViewStyle)
        assertEquals(createViewModel().state.value, viewModel.state.value)
    }

    @Test
    fun `retained owners observe choices committed by another owner`() {
        val first = createViewModel()
        first.setListViewStyle("2")
        val second = createViewModel()

        second.setListViewStyle("0")

        assertEquals("0", first.state.value.listViewStyle)
        second.setTheme(KeyUtil.THEME_BLACK)
        assertEquals(KeyUtil.THEME_BLACK, first.state.value.theme)
        first.setLanguage("de")
        assertEquals("de", second.state.value.language)
        assertEquals(first.state.value, second.state.value)
        assertEquals(createViewModel().state.value, first.state.value)
    }

    @Test
    fun `cleared owner stops observing without disconnecting a live owner`() {
        val cleared = createViewModel()
        cleared.setListViewStyle("1")
        val live = createViewModel()
        val store = ViewModelStore()
        store.put("cleared", cleared)
        store.clear()

        live.setListViewStyle("2")

        assertEquals("1", cleared.state.value.listViewStyle)
        assertEquals("2", live.state.value.listViewStyle)
        assertEquals(createViewModel().state.value, live.state.value)
    }
}
