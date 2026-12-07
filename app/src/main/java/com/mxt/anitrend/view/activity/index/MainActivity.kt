package com.mxt.anitrend.view.activity.index

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.IdRes
import androidx.annotation.AttrRes
import androidx.annotation.StringRes
import androidx.annotation.VisibleForTesting
import androidx.activity.addCallback
import androidx.compose.material3.SnackbarDuration
import androidx.appcompat.app.ActionBarDrawerToggle
import androidx.appcompat.view.ContextThemeWrapper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.net.toUri
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.view.MenuItemCompat
import androidx.core.view.GravityCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.NavHostFragment
import com.mxt.anitrend.R
import com.mxt.anitrend.analytics.contract.ISupportAnalytics
import com.mxt.anitrend.base.custom.activity.checkUpdate
import com.mxt.anitrend.base.custom.activity.launchUpdateWorker
import com.mxt.anitrend.base.custom.async.WebTokenRequest
import com.mxt.anitrend.base.custom.sheet.BottomSheetBase
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.navigation.MainNavigationDrawer
import com.mxt.anitrend.ui.navigation.MainNavigationDrawerState
import com.mxt.anitrend.ui.profile.AvatarIndicatorState
import com.mxt.anitrend.base.custom.view.search.MaterialSearchView
import com.mxt.anitrend.base.interfaces.event.BottomSheetChoice
import com.mxt.anitrend.base.interfaces.event.ISearchDelegate
import com.mxt.anitrend.databinding.ActivityMainBinding
import com.mxt.anitrend.extension.LAZY_MODE_UNSAFE
import com.mxt.anitrend.extension.koinOf
import com.mxt.anitrend.navigation.extension.NavigationArgs
import com.mxt.anitrend.navigation.extension.navigateToAbout
import com.mxt.anitrend.navigation.extension.navigateToChangelog
import com.mxt.anitrend.navigation.extension.navigateToSettingsCategory
import com.mxt.anitrend.navigation.extension.navigateToComment
import com.mxt.anitrend.navigation.extension.navigateToCharacter
import com.mxt.anitrend.navigation.extension.navigateToLogging
import com.mxt.anitrend.navigation.extension.navigateToMediaBrowse
import com.mxt.anitrend.navigation.extension.navigateToMedia
import com.mxt.anitrend.navigation.extension.navigateToMessages
import com.mxt.anitrend.navigation.extension.navigateToNotifications
import com.mxt.anitrend.navigation.extension.navigateToProfile
import com.mxt.anitrend.navigation.extension.navigateToMediaList
import com.mxt.anitrend.navigation.extension.navigateToRootMediaList
import com.mxt.anitrend.navigation.extension.navigateToFavourites
import com.mxt.anitrend.navigation.extension.navigateToAnime
import com.mxt.anitrend.navigation.extension.navigateToAiring
import com.mxt.anitrend.navigation.extension.navigateToHub
import com.mxt.anitrend.navigation.extension.navigateToFeed
import com.mxt.anitrend.navigation.extension.navigateToManga
import com.mxt.anitrend.navigation.extension.navigateToReviews
import com.mxt.anitrend.navigation.extension.navigateToSearch
import com.mxt.anitrend.navigation.extension.navigateToSettings
import com.mxt.anitrend.navigation.extension.navigateToSharedContent
import com.mxt.anitrend.navigation.extension.navigateToStudio
import com.mxt.anitrend.navigation.extension.navigateToStaff
import com.mxt.anitrend.navigation.extension.navigateToTrending
import com.mxt.anitrend.navigation.extension.screenParam
import com.mxt.anitrend.navigation.model.CommentScreenParam
import com.mxt.anitrend.navigation.model.CharacterScreenParam
import com.mxt.anitrend.navigation.model.MediaScreenParam
import com.mxt.anitrend.navigation.model.StudioScreenParam
import com.mxt.anitrend.navigation.model.StaffScreenParam
import com.mxt.anitrend.navigation.model.UserScreenParam
import com.mxt.anitrend.util.IntentBundleUtil
import com.mxt.anitrend.util.KeyUtil

import com.mxt.anitrend.util.date.DateUtil
import com.mxt.anitrend.util.media.MediaActionUtil
import com.mxt.anitrend.view.activity.CommonActivity
import com.mxt.anitrend.view.activity.base.WelcomeActivity
import com.mxt.anitrend.view.fragment.detail.SharedContentFragment
import com.mxt.anitrend.view.fragment.list.MediaBrowseFragment
import com.mxt.anitrend.view.fragment.list.MediaLatestList
import com.mxt.anitrend.view.fragment.list.MediaListFragment
import com.mxt.anitrend.view.fragment.list.MediaListOrigin
import com.mxt.anitrend.view.fragment.list.WatchListFragment
import com.mxt.anitrend.view.sheet.BottomSheetMessage
import com.mxt.anitrend.viewmodel.MainViewModel
import kotlinx.coroutines.launch
import org.koin.androidx.viewmodel.ext.android.viewModel
import timber.log.Timber

/**
 * Created by max on 2017/10/04.
 * Base main_menu activity to show case template
 */

class MainActivity : CommonActivity() {
    private lateinit var binding: ActivityMainBinding
    private var drawerState by mutableStateOf(MainNavigationDrawerState())

    // --- Fields carried over from ActivityBase shell ---
    private var mediaActionUtil: MediaActionUtil? = null

    /** @see ActivityBase.showBottomSheet */
    internal var mBottomSheet: BottomSheetBase<*>? = null

    private val mToolbar by lazy(LazyThreadSafetyMode.NONE) {
        binding.appBarMain.customToolbar.toolbar
    }
    private val mDrawerLayout by lazy(LazyThreadSafetyMode.NONE) {
        binding.drawerLayout
    }
    private var toolbarTheme: String? = null
    private var toolbarActionTint: ColorStateList? = null

    private val navController
        get() = (supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment).navController

    private val mDrawerToggle by lazy(LAZY_MODE_UNSAFE) {
        ActionBarDrawerToggle(
            this@MainActivity,
            mDrawerLayout,
            mToolbar,
            R.string.navigation_drawer_open,
            R.string.navigation_drawer_close,
        )
    }

    private var searchView: MaterialSearchView? = null
    private var isClosing = false

    @IdRes
    private var redirectShortcut: Int = 0

    @get:IdRes
    private var selectedItem: Int
        get() = drawerState.selectedItemId
        set(value) {
            drawerState = drawerState.copy(selectedItemId = value)
        }

    @StringRes
    private var selectedTitle: Int = 0

    /**
     * A cold single-route ingress owns one Navigation back-stack entry (NFR-003).
     * Intervening screens pop normally; Back at the owning entry finishes its task.
     * Explicit root selection ends ownership even if its saved entry later restores.
     * Profile -> MediaList ingress is an internal chain, and warm delivery has an
     * existing caller, so neither arms this boundary.
     */
    @Suppress("CommentOverPrivateProperty")
    private var externalEntryBackStackId: String? = null
    private var firstRunRedirected = false
    private var onboardingPrivacy = false
    private var initialIngressConsumed = false

    private val mainViewModel: MainViewModel by viewModel()

    /** Opens the comment destination for [param]. */
    fun navigateToComment(param: CommentScreenParam) {
        navController.navigateToComment(param)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val isFreshInstall = settings.isFreshInstall
        val restoredPrivacy = savedInstanceState?.getBoolean(KEY_ONBOARDING_PRIVACY) == true
        val route = if (restoredPrivacy) ROUTE_SETTINGS else intent.getStringExtra(EXTRA_ROUTE)
        val categoryId = if (restoredPrivacy) {
            com.mxt.anitrend.view.fragment.settings.SettingsCategoryRegistry.PRIVACY
        } else {
            intent.getStringExtra(com.mxt.anitrend.view.fragment.settings.SettingsCategoryRegistry.ARG_CATEGORY_ID)
        }
        val privacySettingsAvailable = isFreshInstall &&
            route == ROUTE_SETTINGS &&
            categoryId == com.mxt.anitrend.view.fragment.settings.SettingsCategoryRegistry.PRIVACY &&
            com.google.firebase.FirebaseApp.getApps(applicationContext).isNotEmpty()
        onboardingPrivacy = privacySettingsAvailable
        if (
            shouldRedirectFreshInstallToOnboarding(
                isFreshInstall = isFreshInstall,
                route = route,
                categoryId = categoryId,
                privacySettingsAvailable = privacySettingsAvailable,
            )
        ) {
            firstRunRedirected = true
            val welcomeIntent = PendingLaunchIntent.fromIntent(intent).toEnvelopeIntent(this, WelcomeActivity::class.java)
            startActivity(welcomeIntent)
            finish()
            return
        }
        if (savedInstanceState == null) {
            redirectShortcut = fromIntent(intent)
            initialIngressConsumed = false
        } else {
            redirectShortcut = savedInstanceState.getInt(KeyUtil.arg_redirect)
            selectedItem = savedInstanceState.getInt(KeyUtil.key_navigation_selected)
            selectedTitle = savedInstanceState.getInt(KeyUtil.key_navigation_title)
            externalEntryBackStackId = savedInstanceState.getString(KEY_EXTERNAL_ENTRY_BACK_STACK_ID)
            initialIngressConsumed = savedInstanceState.getBoolean(KEY_INITIAL_INGRESS_CONSUMED, true)
        }
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        if (onboardingPrivacy) {
            mDrawerLayout.setDrawerLockMode(androidx.drawerlayout.widget.DrawerLayout.LOCK_MODE_LOCKED_CLOSED)
        }
        drawerState = drawerState.copy(
            showUpdateAction = resources.getBoolean(R.bool.display_update_channel_pref),
        )
        binding.navComposeView.apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                    MainNavigationDrawer(
                        state = drawerState,
                        onItemClick = ::onDrawerItemSelected,
                        onHeaderClick = ::onDrawerHeaderClicked,
                        onAvatarClick = ::onAvatarClicked,
                    )
                }
            }
        }
        setSupportActionBar(mToolbar)
        mDrawerToggle.setToolbarNavigationClickListener { onBackPressedDispatcher.onBackPressed() }
        navController.addOnDestinationChangedListener { _, _, _ ->
            searchView?.closeSearch()
            applyCurrentDestinationChrome()
            invalidateOptionsMenu()
        }
        searchView = binding.appBarMain.customToolbar.searchView
        applyToolbarChrome(toolbarTheme ?: settings.theme)
        onBackPressedDispatcher.addCallback(this) {
            handleBackNavigation()
        }
        val searchDelegate = object : ISearchDelegate {
            override fun onQueryChanged(query: String?) {
                applySearchToCurrentList(query)
            }

            override fun onSearchSubmitted(query: String?) {
                if (!query.isNullOrEmpty()) {
                    navController.navigateToSearch(query)
                } else {
                    Toast.makeText(this@MainActivity, R.string.text_search_empty, Toast.LENGTH_SHORT).show()
                }
            }

            override fun onSearchClosed() {
                applySearchToCurrentList(null)
            }
        }
        searchView?.apply {
            setOnQueryTextListener(object : MaterialSearchView.OnQueryTextListener {
                override fun onQueryTextSubmit(query: String?): Boolean {
                    searchDelegate.onSearchSubmitted(query)
                    return true
                }
                override fun onQueryTextChange(newText: String?): Boolean {
                    searchDelegate.onQueryChanged(newText)
                    return false
                }
            })
            setOnSearchViewListener(object : MaterialSearchView.SearchViewListener {
                override fun onSearchViewShown() {
                    searchDelegate.onSearchShown()
                }
                override fun onSearchViewClosed() {
                    searchDelegate.onSearchClosed()
                }
            })
        }
        if (navController.currentDestination?.id == R.id.navigationAnchorFragment) {
            initializeSelectedItem()
            if (rootDestinationId(selectedItem) == null) navController.navigateToAnime()
            onNavigate(selectedItem)
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                mainViewModel.state.collect { state ->
                    when (state) {
                        is MainViewModel.UiState.Loading -> Unit
                        is MainViewModel.UiState.Success -> {
                            updateUI()
                        }
                        is MainViewModel.UiState.Error -> {
                            Timber.e(state.message, "MainViewModel current user fetch failed")
                            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                                showSnackbarMessage(
                                    "${getString(R.string.text_error_request)}: ${state.message}",
                                    SnackbarDuration.Long,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        if (firstRunRedirected) return
        onActivityReady()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        initialIngressConsumed = true
        // Warm delivery: singleTop routes the intent to the existing task, so
        // this is never a cold task-root ingress and must not arm the external
        // finish semantics (NFR-003). The task already has a prior destination
        // beneath the delivered route, so back from the delivered destination
        // returns there instead of finishing the task. Only the onCreate entry
        // path evaluates resolveExternalEntry.
        dispatchExternalIntentRoute(intent)
        externalEntryBackStackId = null
    }

    @Suppress("ComplexCondition") // Destinations supporting toolbar search remain explicit.
    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        if (navController.currentDestination?.id == R.id.animeFragment ||
            navController.currentDestination?.id == R.id.mangaFragment ||
            navController.currentDestination?.id == R.id.mediaListFragment ||
            navController.currentDestination?.id == R.id.watchListFragment ||
            navController.currentDestination?.id == R.id.airingFragment ||
            navController.currentDestination?.id == R.id.hubFragment ||
            navController.currentDestination?.id == R.id.feedFragment ||
            navController.currentDestination?.id == R.id.reviewFragment ||
            navController.currentDestination?.id == R.id.trendingFragment
        ) {
            menuInflater.inflate(R.menu.main_menu, menu)
            val searchItem = menu.findItem(R.id.action_search)
            searchView?.setMenuItem(searchItem)
        }
        return super.onCreateOptionsMenu(menu)
    }
    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        val prepared = super.onPrepareOptionsMenu(menu)
        val context = toolbarThemeContext(toolbarTheme ?: settings.theme)
        ContextCompat.getColorStateList(context, R.color.toolbar_action_tint)?.let { tint ->
            applyMenuIconTint(menu, tint)
        }
        return prepared
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        val intent: Intent
        when (item.itemId) {
            R.id.action_support -> {
                intent = Intent(Intent.ACTION_VIEW, getString(R.string.patreon).toUri())
                startActivity(intent)
                return true
            }
            R.id.action_about -> {
                navController.navigateToAbout()
                return true
            }
            R.id.action_share_app -> {
                intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, getString(R.string.campaign_link))
                }
                startActivity(Intent.createChooser(intent, getString(R.string.abc_shareactionprovider_share_with)))
                return true
            }
            R.id.action_settings -> {
                navController.navigateToSettings()
                return true
            }
            R.id.action_discord -> {
                val invite = getString(R.string.link_anitrend_discord)
                intent = Intent(Intent.ACTION_VIEW, invite.toUri())
                startActivity(intent)
                return true
            }
            R.id.action_report -> {
                navController.navigateToLogging()
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    /**
     * Make decisions, check for permissions or fire background threads from this method
     * N.B. Must be called after onPostCreate
     */
    fun onActivityReady() {
        if (firstRunRedirected) return
        initializeSelectedItem()
        // A restored NavController already owns its root and native search state.
        if (!initialIngressConsumed) {
            val controller = navController
            initialIngressConsumed = true
            val isExternalEntry = resolveExternalEntry(isTaskRoot, intent.action, intent.data != null)
            val dispatchCount = dispatchExternalIntentRoute(intent)
            externalEntryBackStackId = if (externalEntryAfterDispatch(isExternalEntry, dispatchCount)) {
                controller.currentBackStackEntry?.id
            } else {
                null
            }
        }
        makeRequest()
        requestCurrentUser()
    }

    private fun initializeSelectedItem() {
        if (selectedItem != 0) return
        selectedItem = when {
            redirectShortcut != 0 -> redirectShortcut
            settings.isAuthenticated -> getNavigationItem()
            else -> R.id.nav_anime
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(KeyUtil.arg_redirect, redirectShortcut)
        outState.putString(KEY_EXTERNAL_ENTRY_BACK_STACK_ID, externalEntryBackStackId)
        outState.putBoolean(KEY_INITIAL_INGRESS_CONSUMED, initialIngressConsumed)
        outState.putBoolean(KEY_ONBOARDING_PRIVACY, onboardingPrivacy)
        outState.putInt(KeyUtil.key_navigation_selected, selectedItem)
        outState.putInt(KeyUtil.key_navigation_title, selectedTitle)
        val text = searchView?.findViewById<TextView>(R.id.searchTextView)?.text
        if (!text.isNullOrEmpty()) {
            outState.putCharSequence(KEY_SEARCH_VIEW_QUERY, text)
        }
        super.onSaveInstanceState(outState)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        if (savedInstanceState.containsKey(KEY_SEARCH_VIEW_QUERY)) {
            searchView?.setQuery(savedInstanceState.getCharSequence(KEY_SEARCH_VIEW_QUERY).toString(), false)
        }
    }

    private fun handleBackNavigation() {
        if (!isTopLevelDestination(navController.currentDestination?.id)) {
            navigateBackFromDestination()
            return
        }
        if (dismissDrawerOrSearch()) return
        if (!isClosing) {
            Toast.makeText(this, R.string.text_confirm_exit, Toast.LENGTH_SHORT).show()
            isClosing = true
            return
        }
        // The NavController's OnBackPressedDispatcher callback pops the nav
        // stack instead of finishing, so the exit-confirm completes with an
        // explicit finish: a drawer root media list sits above the start
        // destination, and the second back press still has to exit the task.
        finish()
    }

    private fun navigateBackFromDestination() {
        if (dismissDrawerOrSearch()) return
        if (onboardingPrivacy) {
            finish()
            return
        }
        val controller = navController
        val externalEntryId = externalEntryBackStackId
        if (externalEntryId != null && controller.currentBackStackEntry?.id == externalEntryId) {
            finish()
        } else {
            controller.navigateUp()
        }
    }

    private fun dismissDrawerOrSearch(): Boolean {
        if (mDrawerLayout.isDrawerOpen(GravityCompat.START)) {
            mDrawerLayout.closeDrawer(GravityCompat.START)
            return true
        }
        if (searchView?.isSearchOpen == true) {
            searchView?.closeSearch()
            return true
        }
        return false
    }

    private fun isTopLevelDestination(@IdRes destinationId: Int?): Boolean = when (destinationId) {
        R.id.animeFragment,
        R.id.mangaFragment,
        R.id.airingFragment,
        R.id.hubFragment,
        R.id.feedFragment,
        R.id.reviewFragment,
        R.id.trendingFragment,
        -> true
        // NFR-002: the media list is top-level only for the root drawer
        // producer; pushed producers keep caller-back semantics.
        R.id.mediaListFragment -> isCurrentDestinationRootMediaList()
        else -> false
    }

    /**
     * NFR-002: reads the explicit route-origin contract from the current
     * destination arguments. The legacy ARG_UNIFIED_DESTINATION flag is not the
     * origin contract: it is written for root and pushed routes alike and
     * cannot distinguish them.
     */
    @Suppress("CommentOverPrivateFunction") // The NFR-002 route-origin contract is materially useful here.
    private fun isCurrentDestinationRootMediaList(): Boolean = NavigationArgs.resolveMediaListOrigin(
        navController.currentBackStackEntry?.arguments?.getString(MediaListFragment.ARG_MEDIA_LIST_ORIGIN),
    ) == MediaListOrigin.ROOT

    override fun onPause() {
        super.onPause()
        mediaActionUtil?.onPause(null)
        mDrawerLayout.removeDrawerListener(mDrawerToggle)
    }
    override fun onUiThemeChanged(theme: String) {
        super.onUiThemeChanged(theme)
        toolbarTheme = theme
        if (::binding.isInitialized) {
            mDrawerLayout.setStatusBarBackgroundColor(
                themeColor(toolbarThemeContext(theme), android.R.attr.colorPrimaryDark),
            )
            applyToolbarChrome(theme)
        }
    }

    private fun applyToolbarChrome(theme: String) {
        val context = toolbarThemeContext(theme)
        val tint = ContextCompat.getColorStateList(context, R.color.toolbar_action_tint) ?: return
        toolbarActionTint = tint
        val surface = themeColor(context, com.google.android.material.R.attr.colorSurface)
        val onSurface = themeColor(context, com.google.android.material.R.attr.colorOnSurface)
        mDrawerToggle.drawerArrowDrawable.color = onSurface
        val onSurfaceVariant = themeColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant)

        mToolbar.setPopupTheme(toolbarPopupThemeResource(theme))
        mToolbar.setBackgroundColor(surface)
        mToolbar.setTitleTextColor(onSurface)
        mToolbar.setSubtitleTextColor(onSurfaceVariant)
        applyCurrentDestinationChrome()
        mToolbar.overflowIcon?.let { DrawableCompat.setTintList(it, tint) }
        searchView?.apply {
            setBackgroundColor(surface)
            setTextColor(onSurface)
            setHintTextColor(onSurfaceVariant)
            setBackIcon(ContextCompat.getDrawable(context, R.drawable.ic_msv_arrow_back))
            setSuggestionIcon(ContextCompat.getDrawable(context, R.drawable.ic_msv_suggestion))
            setSuggestionBackground(ColorDrawable(surface))
        }
    }

    private fun applyCurrentDestinationChrome() {
        val destination = navController.currentDestination ?: return
        binding.appBarMain.customToolbar.root.isVisible = destination.id != R.id.sharedContentFragment
        val isTopLevel = isTopLevelDestination(destination.id)
        mToolbar.title = when {
            !isTopLevel -> null
            destination.id == R.id.mediaListFragment -> {
                when (navController.currentBackStackEntry?.arguments?.getString(KeyUtil.arg_mediaType)) {
                    KeyUtil.ANIME -> getString(R.string.title_anime_list)
                    KeyUtil.MANGA -> getString(R.string.title_manga_list)
                    else -> destination.label
                }
            }
            else -> destination.label
        }

        if (isTopLevel) {
            mDrawerToggle.isDrawerIndicatorEnabled = true
            mDrawerToggle.syncState()
        } else {
            mDrawerToggle.isDrawerIndicatorEnabled = false
            ContextCompat.getDrawable(this, R.drawable.ic_arrow_back_white_24dp)?.let { backIcon ->
                DrawableCompat.setAutoMirrored(backIcon, true)
                mToolbar.navigationIcon = backIcon
            }
            mToolbar.setNavigationContentDescription(R.string.Go_Back)
        }
        toolbarActionTint?.let { tint ->
            mToolbar.navigationIcon?.let { DrawableCompat.setTintList(it, tint) }
        }
    }

    private fun toolbarThemeContext(theme: String): ContextThemeWrapper = ContextThemeWrapper(
        this,
        when (theme) {
            KeyUtil.THEME_DARK -> R.style.DarkToolbarTheme
            KeyUtil.THEME_BLACK -> R.style.BlackToolbarTheme
            else -> R.style.LightToolbarTheme
        },
    )

    private fun toolbarPopupThemeResource(theme: String): Int = when (theme) {
        KeyUtil.THEME_DARK -> R.style.AniTrendToolbarPopupDark
        KeyUtil.THEME_BLACK -> R.style.AniTrendToolbarPopupBlack
        else -> R.style.AniTrendToolbarPopupLight
    }

    private fun themeColor(context: Context, @AttrRes attribute: Int): Int {
        val attributes = context.obtainStyledAttributes(intArrayOf(attribute))
        return try {
            attributes.getColor(0, Color.TRANSPARENT)
        } finally {
            attributes.recycle()
        }
    }

    private fun applyMenuIconTint(menu: Menu, tint: ColorStateList) {
        for (index in 0 until menu.size()) {
            val item = menu.getItem(index)
            if (item.icon != null) {
                MenuItemCompat.setIconTintList(item, tint)
            }
            item.subMenu?.let { applyMenuIconTint(it, tint) }
        }
    }

    /**
     * Dispatch onResume() to fragments.  Note that for better inter-operation
     * with older versions of the platform, at the point of this call the
     * fragments attached to the activity are *not* resumed.  This means
     * that in some cases the previous state may still be saved, not allowing
     * fragment transactions that modify the state.  To correctly interact
     * with fragments in their proper state, you should instead override
     * [.onResumeFragments].
     */
    override fun onResume() {
        super.onResume()
        mediaActionUtil?.onResume(null)
        mDrawerLayout.addDrawerListener(mDrawerToggle)
        // AppCompat restores toolbar state during recreation; destination policy must win last.
        applyCurrentDestinationChrome()
        updateUI()
        requestCurrentUser()
    }

    private fun onDrawerItemSelected(@IdRes menu: Int) {
        if (selectedItem != menu ||
            !isTopLevelDestination(navController.currentDestination?.id) ||
            rootDestinationId(menu) != navController.currentDestination?.id
        ) {
            onNavigate(menu)
        }
        if (menu != R.id.nav_sign_in) {
            mDrawerLayout.closeDrawer(GravityCompat.START)
        }
    }

    private fun rootDestinationId(@IdRes menu: Int): Int? = when (menu) {
        R.id.nav_home_feed -> R.id.feedFragment
        R.id.nav_anime -> R.id.animeFragment
        R.id.nav_manga -> R.id.mangaFragment
        R.id.nav_myanime, R.id.nav_mymanga -> R.id.mediaListFragment
        R.id.nav_airing -> R.id.airingFragment
        R.id.nav_hub -> R.id.hubFragment
        R.id.nav_reviews -> R.id.reviewFragment
        R.id.nav_trending -> R.id.trendingFragment
        else -> null
    }

    @Suppress("ComplexCondition") // Drawer item routing remains explicit and centralized.
    private fun onNavigate(
        @IdRes menu: Int,
    ) {
        if (rootDestinationId(menu) != null) {
            externalEntryBackStackId = null
            selectedItem = menu
            when (menu) {
                R.id.nav_home_feed -> navController.navigateToFeed()
                R.id.nav_anime -> navController.navigateToAnime()
                R.id.nav_manga -> navController.navigateToManga()
                R.id.nav_myanime -> navController.navigateToRootMediaList(
                    UserScreenParam(
                        userId = mainViewModel.currentUser()?.id ?: 0L,
                        initialName = mainViewModel.currentUser()?.name,
                    ),
                    KeyUtil.ANIME,
                )
                R.id.nav_mymanga -> navController.navigateToRootMediaList(
                    UserScreenParam(
                        userId = mainViewModel.currentUser()?.id ?: 0L,
                        initialName = mainViewModel.currentUser()?.name,
                    ),
                    KeyUtil.MANGA,
                )
                R.id.nav_airing -> navController.navigateToAiring()
                R.id.nav_hub -> navController.navigateToHub()
                R.id.nav_reviews -> navController.navigateToReviews()
                R.id.nav_trending -> navController.navigateToTrending()
            }
            return
        }
        when (menu) {
            R.id.nav_sign_in -> startActivity(Intent(this@MainActivity, LoginActivity::class.java))
            R.id.nav_sign_out -> {
                mBottomSheet =
                    BottomSheetMessage
                        .Builder()
                        .setText(R.string.drawer_signout_text)
                        .setTitle(R.string.drawer_signout_title)
                        .setPositiveText(R.string.Yes)
                        .setNegativeText(R.string.No)
                        .buildWithCallback(
                            object : BottomSheetChoice {
                                override fun onPositiveButton() {
                                    WebTokenRequest.invalidateInstance(applicationContext)
                                    val intent = Intent(this@MainActivity, SplashActivity::class.java)
                                    finish()
                                    startActivity(intent)
                                }

                                override fun onNegativeButton() {
                                }
                            },
                        )
                showBottomSheet()
            }
            R.id.nav_check_update -> checkUpdate()
            else -> { }
        }
    }

    private fun applySearchToCurrentList(query: String?) {
        val navHost = supportFragmentManager.findFragmentById(R.id.main_nav_host) as? NavHostFragment
        when (val fragment = navHost?.childFragmentManager?.primaryNavigationFragment) {
            is MediaBrowseFragment -> fragment.applySearchQuery(query)
            is MediaLatestList -> fragment.applySearchQuery(query)
            is MediaListFragment -> fragment.applySearchQuery(query)
            is WatchListFragment -> fragment.applySearchQuery(query)
        }
    }

    /**
     * Called for each of the requested permissions as they are granted
     *
     * @param permission the current permission granted
     */
    private fun onPermissionGranted(permission: String) {
        try {
            if (permission == Manifest.permission.WRITE_EXTERNAL_STORAGE) {
                onNavigate(R.id.nav_check_update)
            }
        } catch (e: Exception) {
            Timber.e(e)
        }
    }

    fun updateUI() {
        if (settings.isAuthenticated) {
            setupUserItems()
        } else {
            drawerState = drawerState.copy(
                isAuthenticated = false,
                headerTitle = null,
                bannerImageUrl = null,
            )
            renderAvatarIndicator(null, 0)
        }

        checkUpdatedVersion()
    }

    internal fun updateDrawerUpdateBadge(text: String) {
        drawerState = drawerState.copy(updateBadgeText = text)
    }

    fun makeRequest() {
        launchUpdateWorker()
    }

    private fun checkUpdatedVersion() {
        if (!onboardingPrivacy && settings.isUpdated) {
            navController.navigateToChangelog()
            settings.setUpdated()
        }
    }

    /**
     * Dispatches an ingress intent (deep link, share, or EXTRA_ROUTE shortcut)
     * into the nav graph. Returns the number of navigations dispatched: 0 when
     * nothing was dispatched, 1 for the initial ingress route, and 2 for an
     * ingress followed by internal navigation (the `/user/<name>/animelist`
     * chain). Callers use the count to keep external finish semantics through
     * the initial ingress route and clear them after a follow-up (NFR-003).
     */
    @Suppress("CommentOverPrivateFunction", "LongMethod") // Ingress routing is intentionally centralized.
    private fun dispatchExternalIntentRoute(intent: Intent): Int {
        IntentBundleUtil(intent).checkIntentData(this)
        if (intent.action == Intent.ACTION_SEND) {
            navController.navigateToSharedContent(SharedContentFragment.arguments(intent))
            intent.action = null
            return 1
        }
        return when (intent.getStringExtra(EXTRA_ROUTE)) {
            ROUTE_SETTINGS -> {
                intent.removeExtra(EXTRA_ROUTE)
                val category = intent.getStringExtra(com.mxt.anitrend.view.fragment.settings.SettingsCategoryRegistry.ARG_CATEGORY_ID)
                intent.removeExtra(com.mxt.anitrend.view.fragment.settings.SettingsCategoryRegistry.ARG_CATEGORY_ID)
                val canonicalCategory = com.mxt.anitrend.view.fragment.settings.SettingsCategoryRegistry.normalizeCategoryId(category)
                val aniListAvailable = settings.isAuthenticated || resources.getBoolean(R.bool.display_adult_content_pref)
                if (category == null ||
                    (canonicalCategory == com.mxt.anitrend.view.fragment.settings.SettingsCategoryRegistry.ANILIST && !aniListAvailable)
                ) {
                    navController.navigateToSettings()
                } else {
                    navController.navigateToSettingsCategory(category)
                }
                1
            }
            ROUTE_NOTIFICATIONS -> {
                intent.removeExtra(EXTRA_ROUTE)
                navController.navigateToNotifications()
                1
            }
            ROUTE_MESSAGES -> {
                intent.removeExtra(EXTRA_ROUTE)
                navController.navigateToMessages()
                1
            }
            ROUTE_LOGGING -> {
                intent.removeExtra(EXTRA_ROUTE)
                navController.navigateToLogging()
                1
            }
            ROUTE_COMMENT -> {
                val param = intent.extras?.screenParam<CommentScreenParam>()
                    ?: intent.getLongExtra(KeyUtil.arg_id, 0L).takeIf { it > 0L }?.let(::CommentScreenParam)
                intent.removeExtra(EXTRA_ROUTE)
                if (param != null) {
                    navController.navigateToComment(param)
                    1
                } else {
                    0
                }
            }
            ROUTE_STUDIO -> {
                val param = intent.extras?.screenParam<StudioScreenParam>()
                    ?: intent.getLongExtra(KeyUtil.arg_id, 0L).takeIf { it > 0L }?.let(::StudioScreenParam)
                intent.removeExtra(EXTRA_ROUTE)
                if (param != null) {
                    navController.navigateToStudio(param)
                    1
                } else {
                    0
                }
            }
            ROUTE_CHARACTER -> {
                val param = intent.extras?.screenParam<CharacterScreenParam>()
                    ?: intent.getLongExtra(KeyUtil.arg_id, 0L).takeIf { it > 0L }?.let(::CharacterScreenParam)
                intent.removeExtra(EXTRA_ROUTE)
                if (param != null) {
                    navController.navigateToCharacter(param)
                    1
                } else {
                    0
                }
            }
            ROUTE_STAFF -> {
                val param = intent.extras?.screenParam<StaffScreenParam>()
                    ?: intent.getLongExtra(KeyUtil.arg_id, 0L).takeIf { it > 0L }?.let(::StaffScreenParam)
                intent.removeExtra(EXTRA_ROUTE)
                if (param != null) {
                    navController.navigateToStaff(param)
                    1
                } else {
                    0
                }
            }
            ROUTE_PROFILE -> {
                val param = intent.extras?.screenParam<UserScreenParam>()
                    ?: UserScreenParam(
                        userId = intent.getLongExtra(KeyUtil.arg_id, 0L),
                        initialName = intent.getStringExtra(KeyUtil.arg_userName),
                    ).takeIf { it.userId > 0L || !it.initialName.isNullOrBlank() }
                intent.removeExtra(EXTRA_ROUTE)
                if (param != null) {
                    navController.navigateToProfile(param)
                    1
                } else {
                    0
                }
            }
            // NFR-002: ROUTE_MEDIA_LIST (and the media-list shortcuts that
            // carry it) pushes with the default PUSHED origin. The post-login
            // shortcut continuation inherits this contract: nothing in the
            // ingress path re-routes it as root, and back returns to the
            // caller beneath the list.
            ROUTE_MEDIA_LIST -> {
                val param = intent.extras?.screenParam<UserScreenParam>()
                    ?: UserScreenParam(
                        userId = intent.getLongExtra(KeyUtil.arg_id, 0L),
                        initialName = intent.getStringExtra(KeyUtil.arg_userName),
                    ).takeIf { it.userId > 0L || !it.initialName.isNullOrBlank() }
                val mediaType = intent.getStringExtra(KeyUtil.arg_mediaType)
                intent.removeExtra(EXTRA_ROUTE)
                if (param != null) {
                    navController.navigateToMediaList(param, mediaType)
                    1
                } else {
                    0
                }
            }
            ROUTE_FAVOURITES -> {
                val param = intent.extras?.screenParam<UserScreenParam>()
                    ?: UserScreenParam(
                        userId = intent.getLongExtra(KeyUtil.arg_id, 0L),
                        initialName = intent.getStringExtra(KeyUtil.arg_userName),
                    ).takeIf { it.userId > 0L || !it.initialName.isNullOrBlank() }
                intent.removeExtra(EXTRA_ROUTE)
                if (param != null) {
                    navController.navigateToFavourites(param)
                    1
                } else {
                    0
                }
            }
            ROUTE_SEARCH -> {
                val query = intent.getStringExtra(KeyUtil.arg_search)
                intent.removeExtra(EXTRA_ROUTE)
                navController.navigateToSearch(query)
                1
            }
            ROUTE_MEDIA -> {
                val param = intent.extras?.screenParam<MediaScreenParam>()
                    ?: intent.getLongExtra(KeyUtil.arg_id, 0L).takeIf { it > 0L }?.let {
                        MediaScreenParam(it, intent.getStringExtra(KeyUtil.arg_mediaType))
                    }
                intent.removeExtra(EXTRA_ROUTE)
                if (param != null) {
                    navController.navigateToMedia(param)
                    1
                } else {
                    0
                }
            }
            ROUTE_FEED -> {
                intent.removeExtra(EXTRA_ROUTE)
                navController.navigateToFeed()
                1
            }
            ROUTE_AIRING -> {
                intent.removeExtra(EXTRA_ROUTE)
                navController.navigateToAiring()
                1
            }
            ROUTE_TRENDING -> {
                intent.removeExtra(EXTRA_ROUTE)
                navController.navigateToTrending()
                1
            }
            ROUTE_MEDIA_BROWSE -> {
                val arguments = Bundle(intent.extras ?: Bundle.EMPTY).apply {
                    remove(EXTRA_ROUTE)
                }
                intent.removeExtra(EXTRA_ROUTE)
                navController.navigateToMediaBrowse(arguments)
                1
            }
            null -> dispatchExternalUriRoute(intent)
            else -> 0
        }
    }

    /**
     * URI-path ingress for the manifest deep-link family. Returns the number
     * of navigations dispatched: 1 for a direct destination landing and 2 for
     * the `/user/<name>/animelist|mangalist` chain, whose profile landing is
     * followed by an internal media-list push (NFR-001, NFR-003).
     */
    @Suppress("CommentOverPrivateFunction") // URI ingress semantics are documented at this boundary.
    private fun dispatchExternalUriRoute(intent: Intent): Int {
        if (intent.data?.path?.startsWith("/activity") == true) {
            val activityId = intent.getLongExtra(KeyUtil.arg_id, 0L)
            if (activityId > 0L) {
                navController.navigateToComment(CommentScreenParam(activityId))
                return 1
            }
        } else if (intent.data?.path?.startsWith("/studio") == true) {
            val studioId = intent.getLongExtra(KeyUtil.arg_id, 0L)
            if (studioId > 0L) {
                navController.navigateToStudio(StudioScreenParam(studioId))
                return 1
            }
        } else if (intent.data?.path?.startsWith("/character") == true) {
            val characterId = intent.getLongExtra(KeyUtil.arg_id, 0L)
            if (characterId > 0L) {
                navController.navigateToCharacter(CharacterScreenParam(characterId))
                return 1
            }
        } else if (intent.data?.path?.startsWith("/staff") == true || intent.data?.path?.startsWith("/actor") == true) {
            val staffId = intent.getLongExtra(KeyUtil.arg_id, 0L)
            if (staffId > 0L) {
                navController.navigateToStaff(StaffScreenParam(staffId))
                return 1
            }
        } else if (intent.data?.path?.startsWith("/user") == true) {
            val decision = resolveUserRoute(
                userId = intent.getLongExtra(KeyUtil.arg_id, 0L),
                userName = intent.getStringExtra(KeyUtil.arg_userName),
                mediaType = intent.getStringExtra(KeyUtil.arg_mediaType),
            )
            if (decision != null) {
                val mediaListType = decision.mediaListType
                navController.navigateToProfile(decision.profile)
                mediaListType?.let { mediaType ->
                    navController.navigateToMediaList(decision.profile, mediaType)
                }
                return if (mediaListType == null) 1 else 2
            }
        } else if (intent.data?.path?.startsWith("/anime") == true ||
            intent.data?.path?.startsWith("/manga") == true
        ) {
            val mediaId = intent.getLongExtra(KeyUtil.arg_id, 0L)
            if (mediaId > 0L) {
                navController.navigateToMedia(MediaScreenParam(mediaId, intent.getStringExtra(KeyUtil.arg_mediaType)))
                return 1
            }
        }
        return 0
    }

    private fun requestCurrentUser() {
        if (settings.isAuthenticated) {
            refreshCurrentUserIfStale {
                mainViewModel.loadCurrentUser()
            }
        }
    }

    private inline fun refreshCurrentUserIfStale(action: () -> Unit) {
        val lastSyncedAt = settings.lastUserSyncTime
        if (DateUtil.timeDifferenceSatisfied(KeyUtil.TIME_UNIT_MINUTES, lastSyncedAt, 5)) {
            action()
            settings.lastUserSyncTime = System.currentTimeMillis()
        }
    }

    private fun getNavigationItem(): Int = when (settings.startupPage) {
        "0" -> R.id.nav_home_feed
        "1" -> R.id.nav_anime
        "2" -> R.id.nav_manga
        "3" -> R.id.nav_trending
        "4" -> R.id.nav_airing
        "5" -> R.id.nav_myanime
        "6" -> R.id.nav_mymanga
        "7" -> R.id.nav_hub
        "8" -> R.id.nav_reviews
        else -> R.id.nav_airing
    }

    private fun renderAvatarIndicator(
        avatarUrl: String?,
        unreadNotificationCount: Int,
    ) {
        drawerState = drawerState.copy(
            avatarIndicatorState = AvatarIndicatorState(
                avatarUrl = avatarUrl,
                hasRenderedAvatar = true,
                unreadNotificationCount = unreadNotificationCount,
                showNotificationIndicator = unreadNotificationCount > 0,
            ),
        )
    }

    private fun setupUserItems() {
        val user = mainViewModel.currentUser()
        drawerState = drawerState.copy(
            isAuthenticated = true,
            headerTitle = user?.name?.takeIf(String::isNotBlank),
            bannerImageUrl = user?.bannerImage?.takeIf(String::isNotBlank),
        )
        renderAvatarIndicator(user?.avatar?.large, user?.unreadNotificationCount ?: 0)
        if (user != null) {
            if (settings.shouldShowTipFor(KeyUtil.KEY_LOGIN_TIP)) {
                settings.disableTipFor(KeyUtil.KEY_LOGIN_TIP)
                mBottomSheet =
                    BottomSheetMessage
                        .Builder()
                        .setText(R.string.login_message)
                        .setTitle(R.string.login_title)
                        .setNegativeText(R.string.Ok)
                        .build()
                showBottomSheet()
            }
            koinOf<ISupportAnalytics>().setCrashAnalyticUser(user.name.orEmpty())
        }
    }

    private fun onDrawerHeaderClicked() {
        if (settings.isAuthenticated) {
            val user = mainViewModel.currentUser()
            if (user != null) {
                // Name-only identity preserves the legacy redirect behaviour:
                // the profile resolves the current user by name, not by id.
                navController.navigateToProfile(UserScreenParam(userId = 0L, initialName = user.name))
                binding.drawerLayout.closeDrawer(GravityCompat.START)
            } else {
                Toast.makeText(applicationContext, R.string.text_error_login, Toast.LENGTH_SHORT).show()
            }
        } else {
            onNavigate(R.id.nav_sign_in)
        }
    }

    private fun onAvatarClicked() {
        val user = mainViewModel.currentUser()
        if (!settings.isAuthenticated || user == null) {
            onNavigate(R.id.nav_sign_in)
            return
        }
        binding.drawerLayout.closeDrawer(GravityCompat.START)
        if (user.unreadNotificationCount > 0) {
            drawerState = drawerState.copy(
                avatarIndicatorState = drawerState.avatarIndicatorState.copy(showNotificationIndicator = false),
            )
            navController.navigateToNotifications()
        } else {
            navController.navigateToProfile(UserScreenParam(userId = 0L, initialName = user.name))
        }
    }

    override fun onDestroy() {
        searchView?.apply {
            setOnQueryTextListener(null)
            setOnSearchViewListener(null)
        }
        mediaActionUtil?.onDestroy()
        super.onDestroy()
    }

    /** @see ActivityBase.showBottomSheet */
    internal fun showBottomSheet() {
        mBottomSheet?.let { sheet ->
            sheet.show(supportFragmentManager, sheet.tag)
        }
    }

    // endregion

    companion object {
        private const val KEY_SEARCH_VIEW_QUERY = "SEARCH_VIEW_QUERY"
        private const val KEY_EXTERNAL_ENTRY_BACK_STACK_ID = "key_external_entry_back_stack_id"
        private const val KEY_INITIAL_INGRESS_CONSUMED = "key_initial_ingress_consumed"
        private const val KEY_ONBOARDING_PRIVACY = "key_onboarding_privacy"

        /**
         * The legacy shortcut redirect channel is an int nav-item id targeting a
         * drawer tab; it is launch state, not entity identity, so it stays a scalar
         * wire value instead of a [com.mxt.anitrend.navigation.model.ScreenParam].
         */
        const val NO_REDIRECT = 0
        const val EXTRA_ROUTE = "extra_main_route"
        const val ROUTE_SETTINGS = "settings"
        const val ROUTE_NOTIFICATIONS = "notifications"
        const val ROUTE_MESSAGES = "messages"
        const val ROUTE_LOGGING = "logging"
        const val ROUTE_COMMENT = "comment"
        const val ROUTE_STUDIO = "studio"
        const val ROUTE_CHARACTER = "character"
        const val ROUTE_STAFF = "staff"
        const val ROUTE_PROFILE = "profile"
        const val ROUTE_MEDIA_LIST = "media_list"
        const val ROUTE_FAVOURITES = "favourites"
        const val ROUTE_SEARCH = "search"
        const val ROUTE_MEDIA = "media"
        const val ROUTE_FEED = "feed"
        const val ROUTE_AIRING = "airing"
        const val ROUTE_TRENDING = "trending"
        const val ROUTE_MEDIA_BROWSE = "media_browse"

        @VisibleForTesting
        internal fun shouldRedirectFreshInstallToOnboarding(
            isFreshInstall: Boolean,
            route: String?,
            categoryId: String?,
            privacySettingsAvailable: Boolean = false,
        ): Boolean = isFreshInstall &&
            !(
                privacySettingsAvailable &&
                    route == ROUTE_SETTINGS &&
                    categoryId == com.mxt.anitrend.view.fragment.settings.SettingsCategoryRegistry.PRIVACY
                )

        /**
         * Reads the legacy shortcut redirect target from the launch intent.
         *
         * Legacy launcher shortcuts (and pre-update persisted shortcut intents)
         * write [KeyUtil.arg_redirect] with a drawer nav-item id. The value is
         * normalized via [resolveRedirect]; the saved-state channel keeps using the
         * same legacy key and is handled separately in onSaveInstanceState/onCreate.
         */
        fun fromIntent(intent: Intent): Int = resolveRedirect(intent.getIntExtra(KeyUtil.arg_redirect, NO_REDIRECT))

        /**
         * Production parsing rule for the shortcut redirect: only positive nav-item
         * ids are valid redirects. Missing (0) or garbage (non-positive) values
         * resolve to [NO_REDIRECT], preserving the pre-refactor default behaviour
         * for absent extras and guarding against invalid nav ids.
         */
        @VisibleForTesting
        internal fun resolveRedirect(rawRedirect: Int): Int = if (rawRedirect > 0) rawRedirect else NO_REDIRECT

        /**
         * NFR-001: route decision for the `/user` deep-link family. A plain user
         * link lands on the profile; an `animelist`/`mangalist` link lands on the
         * profile and then pushes a typed media list so Profile stays beneath the
         * list. Unknown media types are ignored so the profile-only landing is
         * preserved for malformed inputs.
         */
        @VisibleForTesting
        internal data class UserRouteDecision(
            val profile: UserScreenParam,
            val mediaListType: String?,
        )

        @VisibleForTesting
        internal fun resolveUserRoute(
            userId: Long,
            userName: String?,
            mediaType: String?,
        ): UserRouteDecision? {
            val profile = UserScreenParam(userId, userName).takeIf {
                it.userId > 0L || !it.initialName.isNullOrBlank()
            } ?: return null
            val listType = mediaType?.takeIf { it == KeyUtil.ANIME || it == KeyUtil.MANGA }
            return UserRouteDecision(profile, listType)
        }

        /**
         * NFR-003: an entry is external only when the task is rooted and the
         * launch intent is a VIEW deep link or an ACTION_SEND share. Kept pure so
         * the ingress detection is unit-testable.
         */
        @VisibleForTesting
        internal fun resolveExternalEntry(
            isTaskRoot: Boolean,
            action: String?,
            hasData: Boolean,
        ): Boolean = isTaskRoot && ((action == Intent.ACTION_VIEW && hasData) || action == Intent.ACTION_SEND)

        /**
         * NFR-003: the initial ingress route preserves external finish
         * semantics, and only a subsequent internal navigation clears them.
         * [dispatchCount] is the number of navigations dispatched by one
         * external-intent pass: 0 keeps the current state, 1 (a direct
         * `/anime/1` or `/activity/1` landing) keeps the flag so back finishes
         * the external task, and 2 (the `/user/<name>/animelist` chain:
         * profile landing followed by the media-list push) clears it. The
         * flag is never re-armed by returning to the ingress destination.
         */
        @VisibleForTesting
        internal fun externalEntryAfterDispatch(
            externalEntry: Boolean,
            dispatchCount: Int,
        ): Boolean = externalEntry && dispatchCount < 2
    }
}
