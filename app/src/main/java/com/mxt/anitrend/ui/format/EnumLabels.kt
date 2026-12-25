package com.mxt.anitrend.ui.format

import androidx.annotation.StringRes
import com.mxt.anitrend.R

/** Presentation-only labels. Wire values remain unchanged in requests and stored query identity. */
internal object EnumLabels {
    @StringRes
    val unknown: Int = R.string.label_metadata_unknown

    @StringRes
    fun mediaType(value: String?): Int? = when (value) {
        "ANIME" -> R.string.anime
        "MANGA" -> R.string.manga
        else -> null
    }

    @StringRes
    fun mediaFormat(value: String?): Int? = when (value) {
        "TV" -> R.string.anime_format_tv
        "TV_SHORT" -> R.string.anime_format_tv_short
        "MOVIE" -> R.string.anime_format_movie
        "SPECIAL" -> R.string.anime_format_special
        "OVA" -> R.string.anime_format_ova
        "ONA" -> R.string.anime_format_ona
        "MUSIC" -> R.string.anime_format_music
        "MANGA" -> R.string.manga_format_manga
        "NOVEL" -> R.string.manga_format_novel
        "ONE_SHOT" -> R.string.manga_format_oneshot
        else -> null
    }

    @StringRes
    fun mediaStatus(value: String?): Int? = when (value) {
        "FINISHED" -> R.string.media_status_finished
        "RELEASING" -> R.string.media_status_releasing
        "NOT_YET_RELEASED" -> R.string.media_status_not_yet_released
        "CANCELLED" -> R.string.media_status_canceled
        "HIATUS" -> R.string.label_media_status_hiatus
        else -> null
    }

    @StringRes
    fun mediaSeason(value: String?): Int? = when (value) {
        "WINTER" -> R.string.seasons_title_winter
        "SPRING" -> R.string.seasons_title_spring
        "SUMMER" -> R.string.seasons_title_summer
        "FALL" -> R.string.seasons_title_fall
        else -> null
    }

    @StringRes
    fun mediaSource(value: String?): Int? = when (value) {
        "ANIME" -> R.string.anime
        "MANGA" -> R.string.manga_format_manga
        "NOVEL" -> R.string.manga_format_novel
        "ORIGINAL" -> R.string.label_media_source_original
        "DOUJINSHI" -> R.string.label_media_source_doujinshi
        "LIGHT_NOVEL" -> R.string.label_media_source_light_novel
        "VISUAL_NOVEL" -> R.string.label_media_source_visual_novel
        "VIDEO_GAME" -> R.string.label_media_source_video_game
        "OTHER" -> R.string.label_media_source_other
        "WEB_NOVEL" -> R.string.label_media_source_web_novel
        "LIVE_ACTION" -> R.string.label_media_source_live_action
        "GAME" -> R.string.label_media_source_game
        "COMIC" -> R.string.label_media_source_comic
        "MULTIMEDIA_PROJECT" -> R.string.label_media_source_multimedia_project
        "PICTURE_BOOK" -> R.string.label_media_source_picture_book
        else -> null
    }

    @StringRes
    fun mediaListStatus(value: String?): Int? = when (value) {
        "CURRENT" -> R.string.media_list_status_current
        "PLANNING" -> R.string.media_list_status_planning
        "COMPLETED" -> R.string.media_list_status_completed
        "DROPPED" -> R.string.media_list_status_dropped
        "PAUSED" -> R.string.media_list_status_paused
        "REPEATING" -> R.string.media_list_status_repeating
        else -> null
    }

    @StringRes
    fun characterRole(value: String?): Int? = when (value) {
        "MAIN" -> R.string.label_character_role_main
        "SUPPORTING" -> R.string.label_character_role_supporting
        "BACKGROUND" -> R.string.label_character_role_background
        else -> null
    }

    @StringRes
    fun staffLanguage(value: String?): Int? = when (value) {
        "JAPANESE" -> R.string.label_staff_language_japanese
        "ENGLISH" -> R.string.label_staff_language_english
        "KOREAN" -> R.string.label_staff_language_korean
        "FRENCH" -> R.string.label_staff_language_french
        "GERMAN" -> R.string.label_staff_language_german
        "HEBREW" -> R.string.label_staff_language_hebrew
        "HUNGARIAN" -> R.string.label_staff_language_hungarian
        "ITALIAN" -> R.string.label_staff_language_italian
        "PORTUGUESE" -> R.string.label_staff_language_portuguese
        "SPANISH" -> R.string.label_staff_language_spanish
        else -> null
    }

    @StringRes
    fun mediaRelation(value: String?): Int? = when (value) {
        "ADAPTATION" -> R.string.label_media_relation_adaptation
        "ALTERNATIVE" -> R.string.label_media_relation_alternative
        "CHARACTER" -> R.string.label_media_relation_character
        "COMPILATION" -> R.string.label_media_relation_compilation
        "CONTAINS" -> R.string.label_media_relation_contains
        "OTHER" -> R.string.label_media_relation_other
        "PARENT" -> R.string.label_media_relation_parent
        "PREQUEL" -> R.string.label_media_relation_prequel
        "SEQUEL" -> R.string.label_media_relation_sequel
        "SIDE_STORY" -> R.string.label_media_relation_side_story
        "SOURCE" -> R.string.label_media_relation_source
        "SPIN_OFF" -> R.string.label_media_relation_spin_off
        "SUMMARY" -> R.string.label_media_relation_summary
        else -> null
    }

    /** Direction is displayed by the existing separate ascending/descending control. */
    @StringRes
    fun sort(value: String?): Int? = when (value?.removeSuffix("_DESC")) {
        "ID" -> R.string.label_sort_id
        "MEDIA_ID" -> R.string.label_sort_media_id
        "TITLE" -> R.string.label_sort_title
        "TITLE_ROMAJI" -> R.string.label_sort_title_romaji
        "TITLE_ENGLISH" -> R.string.label_sort_title_english
        "TITLE_NATIVE" -> R.string.label_sort_title_native
        "TYPE" -> R.string.label_sort_type
        "FORMAT" -> R.string.label_sort_format
        "START_DATE", "STARTED_ON" -> R.string.dialog_title_started_at
        "END_DATE" -> R.string.label_sort_end_date
        "FINISHED_ON" -> R.string.dialog_title_completed_at
        "SCORE" -> R.string.title_score
        "POPULARITY" -> R.string.label_sort_popularity
        "TRENDING" -> R.string.label_sort_trending
        "EPISODES" -> R.string.dialog_title_episodes
        "DURATION" -> R.string.label_sort_duration
        "STATUS" -> R.string.menu_title_status
        "CHAPTERS" -> R.string.chapters
        "VOLUMES" -> R.string.label_sort_volumes
        "PROGRESS" -> R.string.section_progress
        "PROGRESS_VOLUMES" -> R.string.label_sort_volume_progress
        "REPEAT" -> R.string.label_sort_repeat_count
        "PRIORITY" -> R.string.label_sort_priority
        "ADDED_TIME" -> R.string.label_sort_added_time
        "UPDATED_TIME", "UPDATED_AT" -> R.string.label_sort_updated_at
        "RATING" -> R.string.label_sort_rating
        "CREATED_AT" -> R.string.label_sort_created_at
        "FAVOURITES" -> R.string.favourites
        "SEARCH_MATCH" -> R.string.label_sort_search_match
        "ROLE" -> R.string.label_sort_role
        "LANGUAGE" -> R.string.label_sort_language
        "DATE" -> R.string.label_sort_date
        "TIME" -> R.string.label_sort_time
        "EPISODE" -> R.string.label_sort_episode
        else -> null
    }
}
