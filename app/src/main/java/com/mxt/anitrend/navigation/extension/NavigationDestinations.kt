// Route extensions intentionally remain centralized so callers share one navigation contract.
@file:Suppress("TooManyFunctions")

package com.mxt.anitrend.navigation.extension

import androidx.navigation.NavController
import androidx.navigation.NavOptions
import android.os.Bundle
import com.mxt.anitrend.R
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.mxt.anitrend.navigation.model.CommentScreenParam
import com.mxt.anitrend.navigation.model.CharacterScreenParam
import com.mxt.anitrend.navigation.model.MediaScreenParam
import com.mxt.anitrend.navigation.model.StudioScreenParam
import com.mxt.anitrend.navigation.model.StaffScreenParam
import com.mxt.anitrend.navigation.model.UserScreenParam
import com.mxt.anitrend.navigation.model.SettingsCategoryScreenParam
import com.mxt.anitrend.view.fragment.settings.SettingsCategoryRegistry
import com.mxt.anitrend.view.fragment.list.MediaListFragment
import com.mxt.anitrend.view.fragment.list.MediaListOrigin
import com.mxt.anitrend.view.fragment.list.WatchListFragment

/**
 * Canonical UI-layer routes for destinations already migrated to the root host.
 *
 * These extensions deliberately remain on [NavController]'s UI boundary. They
 * are not available to ViewModels, repositories, stores, adapters, or custom
 * views.
 */
fun NavController.navigateToAbout() {
    navigate(R.id.action_global_aboutFragment, null, destinationOptions())
}

/** Opens the application changelog destination. */
fun NavController.navigateToChangelog() {
    navigate(R.id.action_global_changelogFragment, null, destinationOptions())
}

/** Opens the application logging destination. */
fun NavController.navigateToLogging() {
    navigate(R.id.action_global_loggingFragment, null, destinationOptions())
}

/** Opens the settings hub destination. */
fun NavController.navigateToSettings() {
    navigate(R.id.action_global_settingsHubFragment, null, destinationOptions())
}

/** Opens one canonical settings destination, normalizing historical category arguments. */
fun NavController.navigateToSettingsCategory(categoryId: String) {
    val canonicalId = SettingsCategoryRegistry.normalizeCategoryId(categoryId)
        ?: return navigateToSettings()
    when (canonicalId) {
        SettingsCategoryRegistry.ANILIST -> navigate(
            R.id.action_global_accountSettingsFragment,
            null,
            destinationOptions(),
        )

        SettingsCategoryRegistry.APPEARANCE -> navigate(
            R.id.action_global_appearanceSettingsFragment,
            null,
            destinationOptions(),
        )

        SettingsCategoryRegistry.ABOUT -> navigateToAbout()
        else -> navigate(
            R.id.action_global_settingsCategoryFragment,
            SettingsCategoryScreenParam(categoryId = canonicalId).asBundle(),
            destinationOptions(),
        )
    }
}

/** Opens privacy controls directly, including from the first-run settings ingress. */
fun NavController.navigateToPrivacySettings() {
    navigateToSettingsCategory(SettingsCategoryRegistry.PRIVACY)
}

/** Opens the notifications destination. */
fun NavController.navigateToNotifications() {
    navigate(R.id.action_global_notificationFragment, null, destinationOptions())
}

/** Opens the messages destination. */
fun NavController.navigateToMessages() {
    navigate(R.id.action_global_messageFragment, null, destinationOptions())
}

/** Opens shared content with the supplied destination arguments. */
fun NavController.navigateToSharedContent(arguments: Bundle = Bundle.EMPTY) {
    navigate(R.id.action_global_sharedContentFragment, arguments, destinationOptions())
}

/** Opens a comment destination for [param]. */
fun NavController.navigateToComment(param: CommentScreenParam) {
    navigate(R.id.action_global_commentFragment, param.asBundle(), destinationOptions())
}

/** Opens a studio destination for [param]. */
fun NavController.navigateToStudio(param: StudioScreenParam) {
    navigate(R.id.action_global_studioFragment, param.asBundle(), destinationOptions())
}

/** Opens a character destination for [param]. */
fun NavController.navigateToCharacter(param: CharacterScreenParam) {
    navigate(R.id.action_global_characterFragment, param.asBundle(), destinationOptions())
}

/** Opens a staff destination for [param]. */
fun NavController.navigateToStaff(param: StaffScreenParam) {
    navigate(R.id.action_global_staffFragment, param.asBundle(), destinationOptions())
}

/** Pushes a distinct user visit, ignoring only the same consecutive lookup identity. */
fun NavController.navigateToProfile(param: UserScreenParam) {
    if (currentDestination?.id == R.id.profileFragment) {
        val current = currentBackStackEntry?.arguments?.screenParam<UserScreenParam>()
        val sameUser = if (param.userId > 0L) {
            current?.userId == param.userId
        } else {
            current != null &&
                current.userId <= 0L &&
                !param.initialName.isNullOrBlank() &&
                current.initialName == param.initialName
        }
        if (sameUser) return
    }
    // Different users must push; destination-level single-top would replace their caller.
    navigate(
        R.id.action_global_profileFragment,
        param.asBundle().apply {
            putLong(com.mxt.anitrend.util.KeyUtil.arg_id, param.userId)
            param.initialName?.let { putString(com.mxt.anitrend.util.KeyUtil.arg_userName, it) }
        },
    )
}

/** Pushes a distinct media visit; presentation hints do not change stable identity. */
fun NavController.navigateToMedia(param: MediaScreenParam) {
    if (
        param.mediaId > 0L &&
        currentDestination?.id == R.id.mediaFragment &&
        currentBackStackEntry?.arguments?.screenParam<MediaScreenParam>()?.mediaId == param.mediaId
    ) {
        return
    }
    navigate(
        R.id.action_global_mediaFragment,
        param.asBundle().apply {
            putLong(com.mxt.anitrend.util.KeyUtil.arg_id, param.mediaId)
            param.mediaType?.let { putString(com.mxt.anitrend.util.KeyUtil.arg_mediaType, it) }
        },
    )
}

/**
 * Pushes the requested owner and media type with a PUSHED origin (NFR-002).
 * Restoration is disabled because saved drawer entries carry different owner,
 * type and origin arguments. The immediate caller remains on the active stack.
 */
fun NavController.navigateToMediaList(
    param: UserScreenParam,
    mediaType: String? = null,
) {
    navigate(
        R.id.action_global_mediaListFragment,
        mediaListArguments(param, mediaType, MediaListOrigin.PUSHED),
        NavOptions.Builder()
            .setLaunchSingleTop(true)
            .setRestoreState(false)
            .build(),
    )
}

/**
 * Drawer My Anime/My Manga route (NFR-007). Uses the root media-list options so
 * the selected [mediaType] is always applied instead of a restored stale entry;
 * see [navigateToMediaList].
 */
fun NavController.navigateToRootMediaList(
    param: UserScreenParam,
    mediaType: String? = null,
) {
    navigate(
        R.id.action_global_mediaListFragment,
        mediaListArguments(param, mediaType, MediaListOrigin.ROOT),
        rootDestinationOptions(restoreState = false),
    )
}

private fun mediaListArguments(
    param: UserScreenParam,
    mediaType: String?,
    origin: MediaListOrigin,
): Bundle = param.asBundle().apply {
    putLong(com.mxt.anitrend.util.KeyUtil.arg_id, param.userId)
    param.initialName?.let { putString(com.mxt.anitrend.util.KeyUtil.arg_userName, it) }
    mediaType?.let { putString(com.mxt.anitrend.util.KeyUtil.arg_mediaType, it) }
    putString(MediaListFragment.ARG_MEDIA_LIST_ORIGIN, origin.name)
    putBoolean(MediaListFragment.ARG_UNIFIED_DESTINATION, true)
}

/** Opens the favourites destination for [param]. */
fun NavController.navigateToFavourites(param: UserScreenParam) {
    navigate(
        R.id.action_global_favouriteFragment,
        param.asBundle().apply {
            putLong(com.mxt.anitrend.util.KeyUtil.arg_id, param.userId)
            param.initialName?.let { putString(com.mxt.anitrend.util.KeyUtil.arg_userName, it) }
        },
        destinationOptions(),
    )
}

/** Opens search results for [query]. */
fun NavController.navigateToSearch(query: String?) {
    navigate(
        R.id.action_global_searchFragment,
        Bundle().apply { query?.let { putString(com.mxt.anitrend.util.KeyUtil.arg_search, it) } },
        destinationOptions(),
    )
}

/** Opens the feed root destination. */
fun NavController.navigateToFeed() {
    navigate(R.id.action_global_feedFragment, null, rootDestinationOptions())
}

/** Opens the anime root destination. */
fun NavController.navigateToAnime() {
    navigate(R.id.action_global_animeFragment, null, rootDestinationOptions())
}

/** Opens the manga root destination. */
fun NavController.navigateToManga() {
    navigate(R.id.action_global_mangaFragment, null, rootDestinationOptions())
}

/** Opens the airing root destination. */
fun NavController.navigateToAiring() {
    navigate(R.id.action_global_airingFragment, null, rootDestinationOptions())
}

/** Opens the hub root destination. */
fun NavController.navigateToHub() {
    navigate(R.id.action_global_hubFragment, null, rootDestinationOptions())
}

/** Opens the watch list destination with its feed and popularity state. */
fun NavController.navigateToWatchList(popular: Boolean) {
    navigate(
        R.id.action_global_watchListFragment,
        Bundle().apply {
            putBoolean(WatchListFragment.ARG_FEED_ROUTE, true)
            putBoolean(com.mxt.anitrend.util.KeyUtil.arg_popular, popular)
        },
        NavOptions.Builder()
            .setLaunchSingleTop(true)
            .setRestoreState(true)
            .build(),
    )
}

/** Opens the reviews root destination. */
fun NavController.navigateToReviews() {
    navigate(R.id.action_global_reviewFragment, null, rootDestinationOptions())
}

/** Opens the trending root destination. */
fun NavController.navigateToTrending() {
    navigate(R.id.action_global_trendingFragment, null, rootDestinationOptions())
}

/** Opens a character destination from a fragment for [param]. */
fun Fragment.navigateToCharacter(param: CharacterScreenParam) {
    findNavController().navigateToCharacter(param)
}

/** Opens a comment destination from a fragment for [param]. */
fun Fragment.navigateToComment(param: CommentScreenParam) {
    findNavController().navigateToComment(param)
}

/** Opens a studio destination from a fragment for [param]. */
fun Fragment.navigateToStudio(param: StudioScreenParam) {
    findNavController().navigateToStudio(param)
}

/** Opens a staff destination from a fragment for [param]. */
fun Fragment.navigateToStaff(param: StaffScreenParam) {
    findNavController().navigateToStaff(param)
}

/** Opens a profile destination from a fragment for [param]. */
fun Fragment.navigateToProfile(param: UserScreenParam) {
    findNavController().navigateToProfile(param)
}

/** Opens a media destination from a fragment for [param]. */
fun Fragment.navigateToMedia(param: MediaScreenParam) {
    findNavController().navigateToMedia(param)
}

/** Opens the favourites destination from a fragment for [param]. */
fun Fragment.navigateToFavourites(param: UserScreenParam) {
    findNavController().navigateToFavourites(param)
}

/** Opens search results from a fragment for [query]. */
fun Fragment.navigateToSearch(query: String?) {
    findNavController().navigateToSearch(query)
}

/** Opens the media browse destination with the supplied [arguments]. */
fun NavController.navigateToMediaBrowse(arguments: Bundle) {
    navigate(R.id.action_global_mediaBrowseFragment, arguments, destinationOptions())
}

private fun destinationOptions(): NavOptions = NavOptions.Builder()
    .setLaunchSingleTop(true)
    .setRestoreState(true)
    .build()

/**
 * Save each complete user root above the permanent initial Fragment. A real
 * root's first pushed child must never become another root's restoration alias.
 */
@Suppress("CommentOverPrivateFunction") // The save scope protects independent drawer stacks.
private fun rootDestinationOptions(restoreState: Boolean = true): NavOptions =
    NavOptions.Builder()
        .setLaunchSingleTop(true)
        .setRestoreState(restoreState)
        .setPopUpTo(R.id.navigationAnchorFragment, false, true)
        .build()
