package com.mxt.anitrend.util

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Resources
import com.mxt.anitrend.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

class SettingsTest {

    private lateinit var resources: Resources
    private lateinit var preferences: SharedPreferences
    private lateinit var editor: SharedPreferences.Editor

    @Before
    fun setUp() {
        resources = mock(Resources::class.java)
        preferences = mock(SharedPreferences::class.java)
        editor = mock(SharedPreferences.Editor::class.java)
        `when`(preferences.edit()).thenReturn(editor)
        `when`(editor.putString(anyString(), anyString())).thenReturn(editor)
        `when`(editor.putBoolean(anyString(), org.mockito.ArgumentMatchers.anyBoolean())).thenReturn(editor)
        `when`(resources.getString(R.string.pref_key_list_view_style)).thenReturn("list_view_style")
        `when`(resources.getString(R.string.pref_key_display_adult_content)).thenReturn("display_adult_content")
    }

    @Test
    fun `list view style persists using its string representation`() {
        val settings = createSettings()

        settings.mediaListStyle = 2

        verify(editor).putString("list_view_style", "2")
        verify(editor, never()).putInt(anyString(), org.mockito.ArgumentMatchers.anyInt())
    }

    @Test
    fun `legacy integer list style preference remains readable`() {
        `when`(preferences.getString("list_view_style", "0"))
            .thenThrow(ClassCastException("stored as an integer"))
        `when`(preferences.getInt("list_view_style", 0)).thenReturn(2)

        assertEquals(2, createSettings().mediaListStyle)
    }

    @Test
    fun `malformed or out of range list style falls back to the default`() {
        `when`(preferences.getString("list_view_style", "0")).thenReturn("invalid")
        assertEquals(0, createSettings().mediaListStyle)

        `when`(preferences.getString("list_view_style", "0")).thenReturn("3")
        assertEquals(0, createSettings().mediaListStyle)
    }

    @Test
    fun `invalid list style writes the canonical default string`() {
        val settings = createSettings()

        settings.mediaListStyle = 9

        verify(editor).putString("list_view_style", "0")
    }

    @Test
    fun `adult content reads false when flavor disallows it despite a stale stored true`() {
        `when`(resources.getBoolean(R.bool.display_adult_content_pref)).thenReturn(false)
        `when`(preferences.getBoolean("display_adult_content", false)).thenReturn(true)

        assertFalse(createSettings().displayAdultContent)
    }

    @Test
    fun `adult content cannot be enabled in a flavor that disallows it`() {
        `when`(resources.getBoolean(R.bool.display_adult_content_pref)).thenReturn(false)
        val settings = createSettings()

        settings.displayAdultContent = true

        verify(editor).putBoolean("display_adult_content", false)
    }

    @Test
    fun `adult content remains available in a flavor that allows it`() {
        `when`(resources.getBoolean(R.bool.display_adult_content_pref)).thenReturn(true)
        `when`(preferences.getBoolean("display_adult_content", false)).thenReturn(true)

        assertEquals(true, createSettings().displayAdultContent)
    }

    private fun createSettings(): Settings = Settings(
        context = mock(Context::class.java),
        resources = resources,
        preferences = preferences,
    )
}
