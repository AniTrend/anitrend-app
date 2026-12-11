package com.mxt.anitrend.view.fragment.settings

import com.mxt.anitrend.R
import com.mxt.anitrend.util.KeyUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsCategoryRegistryTest {

    private fun sectionFor(
        categoryId: String?,
        isFirebaseVisible: Boolean = true,
        isUpdateChannelVisible: Boolean = true,
    ): SettingsSection? = SettingsCategoryRegistry.sectionFor(
        categoryId = categoryId,
        isFirebaseVisible = isFirebaseVisible,
        isUpdateChannelVisible = isUpdateChannelVisible,
    )

    @Test
    fun `authenticated hub contains the seven approved destinations in order`() {
        val categories = SettingsCategoryRegistry.categories(
            isFirebaseVisible = true,
            isAuthenticated = true,
        )

        assertEquals(
            listOf(
                SettingsCategoryRegistry.ANILIST,
                SettingsCategoryRegistry.APPEARANCE,
                SettingsCategoryRegistry.GENERAL,
                SettingsCategoryRegistry.NOTIFICATIONS,
                SettingsCategoryRegistry.DATA_SYNC,
                SettingsCategoryRegistry.PRIVACY,
                SettingsCategoryRegistry.ABOUT,
            ),
            categories.map { it.id },
        )
    }

    @Test
    fun `guest hub exposes AniList only when local adult setting is available`() {
        val githubCategories = SettingsCategoryRegistry.categories(
            isFirebaseVisible = false,
            isAuthenticated = false,
            isAdultContentAllowed = true,
        )
        val playCategories = SettingsCategoryRegistry.categories(
            isFirebaseVisible = false,
            isAuthenticated = false,
            isAdultContentAllowed = false,
        )

        assertEquals(SettingsCategoryRegistry.ANILIST, githubCategories.first().id)
        assertFalse(playCategories.any { it.id == SettingsCategoryRegistry.ANILIST })
        assertFalse(githubCategories.any { it.id == SettingsCategoryRegistry.PRIVACY })
        assertTrue(githubCategories.any { it.id == SettingsCategoryRegistry.ABOUT })
    }

    @Test
    fun `Firebase controls only privacy visibility`() {
        val categories = SettingsCategoryRegistry.categories(
            isFirebaseVisible = false,
            isAuthenticated = true,
        )

        assertFalse(categories.any { it.id == SettingsCategoryRegistry.PRIVACY })
        assertTrue(categories.any { it.id == SettingsCategoryRegistry.ABOUT })
        assertEquals(6, categories.size)
    }

    @Test
    fun `legacy category ingress normalizes removed destinations`() {
        assertEquals(
            SettingsCategoryRegistry.APPEARANCE,
            SettingsCategoryRegistry.normalizeCategoryId("customize"),
        )
        assertEquals(
            SettingsCategoryRegistry.ANILIST,
            SettingsCategoryRegistry.normalizeCategoryId("account"),
        )
        assertNull(SettingsCategoryRegistry.normalizeCategoryId("content"))
        assertNull(SettingsCategoryRegistry.normalizeCategoryId("accessibility"))
        assertNull(SettingsCategoryRegistry.normalizeCategoryId("not_a_category"))
    }

    @Test
    fun `appearance section contains exactly the three persisted controls`() {
        val rows = sectionFor(SettingsCategoryRegistry.APPEARANCE)!!.rows

        assertEquals(3, rows.size)
        val theme = rows[0] as SettingsRow.Choice
        assertEquals(R.string.pref_key_app_theme, theme.keyRes)
        assertEquals(KeyUtil.THEME_LIGHT, theme.defaultValue)
        val language = rows[1] as SettingsRow.Choice
        assertEquals(R.string.pref_key_selected_language, language.keyRes)
        assertEquals("en", language.defaultValue)
        val listStyle = rows[2] as SettingsRow.Choice
        assertEquals(R.string.pref_key_list_view_style, listStyle.keyRes)
        assertEquals("0", listStyle.defaultValue)
    }

    @Test
    fun `general section contains only startup page and flavor gated update channel`() {
        val playRows = sectionFor(
            SettingsCategoryRegistry.GENERAL,
            isUpdateChannelVisible = false,
        )!!.rows
        val githubRows = sectionFor(
            SettingsCategoryRegistry.GENERAL,
            isUpdateChannelVisible = true,
        )!!.rows

        assertEquals(1, playRows.size)
        assertEquals(R.string.pref_key_startup_page, (playRows.single() as SettingsRow.Choice).keyRes)
        assertEquals(
            listOf(R.string.pref_key_startup_page, R.string.pref_key_update_channel),
            githubRows.map { (it as SettingsRow.Choice).keyRes },
        )
    }

    @Test
    fun `notifications section contains only working notification preferences`() {
        val toggles = sectionFor(SettingsCategoryRegistry.NOTIFICATIONS)!!
            .rows
            .filterIsInstance<SettingsRow.Toggle>()

        assertEquals(
            setOf(
                R.string.pref_key_new_message_notifications,
                R.string.pref_key_clear_notification_on_dismiss,
            ),
            toggles.map { it.keyRes }.toSet(),
        )
    }

    @Test
    fun `privacy section is absent without Firebase and retains consent summaries`() {
        assertNull(sectionFor(SettingsCategoryRegistry.PRIVACY, isFirebaseVisible = false))
        val rows = sectionFor(SettingsCategoryRegistry.PRIVACY)!!.rows.filterIsInstance<SettingsRow.Toggle>()
        val crashReports = rows.first { it.keyRes == R.string.pref_key_crash_reports }
        val usageAnalytics = rows.first { it.keyRes == R.string.pref_key_usage_analytics }

        assertEquals(R.string.pref_crash_reports_summary_on, crashReports.summaryRes(checked = true))
        assertEquals(R.string.pref_crash_reports_summary_off, crashReports.summaryRes(checked = false))
        assertEquals(R.string.pref_usage_analytics_summary_on, usageAnalytics.summaryRes(checked = true))
        assertEquals(R.string.pref_usage_analytics_summary_off, usageAnalytics.summaryRes(checked = false))
    }

    @Test
    fun `AniList and About use dedicated destinations instead of generic sections`() {
        assertNull(sectionFor(SettingsCategoryRegistry.ANILIST))
        assertNull(sectionFor(SettingsCategoryRegistry.ABOUT))
        assertNotNull(sectionFor(SettingsCategoryRegistry.APPEARANCE))
    }
}
