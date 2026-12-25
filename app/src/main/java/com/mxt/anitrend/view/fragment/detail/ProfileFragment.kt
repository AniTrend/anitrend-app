package com.mxt.anitrend.view.fragment.detail

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.google.android.material.snackbar.Snackbar
import com.mxt.anitrend.R
import com.mxt.anitrend.data.DatabaseHelper
import com.mxt.anitrend.data.mapper.toUserBase
import com.mxt.anitrend.databinding.FragmentProfileBinding
import com.mxt.anitrend.domain.model.FeedItemUiModel
import com.mxt.anitrend.domain.model.UserSummaryRecord
import com.mxt.anitrend.domain.user.model.UserStatisticsRecord
import com.mxt.anitrend.model.entity.base.UserBase
import com.mxt.anitrend.navigation.extension.navigateToComment
import com.mxt.anitrend.navigation.extension.navigateToFavourites
import com.mxt.anitrend.navigation.extension.navigateToMedia
import com.mxt.anitrend.navigation.extension.navigateToMediaList
import com.mxt.anitrend.navigation.extension.navigateToMessages
import com.mxt.anitrend.navigation.extension.navigateToNotifications
import com.mxt.anitrend.navigation.extension.navigateToProfile
import com.mxt.anitrend.navigation.extension.navigateToSettings
import com.mxt.anitrend.navigation.extension.screenParam
import com.mxt.anitrend.navigation.model.CommentScreenParam
import com.mxt.anitrend.navigation.model.UserScreenParam
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.image.AniTrendAvatarImage
import com.mxt.anitrend.ui.image.AniTrendImage
import com.mxt.anitrend.ui.profile.ProfileSectionChips
import com.mxt.anitrend.ui.profile.ProfileStatsRow
import com.mxt.anitrend.ui.state.ErrorState
import com.mxt.anitrend.ui.state.LoadingState
import com.mxt.anitrend.util.CompatUtil
import com.mxt.anitrend.util.KeyUtil

import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.util.markdown.createRouteMarkwon
import com.mxt.anitrend.util.media.MediaActionUtil
import com.mxt.anitrend.view.sheet.BottomSheetComposer
import com.mxt.anitrend.view.sheet.BottomSheetUsers
import com.mxt.anitrend.viewmodel.ProfileViewModel
import com.mxt.anitrend.viewmodel.UserFeedViewModel
import com.mxt.anitrend.viewmodel.UserOverviewViewModel
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import java.util.Locale

/** Single Navigation 2 destination for a user profile and its local sections. */
@Suppress("TooManyFunctions") // Lifecycle, navigation, and profile section rendering stay centralized.
class ProfileFragment : Fragment() {
    private enum class Section { OVERVIEW, MEDIA_LIST, TEXT }
    private sealed interface ProfileOverlayState {
        data object Loading : ProfileOverlayState
        data object Content : ProfileOverlayState
        data class Error(val message: String, val retryEnabled: Boolean) : ProfileOverlayState
    }

    private var _binding: FragmentProfileBinding? = null
    private val binding get() = requireNotNull(_binding)

    private val settings: Settings by inject()
    private val databaseHelper: DatabaseHelper by inject()
    private val profileViewModel: ProfileViewModel by viewModel()
    private val overviewViewModel: UserOverviewViewModel by viewModel()
    private val feedViewModel: UserFeedViewModel by viewModel()

    private var model by mutableStateOf<UserBase?>(null, referentialEqualityPolicy())
    private var profileStats by mutableStateOf<UserStatisticsRecord?>(null)
    private var profileOverlayState by mutableStateOf<ProfileOverlayState>(ProfileOverlayState.Loading)
    private var userId = 0L
    private var userName: String? = null
    private var section by mutableStateOf(Section.OVERVIEW)
    private var activeSection: Any? = null
    private var renderedSection: Section? = null
    private var mediaActionUtil: MediaActionUtil? = null

    /** Argument and saved-state helpers for the profile destination. */
    companion object {
        private const val KEY_SECTION = "profile_section"

        /** Reads the user identity from typed or legacy arguments. */
        fun fromBundle(bundle: Bundle?): UserScreenParam? = resolve(
            typed = bundle?.screenParam<UserScreenParam>(),
            legacyId = bundle?.getLong(KeyUtil.arg_id, 0L) ?: 0L,
            legacyName = bundle?.getString(KeyUtil.arg_userName),
        )

        @VisibleForTesting
        internal fun resolve(
            typed: UserScreenParam?,
            legacyId: Long,
            legacyName: String?,
        ): UserScreenParam? = typed ?: UserScreenParam(legacyId, legacyName).takeIf {
            legacyId > 0L || !legacyName.isNullOrBlank()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setHasOptionsMenu(true)
        fromBundle(arguments)?.let { param ->
            userId = param.userId
            userName = param.initialName
        } ?: run {
            userId = arguments?.getLong(KeyUtil.arg_id, 0L) ?: 0L
            userName = arguments?.getString(KeyUtil.arg_userName)
        }
        section = savedInstanceState?.getString(KEY_SECTION)?.let { value ->
            runCatching { Section.valueOf(value) }.getOrDefault(Section.OVERVIEW)
        } ?: Section.OVERVIEW
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentProfileBinding.inflate(inflater, container, false)
        binding.profileHeaderCompose.apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                    ProfileHeaderContent(
                        user = model,
                        onBannerClick = {
                            model?.let { user ->
                                CompatUtil.imagePreview(
                                    binding.profileHeaderCompose,
                                    user.bannerImage,
                                    R.string.image_preview_error_profile_banner,
                                )
                            }
                        },
                    )
                }
            }
        }
        binding.profileStatsWidget.apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        ProfileStatsRow(
                            stats = profileStats,
                            onAnimeTotalClick = { onProfileMediaListRequested(KeyUtil.ANIME) },
                            onAnimeTimeClick = { value ->
                                showProfileStatsSnackbar(R.string.text_user_anime_time, value)
                            },
                            onMangaTotalClick = { onProfileMediaListRequested(KeyUtil.MANGA) },
                            onMangaChaptersClick = { value ->
                                showProfileStatsSnackbar(R.string.text_user_manga_chapters, value)
                            },
                        )
                    }
                }
            }
        }
        binding.profileStateOverlay.apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                    Box(
                        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
                        contentAlignment = Alignment.Center,
                    ) {
                        when (val state = profileOverlayState) {
                            ProfileOverlayState.Loading -> LoadingState(
                                modifier = Modifier.fillMaxSize(),
                                placeholder = { ProfileLoadingPlaceholder() },
                            )
                            ProfileOverlayState.Content -> Unit
                            is ProfileOverlayState.Error -> if (state.retryEnabled) {
                                ErrorState(
                                    message = state.message,
                                    onRetry = { profileViewModel.load(userId, userName) },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Text(
                                    text = state.message,
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupSections()
        observeProfile()
        if (userId <= 0L && userName.isNullOrBlank()) {
            showErrorState(getString(R.string.profile_error_no_user), retryEnabled = false)
        } else {
            profileViewModel.load(userId, userName)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(KEY_SECTION, section.name)
        super.onSaveInstanceState(outState)
    }

    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        inflater.inflate(R.menu.profile_menu, menu)
        val current = model
        val currentUser = current?.let { isCurrentUser(it.id) } == true
        menu.findItem(R.id.action_notification).isVisible = currentUser
        menu.findItem(R.id.action_message).isVisible = settings.isAuthenticated
        menu.findItem(R.id.action_settings).isVisible = currentUser
        super.onCreateOptionsMenu(menu, inflater)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        R.id.action_notification -> {
            findNavControllerOrNull()?.navigateToNotifications()
            true
        }
        R.id.action_message -> {
            if (!settings.isAuthenticated) return true
            val current = model
            when {
                current == null -> Toast.makeText(requireContext(), R.string.text_activity_loading, Toast.LENGTH_SHORT).show()
                isCurrentUser(current.id) -> findNavControllerOrNull()?.navigateToMessages()
                else -> showMessageComposer(current)
            }
            true
        }
        R.id.action_share -> {
            model?.name?.let { name ->
                val intent = Intent(Intent.ACTION_SEND).apply {
                    putExtra(Intent.EXTRA_TEXT, String.format(Locale.getDefault(), "https://anilist.co/user/%s", name))
                    type = "text/plain"
                }
                startActivity(Intent.createChooser(intent, getString(R.string.abc_shareactionprovider_share_with)))
            }
            true
        }
        R.id.action_settings -> {
            findNavControllerOrNull()?.navigateToSettings()
            true
        }
        else -> super.onOptionsItemSelected(item)
    }

    override fun onDestroyView() {
        mediaActionUtil?.onDestroy()
        clearActiveSection()
        profileStats = null
        _binding = null
        super.onDestroyView()
    }

    private fun setupSections() {
        binding.profileSections.apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                    ProfileSectionChips(
                        selectedSectionIndex = section.ordinal,
                        onSectionSelected = { index ->
                            section = Section.entries.getOrElse(index) { Section.OVERVIEW }
                            renderSection()
                        },
                    )
                }
            }
        }
    }

    private fun observeProfile() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                profileViewModel.state.collect { state ->
                    when (state) {
                        ProfileViewModel.UiState.Loading -> showLoadingState()
                        is ProfileViewModel.UiState.Success -> {
                            model = state.user
                            bindHeader(state.user)
                            showContentState()
                            renderSection()
                        }
                        is ProfileViewModel.UiState.Error -> showErrorState(state.message)
                    }
                }
            }
        }
    }

    private fun onProfileMediaListRequested(mediaType: String) {
        model?.let { user ->
            findNavControllerOrNull()?.navigateToMediaList(
                UserScreenParam(user.id, user.name),
                mediaType,
            )
        }
    }

    private fun showProfileStatsSnackbar(
        @StringRes messageRes: Int,
        formattedValue: String,
    ) {
        Snackbar.make(
            binding.profileStatsWidget,
            getString(messageRes, formattedValue),
            Snackbar.LENGTH_LONG,
        ).show()
    }

    private fun bindHeader(user: UserBase) {
        model = user
        viewLifecycleOwner.lifecycleScope.launch {
            profileViewModel.loadStats(user.id, user.name).onSuccess { profileStats = it }
        }
        requireActivity().invalidateOptionsMenu()
    }

    private fun renderSection() {
        val profile = model ?: return
        if (_binding == null) return
        if (!shouldRebuildSection(renderedSection?.name, section.name)) return
        clearActiveSection()
        val container = binding.profileSectionContainer
        activeSection = when (section) {
            Section.OVERVIEW -> ProfileOverviewSection(
                activity = requireActivity(),
                settings = settings,
                markwon = createRouteMarkwon(requireActivity()),
                viewModel = overviewViewModel,
                userId = profile.id,
                userName = profile.name,
                onOpenFavourites = { id -> findNavControllerOrNull()?.navigateToFavourites(UserScreenParam(id)) },
                onOpenUser = { param -> findNavControllerOrNull()?.navigateToProfile(param) },
            ).also { controller ->
                container.addView(controller.createView(container))
                controller.start()
            }
            Section.MEDIA_LIST, Section.TEXT -> ProfileFeedSection(
                markwon = createRouteMarkwon(requireActivity()),
                databaseHelper = databaseHelper,
                viewModel = feedViewModel,
                userId = profile.id,
                type = if (section == Section.MEDIA_LIST) KeyUtil.MEDIA_LIST else KeyUtil.TEXT,
                onOpenMedia = { _, item ->
                    item.mediaId?.let { id ->
                        navigateToMedia(com.mxt.anitrend.navigation.model.MediaScreenParam(id, item.mediaType))
                    }
                },
                onOpenComments = { id -> findNavControllerOrNull()?.navigateToComment(CommentScreenParam(id)) },
                onEditFeed = ::editFeed,
                onShowLikes = { _, likes -> showLikes(likes) },
                onOpenProfile = { _, id -> navigateToProfile(UserScreenParam(id)) },
                onLongPressMedia = { _, item -> onLongPressMedia(item) },
                onToggleLike = feedViewModel::toggleLike,
                onDeleteFeed = feedViewModel::deleteFeed,
            ).also { controller ->
                container.addView(controller.inflate(layoutInflater, container))
                controller.start(viewLifecycleOwner)
            }
        }
        renderedSection = section
    }

    private fun clearActiveSection() {
        when (val current = activeSection) {
            is ProfileOverviewSection -> current.clear()
            is ProfileFeedSection -> current.clear()
        }
        bindingOrNull()?.profileSectionContainer?.removeAllViews()
        activeSection = null
        renderedSection = null
    }

    private fun editFeed(item: FeedItemUiModel) {
        BottomSheetComposer.Builder()
            .setUserActivity(item)
            .setRequestMode(KeyUtil.MUT_SAVE_TEXT_FEED)
            .setTitle(R.string.edit_status_title)
            .build()
            .show(parentFragmentManager, null)
    }

    private fun showLikes(likes: List<UserSummaryRecord>) {
        val users = likes.map { it.toUserBase() }
        if (users.isNotEmpty()) {
            BottomSheetUsers.Builder()
                .setModel(users)
                .setOnUserClick(::navigateToProfile)
                .setTitle(R.string.title_bottom_sheet_likes)
                .build()
                .show(parentFragmentManager, null)
        }
    }

    private fun onLongPressMedia(item: FeedItemUiModel): Boolean {
        if (!settings.isAuthenticated) return false
        val mediaId = item.mediaId ?: return false
        mediaActionUtil = MediaActionUtil.Builder().setId(mediaId).build(requireActivity())
        mediaActionUtil?.startSeriesAction()
        return true
    }

    private fun showMessageComposer(user: UserBase) {
        BottomSheetComposer.Builder()
            .setUserModel(user)
            .setRequestMode(KeyUtil.MUT_SAVE_MESSAGE_FEED)
            .setTitle(R.string.text_message_to)
            .build()
            .show(parentFragmentManager, null)
    }

    private fun isCurrentUser(id: Long): Boolean = settings.isAuthenticated &&
        profileViewModel.isCurrentUser(id, model?.name ?: userName)

    private fun showLoadingState() {
        profileOverlayState = ProfileOverlayState.Loading
        binding.profileStateOverlay.isVisible = true
    }

    private fun showContentState() {
        profileOverlayState = ProfileOverlayState.Content
        binding.profileStateOverlay.isVisible = false
    }

    private fun showErrorState(message: String, retryEnabled: Boolean = true) {
        profileOverlayState = ProfileOverlayState.Error(message, retryEnabled)
        binding.profileStateOverlay.isVisible = true
    }

    private fun bindingOrNull() = _binding

    private fun findNavControllerOrNull() = runCatching { findNavController() }.getOrNull()

    @VisibleForTesting
    internal fun shouldRebuildSection(activeSection: String?, requestedSection: String): Boolean = activeSection != requestedSection
}

@Composable
private fun ProfileHeaderContent(
    user: UserBase?,
    onBannerClick: () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        if (user != null) {
            AniTrendImage(
                model = user.bannerImage,
                contentDescription = stringResource(R.string.profile_banner_description),
                modifier = Modifier.fillMaxSize().clickable(
                    role = Role.Button,
                    onClick = onBannerClick,
                ),
                contentScale = ContentScale.Crop,
            )
            Box(
                modifier = Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Transparent,
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        ),
                    ),
                ),
            )
            Row(
                modifier = Modifier.align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AniTrendAvatarImage(
                    imageUrl = user.avatar?.large,
                    contentDescription = stringResource(R.string.profile_avatar_description),
                    modifier = Modifier.size(dimensionResource(R.dimen.profile_avatar_size))
                        .border(2.dp, MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape),
                )
                Spacer(Modifier.width(16.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = user.name.orEmpty(),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    user.name?.let { name ->
                        Text(
                            text = "@$name",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileLoadingPlaceholder() {
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(dimensionResource(R.dimen.profile_avatar_size))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
            )
            Spacer(Modifier.width(16.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(0.7f).height(20.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.extraSmall),
                )
                Box(
                    modifier = Modifier.fillMaxWidth(0.45f).height(14.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.extraSmall),
                )
            }
        }
        repeat(3) {
            Box(
                modifier = Modifier.fillMaxWidth().height(56.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.medium),
            )
        }
    }
}
