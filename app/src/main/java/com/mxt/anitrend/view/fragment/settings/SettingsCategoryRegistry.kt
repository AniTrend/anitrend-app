package com.mxt.anitrend.view.fragment.settings

import com.mxt.anitrend.R
import com.mxt.anitrend.util.KeyUtil

/** Stable identity and translated hub labels for a settings destination. */
data class SettingsCategory(
    val id: String,
    val titleRes: Int,
    val summaryRes: Int,
    val visible: Boolean = true,
)

/**
 * Canonical settings route identities and legacy-ingress normalization.
 * Removed category ids normalize to null so callers return to the hub.
 */
object SettingsCategoryRegistry {

    const val ANILIST = "anilist"
    const val APPEARANCE = "appearance"
    const val GENERAL = "general"
    const val NOTIFICATIONS = "notifications"
    const val DATA_SYNC = "data_sync"
    const val PRIVACY = "privacy"
    const val ABOUT = "about"

    /** Argument key retained for existing category deep links and saved state. */
    const val ARG_CATEGORY_ID = "categoryId"

    private val canonicalCategoryIds = setOf(
        ANILIST,
        APPEARANCE,
        GENERAL,
        NOTIFICATIONS,
        DATA_SYNC,
        PRIVACY,
        ABOUT,
    )

    /** Canonicalizes older category arguments without exposing removed destinations. */
    fun normalizeCategoryId(categoryId: String?): String? = when (categoryId) {
        "customize" -> APPEARANCE
        "account" -> ANILIST
        "content", "accessibility" -> null
        else -> categoryId?.takeIf(canonicalCategoryIds::contains)
    }

    /**
     * Hub destinations are listed in task order. Firebase privacy controls are
     * omitted when Firebase is not initialized. AniList is available to signed-in
     * users and to GitHub guests who can edit the one device-local adult setting.
     */
    fun categories(
        isFirebaseVisible: Boolean,
        isAuthenticated: Boolean = false,
        isAdultContentAllowed: Boolean = false,
    ): List<SettingsCategory> = buildList {
        if (isAuthenticated || isAdultContentAllowed) {
            add(
                SettingsCategory(
                    id = ANILIST,
                    titleRes = R.string.label_onboarding_anilist,
                    summaryRes = R.string.pref_header_anilist_summary,
                ),
            )
        }
        add(
            SettingsCategory(
                id = APPEARANCE,
                titleRes = R.string.pref_header_appearance,
                summaryRes = R.string.pref_header_appearance_summary,
            ),
        )
        add(
            SettingsCategory(
                id = GENERAL,
                titleRes = R.string.pref_header_general,
                summaryRes = R.string.pref_header_general_summary,
            ),
        )
        add(
            SettingsCategory(
                id = NOTIFICATIONS,
                titleRes = R.string.pref_header_notifications,
                summaryRes = R.string.pref_header_notifications_summary,
            ),
        )
        add(
            SettingsCategory(
                id = DATA_SYNC,
                titleRes = R.string.pref_header_data_sync,
                summaryRes = R.string.pref_header_data_sync_summary,
            ),
        )
        add(
            SettingsCategory(
                id = PRIVACY,
                titleRes = R.string.pref_header_privacy,
                summaryRes = R.string.pref_header_privacy_summary,
                visible = isFirebaseVisible,
            ),
        )
        add(
            SettingsCategory(
                id = ABOUT,
                titleRes = R.string.menu_title_about,
                summaryRes = R.string.text_about_general_information,
            ),
        )
    }.filter(SettingsCategory::visible)

    /** Resolves only categories rendered by the generic preference screen. */
    fun sectionFor(
        categoryId: String?,
        isFirebaseVisible: Boolean,
        isUpdateChannelVisible: Boolean,
    ): SettingsSection? = SettingsSections.build(
        isFirebaseVisible = isFirebaseVisible,
        isUpdateChannelVisible = isUpdateChannelVisible,
    ).firstOrNull { it.id == categoryId }
}

/** The preference rows rendered inside a settings section. */
sealed class SettingsRow(val visible: Boolean) {

    /** A selectable preference with string-backed values. */
    data class Choice(
        val keyRes: Int,
        val titleRes: Int,
        val entriesRes: Int,
        val valuesRes: Int,
        val defaultValue: String,
        val summaryRes: Int? = null,
        val enabled: Boolean = true,
        val rowVisible: Boolean = true,
    ) : SettingsRow(rowVisible)

    /** A boolean preference with optional state-specific summaries. */
    data class Toggle(
        val keyRes: Int,
        val titleRes: Int,
        val defaultValue: Boolean,
        val summaryRes: Int? = null,
        val summaryOnRes: Int? = null,
        val summaryOffRes: Int? = null,
        val enabled: Boolean = true,
        val rowVisible: Boolean = true,
    ) : SettingsRow(rowVisible) {
        fun summaryRes(checked: Boolean): Int? = when {
            checked && summaryOnRes != null -> summaryOnRes
            !checked && summaryOffRes != null -> summaryOffRes
            else -> summaryRes
        }
    }
}

/** A rendered preference section keyed by its canonical category id. */
data class SettingsSection(
    val id: String,
    val titleRes: Int,
    val summaryRes: Int,
    val rows: List<SettingsRow>,
    val visible: Boolean = true,
)

/** Pure resource-id assembly for settings backed by the existing preferences. */
object SettingsSections {

    fun build(
        isFirebaseVisible: Boolean,
        isUpdateChannelVisible: Boolean,
    ): List<SettingsSection> = listOf(
        appearanceSection(),
        generalSection(isUpdateChannelVisible),
        notificationsSection(),
        dataSyncSection(),
        privacySection(isFirebaseVisible),
    ).filter(SettingsSection::visible)

    private fun appearanceSection() = SettingsSection(
        id = SettingsCategoryRegistry.APPEARANCE,
        titleRes = R.string.pref_header_appearance,
        summaryRes = R.string.pref_header_appearance_summary,
        rows = listOf(
            SettingsRow.Choice(
                keyRes = R.string.pref_key_app_theme,
                titleRes = R.string.pref_title_app_theme,
                entriesRes = R.array.pref_selected_theme_titles,
                valuesRes = R.array.pref_selected_theme_values,
                defaultValue = KeyUtil.THEME_LIGHT,
            ),
            SettingsRow.Choice(
                keyRes = R.string.pref_key_selected_language,
                titleRes = R.string.pref_title_language,
                summaryRes = R.string.pref_title_language_summary,
                entriesRes = R.array.pref_selected_language_titles,
                valuesRes = R.array.pref_selected_language_values,
                defaultValue = "en",
            ),
            SettingsRow.Choice(
                keyRes = R.string.pref_key_list_view_style,
                titleRes = R.string.pref_title_list_view_style,
                entriesRes = R.array.pref_selected_list_view_style_titles,
                valuesRes = R.array.pref_selected_list_view_style_values,
                defaultValue = "0",
            ),
        ),
    )

    private fun generalSection(isUpdateChannelVisible: Boolean) = SettingsSection(
        id = SettingsCategoryRegistry.GENERAL,
        titleRes = R.string.pref_header_general,
        summaryRes = R.string.pref_header_general_summary,
        rows = listOf(
            SettingsRow.Choice(
                keyRes = R.string.pref_key_startup_page,
                titleRes = R.string.pref_title_startup_page,
                entriesRes = R.array.pref_titles_menu_entries,
                valuesRes = R.array.pref_values_menu_entries,
                defaultValue = "3",
            ),
            SettingsRow.Choice(
                keyRes = R.string.pref_key_update_channel,
                titleRes = R.string.pref_title_update_channel,
                entriesRes = R.array.pref_titles_channel_entries,
                valuesRes = R.array.pref_values_channel_entries,
                defaultValue = "master",
                rowVisible = isUpdateChannelVisible,
            ),
        ).filter(SettingsRow::visible),
    )

    private fun notificationsSection() = SettingsSection(
        id = SettingsCategoryRegistry.NOTIFICATIONS,
        titleRes = R.string.pref_header_notifications,
        summaryRes = R.string.pref_header_notifications_summary,
        rows = listOf(
            SettingsRow.Toggle(
                keyRes = R.string.pref_key_new_message_notifications,
                titleRes = R.string.pref_title_new_message_notifications,
                defaultValue = true,
            ),
            SettingsRow.Toggle(
                keyRes = R.string.pref_key_clear_notification_on_dismiss,
                titleRes = R.string.pref_title_clear_notification_on_dismiss,
                summaryRes = R.string.pref_summary_clear_notification_on_dismiss,
                defaultValue = false,
            ),
        ),
    )

    private fun dataSyncSection() = SettingsSection(
        id = SettingsCategoryRegistry.DATA_SYNC,
        titleRes = R.string.pref_header_data_sync,
        summaryRes = R.string.pref_header_data_sync_summary,
        rows = listOf(
            SettingsRow.Choice(
                keyRes = R.string.pref_key_sync_frequency,
                titleRes = R.string.pref_title_sync_frequency,
                entriesRes = R.array.pref_sync_frequency_titles,
                valuesRes = R.array.pref_sync_frequency_values,
                defaultValue = "15",
            ),
        ),
    )

    private fun privacySection(isFirebaseVisible: Boolean) = SettingsSection(
        id = SettingsCategoryRegistry.PRIVACY,
        titleRes = R.string.pref_header_privacy,
        summaryRes = R.string.pref_header_privacy_summary,
        rows = listOf(
            SettingsRow.Toggle(
                keyRes = R.string.pref_key_crash_reports,
                titleRes = R.string.pref_title_crash_reports,
                summaryOnRes = R.string.pref_crash_reports_summary_on,
                summaryOffRes = R.string.pref_crash_reports_summary_off,
                defaultValue = true,
            ),
            SettingsRow.Toggle(
                keyRes = R.string.pref_key_usage_analytics,
                titleRes = R.string.pref_title_usage_analytics,
                summaryOnRes = R.string.pref_usage_analytics_summary_on,
                summaryOffRes = R.string.pref_usage_analytics_summary_off,
                defaultValue = false,
            ),
        ),
        visible = isFirebaseVisible,
    )
}
