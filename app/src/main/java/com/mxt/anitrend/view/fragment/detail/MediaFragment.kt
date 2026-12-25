package com.mxt.anitrend.view.fragment.detail

import android.content.ActivityNotFoundException
import com.mxt.anitrend.ui.preferences.observeAdultContentChanges
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.mxt.anitrend.R
import com.mxt.anitrend.data.DatabaseHelper
import com.mxt.anitrend.base.custom.view.widget.FavouriteToolbarWidget
import com.mxt.anitrend.base.custom.view.widget.FavouriteWidgetRenderState
import com.mxt.anitrend.data.mapper.toUserBase
import com.mxt.anitrend.databinding.FragmentMediaBinding
import com.mxt.anitrend.domain.mediadetail.model.MediaDetailRecord
import com.mxt.anitrend.domain.model.FeedItemUiModel
import com.mxt.anitrend.domain.model.ReviewRecord
import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.model.entity.anilist.Media
import com.mxt.anitrend.model.entity.anilist.MediaRank
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.navigation.extension.navigateToCharacter
import com.mxt.anitrend.navigation.extension.navigateToComment
import com.mxt.anitrend.navigation.extension.navigateToMedia
import com.mxt.anitrend.navigation.extension.navigateToMediaBrowse
import com.mxt.anitrend.navigation.extension.navigateToProfile
import com.mxt.anitrend.navigation.extension.navigateToStaff
import com.mxt.anitrend.navigation.extension.navigateToStudio
import com.mxt.anitrend.navigation.extension.screenParam
import com.mxt.anitrend.navigation.model.CharacterScreenParam
import com.mxt.anitrend.navigation.model.ImagePreviewScreenParam
import com.mxt.anitrend.navigation.model.MediaScreenParam
import com.mxt.anitrend.navigation.model.StaffScreenParam
import com.mxt.anitrend.navigation.model.StudioScreenParam
import com.mxt.anitrend.navigation.model.TrailerScreenParam
import com.mxt.anitrend.navigation.model.UserScreenParam
import com.mxt.anitrend.ui.designsystem.AniTrendLayout
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.image.AniTrendImage
import com.mxt.anitrend.ui.media.localizedTypeHtmlPlainTitle
import com.mxt.anitrend.ui.review.ReviewImageAction
import com.mxt.anitrend.ui.state.ErrorState
import com.mxt.anitrend.ui.state.LoadingState
import com.mxt.anitrend.util.KeyUtil

import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.util.markdown.RegexUtil
import com.mxt.anitrend.util.markdown.createRouteMarkwon
import com.mxt.anitrend.util.media.MediaActionUtil
import com.mxt.anitrend.util.media.MediaBrowseUtil
import com.mxt.anitrend.view.SingleChoiceFilterChips
import com.mxt.anitrend.view.activity.base.ImagePreviewActivity
import com.mxt.anitrend.view.sheet.BottomReviewReader
import com.mxt.anitrend.view.sheet.BottomSheetComposer
import com.mxt.anitrend.view.sheet.BottomSheetUsers
import com.mxt.anitrend.viewmodel.MediaCharacterViewModel
import com.mxt.anitrend.viewmodel.MediaFeedViewModel
import com.mxt.anitrend.viewmodel.MediaOverviewViewModel
import com.mxt.anitrend.viewmodel.MediaRecommendationsViewModel
import com.mxt.anitrend.viewmodel.MediaRelationViewModel
import com.mxt.anitrend.viewmodel.MediaStaffViewModel
import com.mxt.anitrend.viewmodel.MediaStatsViewModel
import com.mxt.anitrend.viewmodel.MediaViewModel
import com.mxt.anitrend.viewmodel.ReviewViewModel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import java.util.Locale

/**
 * Unified media destination. The former eight pager pages are local sections of this
 * Fragment. Section controllers render Compose content and do not own application navigation.
 */
@Suppress("TooManyFunctions") // Lifecycle, navigation, and section rendering stay centralized.
class MediaFragment : Fragment() {
    /** Argument and section helpers for the media destination. */
    companion object {
        private const val KEY_SECTION = "media.section"
        private const val KEY_RELATION_SECTION_STATE = "media.relation.section_state"
        private const val KEY_STAFF_SECTION_STATE = "media.staff.section_state"
        private const val KEY_CHARACTER_SECTION_STATE = "media.character.section_state"
        private const val KEY_REVIEW_SECTION_STATE = "media.review.section_state"
        private const val KEY_SECTION_VIEWPORTS = "media.section_viewports"

        @VisibleForTesting
        internal enum class PrimaryLoadPresentation { LOADING, CONTENT, ERROR }

        @VisibleForTesting
        internal fun primaryLoadPresentation(state: MediaViewModel.UiState): PrimaryLoadPresentation = when (state) {
            MediaViewModel.UiState.Loading -> PrimaryLoadPresentation.LOADING
            is MediaViewModel.UiState.Success -> PrimaryLoadPresentation.CONTENT
            is MediaViewModel.UiState.Error -> PrimaryLoadPresentation.ERROR
        }

        /**
         * Canonical order of section views inside [FragmentMediaBinding.mediaSectionContainer].
         * View creation and section selection both resolve through this single list, so the
         * container child order can never drift from the section selector. Kept in sync with
         * [MediaSection.entries] and enforced by [MediaFragmentSectionOrderTest].
         */
        @VisibleForTesting
        internal val sectionViewOrder: List<MediaSection> = listOf(
            MediaSection.OVERVIEW,
            MediaSection.RELATIONS,
            MediaSection.RECOMMENDATIONS,
            MediaSection.STATS,
            MediaSection.CHARACTERS,
            MediaSection.STAFF,
            MediaSection.FEED,
            MediaSection.REVIEWS,
        )

        /** Reads the media identity from typed or legacy arguments. */
        fun fromBundle(bundle: Bundle?): MediaScreenParam? = resolve(
            typed = bundle?.screenParam<MediaScreenParam>(),
            legacyId = bundle?.getLong(KeyUtil.arg_id) ?: 0L,
            legacyType = bundle?.getString(KeyUtil.arg_mediaType),
        )

        @VisibleForTesting
        internal fun resolve(
            typed: MediaScreenParam?,
            legacyId: Long,
            legacyType: String?,
        ): MediaScreenParam? {
            typed?.let { param ->
                if (param.mediaId > 0L) return param
            }
            return legacyId.takeIf { it > 0L }?.let { MediaScreenParam(it, legacyType) }
        }
    }

    private var _binding: FragmentMediaBinding? = null
    private val binding get() = checkNotNull(_binding)
    private val settings: Settings by inject()
    private val databaseHelper: DatabaseHelper by inject()
    private val mediaViewModel: MediaViewModel by viewModel()
    private val overviewViewModel: MediaOverviewViewModel by viewModel()
    private val statsViewModel: MediaStatsViewModel by viewModel()
    private val relationViewModel: MediaRelationViewModel by viewModel()
    private val staffViewModel: MediaStaffViewModel by viewModel()
    private val characterViewModel: MediaCharacterViewModel by viewModel()
    private val recommendationsViewModel: MediaRecommendationsViewModel by viewModel()
    private val feedViewModel: MediaFeedViewModel by viewModel()
    private val reviewViewModel: ReviewViewModel by viewModel()

    private var param: MediaScreenParam? = null
    private var mediaType: String? = null
    private var model: MediaDetailRecord? = null
    private val primaryState = mutableStateOf<MediaViewModel.UiState>(MediaViewModel.UiState.Loading)
    private val bannerMedia = mutableStateOf<MediaDetailRecord?>(null)
    private var selectedSection by mutableStateOf(MediaSection.OVERVIEW)

    private var retainedSectionState: Bundle? = null
    private var favouriteWidget: FavouriteToolbarWidget? = null
    private var malMenuItem: MenuItem? = null
    private var mediaActionUtil: MediaActionUtil? = null

    private lateinit var overviewSection: MediaOverviewSection
    private lateinit var statsSection: MediaStatsSection
    private lateinit var relationSection: MediaRelationSection
    private lateinit var staffSection: MediaStaffSection
    private lateinit var characterSection: MediaCharacterSection
    private lateinit var recommendationsSection: MediaRecommendationsSection
    private lateinit var feedSection: MediaFeedSection
    private lateinit var reviewSection: MediaReviewSection

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        observeAdultContentChanges(::reloadAdultContent)
        param = fromBundle(arguments)
        mediaType = param?.mediaType
        selectedSection = MediaSection.fromOrdinal(
            savedInstanceState?.getInt(KEY_SECTION, -1) ?: -1,
            settings.isAuthenticated,
        )
        retainedSectionState = savedInstanceState?.getBundle(KEY_SECTION_VIEWPORTS)
        setHasOptionsMenu(true)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentMediaBinding.inflate(inflater, container, false)
        configureMediaContent()
        val current = param ?: return binding.root
        createSections(current)
        restoreSectionViewports(retainedSectionState)
        retainedSectionState = null
        sectionViewOrder.forEach { section ->
            addSectionView(createSectionView(section, inflater))
        }
        buildSectionSelector()
        return binding.root
    }

    private fun configureMediaContent() {
        primaryState.value = mediaViewModel.state.value
        bannerMedia.value = (primaryState.value as? MediaViewModel.UiState.Success)?.media
        binding.mediaBanner.apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) { MediaBannerContent(bannerMedia.value) }
            }
        }
        binding.mediaStateContent.apply {
            isVisible = primaryState.value !is MediaViewModel.UiState.Success
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                    Box(
                        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLowest),
                        contentAlignment = Alignment.Center,
                    ) {
                        when (val state = primaryState.value) {
                            MediaViewModel.UiState.Loading -> LoadingState(
                                modifier = Modifier.fillMaxSize(),
                                placeholder = { MediaDetailLoadingPlaceholder() },
                            )
                            is MediaViewModel.UiState.Success -> Spacer(Modifier.fillMaxSize())
                            is MediaViewModel.UiState.Error -> ErrorState(
                                message = state.message,
                                onRetry = ::retryMedia,
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        childFragmentManager.setFragmentResultListener(
            BottomReviewReader.AUTHOR_RESULT_KEY,
            viewLifecycleOwner,
        ) { _, result ->
            if (result.containsKey(BottomReviewReader.AUTHOR_ID_KEY)) {
                navigateToProfile(
                    UserScreenParam(result.getLong(BottomReviewReader.AUTHOR_ID_KEY)),
                )
            }
        }
        startSectionCollectors()
        observeMedia()
        selectSection(selectedSection)
        loadMedia()
    }

    private fun startSectionCollectors() {
        overviewSection.start(viewLifecycleOwner)
        statsSection.start(viewLifecycleOwner)
        relationSection.start(viewLifecycleOwner)
        staffSection.start(viewLifecycleOwner)
        characterSection.start(viewLifecycleOwner)
        recommendationsSection.start(viewLifecycleOwner)
        feedSection.start(viewLifecycleOwner)
        reviewSection.start(viewLifecycleOwner)
    }

    private fun reloadAdultContent() {
        val current = param ?: return
        clearSections()
        binding.mediaSectionContainer.removeAllViews()
        relationViewModel.invalidate()
        characterViewModel.invalidate()
        staffViewModel.invalidate()
        createSections(current)
        sectionViewOrder.forEach { addSectionView(createSectionView(it, layoutInflater)) }
        startSectionCollectors()
        selectSection(selectedSection)
        retryMedia()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBundle(
            KEY_SECTION_VIEWPORTS,
            if (_binding != null) Bundle().also(::saveSectionViewports) else retainedSectionState,
        )
        outState.putInt(KEY_SECTION, selectedSection.ordinal)
        super.onSaveInstanceState(outState)
    }

    private fun saveSectionViewports(outState: Bundle) {
        if (::relationSection.isInitialized) relationSection.saveState(outState, KEY_RELATION_SECTION_STATE)
        if (::staffSection.isInitialized) staffSection.saveState(outState, KEY_STAFF_SECTION_STATE)
        if (::characterSection.isInitialized) characterSection.saveState(outState, KEY_CHARACTER_SECTION_STATE)
        if (::reviewSection.isInitialized) reviewSection.saveState(outState, KEY_REVIEW_SECTION_STATE)
    }

    private fun restoreSectionViewports(savedState: Bundle?) {
        relationSection.restoreState(savedState, KEY_RELATION_SECTION_STATE)
        staffSection.restoreState(savedState, KEY_STAFF_SECTION_STATE)
        characterSection.restoreState(savedState, KEY_CHARACTER_SECTION_STATE)
        reviewSection.restoreState(savedState, KEY_REVIEW_SECTION_STATE)
    }

    @Suppress("LongMethod") // Section construction intentionally keeps lifecycle and navigation wiring together.
    private fun createSections(current: MediaScreenParam) {
        val context = requireContext()
        val markwon = createRouteMarkwon(requireActivity())
        val mediaId = current.mediaId
        val type = current.mediaType
        val adult = settings.displayAdultContent
        val scoreFormat = if (settings.isAuthenticated) databaseHelper.currentUser?.mediaListOptions?.scoreFormat else null
        overviewSection = MediaOverviewSection(
            markwon = markwon,
            viewModel = overviewViewModel,
            mediaId = mediaId,
            mediaType = type,
            onOpenGenre = { value -> openBrowse(KeyUtil.arg_genres, value) },
            onOpenTag = { value -> openBrowse(KeyUtil.arg_tags, value) },
            onOpenStudio = { id -> navigateToStudio(StudioScreenParam(id)) },
            onPreviewCover = ::openCoverPreview,
            onOpenTrailer = ::openTrailer,
        )
        statsSection = MediaStatsSection(
            markwon = markwon,
            mediaStatsViewModel = statsViewModel,
            mediaId = mediaId,
            mediaType = type,
            isAdultContent = adult,
            onOpenRank = ::openRank,
            onOpenExternalLink = { url -> startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) },
            onCopyExternalLink = { showCopiedMessage() },
        )
        relationSection = MediaRelationSection(
            context = context,
            viewModel = relationViewModel,
            mediaId = mediaId,
            mediaType = type,
            isAdultContent = adult,
            scoreFormat = scoreFormat,
            onOpenMedia = { _, media -> navigateToMedia(MediaScreenParam(media.id, media.type)) },
            onLongPressMedia = ::longPressMedia,
        )
        staffSection = MediaStaffSection(
            context = context,
            viewModel = staffViewModel,
            mediaId = mediaId,
            mediaType = type,
            isAdultContent = adult,
            onOpenStaff = { _, staff -> navigateToStaff(StaffScreenParam(staff.id)) },
        )
        characterSection = MediaCharacterSection(
            context = context,
            viewModel = characterViewModel,
            mediaId = mediaId,
            mediaType = type,
            isAdultContent = adult,
            onOpenCharacter = { _, character -> navigateToCharacter(CharacterScreenParam(character.id)) },
        )
        recommendationsSection = MediaRecommendationsSection(
            context = context,
            viewModel = recommendationsViewModel,
            mediaId = mediaId,
            mediaType = type,
            isAdultContent = adult,
            scoreFormat = scoreFormat,
            onOpenMedia = { _, item -> navigateToMedia(MediaScreenParam(item.mediaId, item.mediaType)) },
            onLongPressMedia = { _, item ->
                longPressMedia(item.mediaId)
                true
            },
        )
        feedSection = MediaFeedSection(
            markwon = markwon,
            context = context,
            viewModel = feedViewModel,
            mediaId = mediaId,
            isFollowing = true,
            pageLimit = KeyUtil.PAGING_LIMIT,
            currentUserId = databaseHelper.currentUser?.id,
            onToggleLike = feedViewModel::toggleLike,
            onDeleteFeed = feedViewModel::deleteFeed,
            onOpenMedia = { _, item -> item.mediaId?.let { navigateToMedia(MediaScreenParam(it, item.mediaType)) } },
            onOpenComments = { id -> navigateToComment(com.mxt.anitrend.navigation.model.CommentScreenParam(id)) },
            onEditFeed = ::editFeed,
            onShowLikes = ::showLikes,
            onOpenProfile = { _, id -> navigateToProfile(UserScreenParam(id)) },
            onLongPressMedia = { _, item ->
                item.mediaId?.let {
                    longPressMedia(it)
                    true
                } ?: false
            },
        )
        reviewSection = MediaReviewSection(
            markwon = markwon,
            context = context,
            databaseHelper = databaseHelper,
            viewModel = reviewViewModel,
            mediaId = mediaId,
            mediaType = type,
            onReviewImageAction = ::handleReviewImageAction,
            onReviewClick = ::openReview,
        )
    }

    private fun createSectionView(section: MediaSection, inflater: LayoutInflater): View = when (section) {
        MediaSection.OVERVIEW -> overviewSection.inflate(inflater, binding.mediaSectionContainer)
        MediaSection.RELATIONS -> relationSection.createView(inflater, binding.mediaSectionContainer)
        MediaSection.RECOMMENDATIONS -> recommendationsSection.createView(inflater, binding.mediaSectionContainer)
        MediaSection.STATS -> statsSection.inflate(inflater, binding.mediaSectionContainer)
        MediaSection.CHARACTERS -> characterSection.createView(inflater, binding.mediaSectionContainer)
        MediaSection.STAFF -> staffSection.createView(inflater, binding.mediaSectionContainer)
        MediaSection.FEED -> feedSection.createView(inflater, binding.mediaSectionContainer)
        MediaSection.REVIEWS -> reviewSection.createView(inflater, binding.mediaSectionContainer)
    }

    private fun addSectionView(view: View) {
        view.isVisible = false
        binding.mediaSectionContainer.addView(view)
    }

    private fun buildSectionSelector() {
        binding.mediaSectionChips.apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                    val visible = remember(settings.isAuthenticated) {
                        MediaSection.visibleSections(settings.isAuthenticated)
                    }
                    SingleChoiceFilterChips(
                        options = visible,
                        selected = selectedSection,
                        label = { stringResource(it.titleRes) },
                        onSelected = ::selectSection,
                    )
                }
            }
        }
        selectSection(selectedSection)
    }

    private fun selectSection(section: MediaSection) {
        val visible = MediaSection.visibleSections(settings.isAuthenticated)
        if (section !in visible) return selectSection(visible.first())
        selectedSection = section
        val index = sectionViewOrder.indexOf(section)
        for (i in 0 until binding.mediaSectionContainer.childCount) {
            binding.mediaSectionContainer.getChildAt(i).isVisible = i == index
        }

        when (section) {
            MediaSection.OVERVIEW -> overviewSection.select()
            MediaSection.RELATIONS -> relationSection.select()
            MediaSection.RECOMMENDATIONS -> recommendationsSection.select()
            MediaSection.STATS -> statsSection.select()
            MediaSection.CHARACTERS -> characterSection.select()
            MediaSection.STAFF -> staffSection.select()
            MediaSection.FEED -> feedSection.select()
            MediaSection.REVIEWS -> reviewSection.select()
        }
    }

    private fun observeMedia() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    mediaViewModel.state.collect { state ->
                        when (primaryLoadPresentation(state)) {
                            PrimaryLoadPresentation.LOADING, PrimaryLoadPresentation.ERROR -> renderPrimaryState(state)
                            PrimaryLoadPresentation.CONTENT -> {
                                val success = state as MediaViewModel.UiState.Success
                                renderPrimaryState(state)
                                model = success.media
                                mediaType = success.media.type
                                bannerMedia.value = success.media
                                activity?.invalidateOptionsMenu()
                                updateMenu()
                            }
                        }
                    }
                }
                launch {
                    combine(mediaViewModel.favouriteFlag, mediaViewModel.favouriteLoading) { flag, loading ->
                        FavouriteWidgetRenderState.fromFlag(flag, model?.isFavourite ?: false, loading)
                    }.collect { favouriteWidget?.render(it) }
                }
            }
        }
    }
    private fun renderPrimaryState(state: MediaViewModel.UiState) {
        primaryState.value = state
        binding.mediaStateContent.isVisible = state !is MediaViewModel.UiState.Success
    }

    private fun retryMedia() {
        renderPrimaryState(MediaViewModel.UiState.Loading)
        loadMedia()
    }

    private fun loadMedia() {
        param?.let { mediaViewModel.load(it.mediaId, it.mediaType, settings.displayAdultContent) }
    }

    @Deprecated("Deprecated in Java")
    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        inflater.inflate(R.menu.media_base_menu, menu)
        val authenticated = settings.isAuthenticated
        menu.findItem(R.id.action_favourite).isVisible = authenticated
        menu.findItem(R.id.action_manage).isVisible = authenticated
        malMenuItem = menu.findItem(R.id.action_mal)
        favouriteWidget = menu.findItem(R.id.action_favourite).actionView as? FavouriteToolbarWidget
        favouriteWidget?.setTheme(settings.theme)
        favouriteWidget?.setOnToggleAction {
            param?.let { mediaViewModel.toggleFavouriteMedia(it.mediaId, mediaType) }
        }
        updateMenu()
        super.onCreateOptionsMenu(menu, inflater)
    }

    @Deprecated("Deprecated in Java")
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            requireActivity().onBackPressedDispatcher.onBackPressed()
            return true
        }
        val current = model ?: return super.onOptionsItemSelected(item)
        when (item.itemId) {
            R.id.action_manage -> {
                mediaActionUtil = MediaActionUtil.Builder().setId(current.id).build(requireActivity())
                mediaActionUtil?.startSeriesAction()
                return true
            }
            R.id.action_share -> {
                val share = Intent(Intent.ACTION_SEND).apply {
                    putExtra(Intent.EXTRA_TEXT, String.format(Locale.getDefault(), "%s - %s", current.titleUserPreferred ?: "", current.siteUrl))
                    type = "text/plain"
                }
                startActivity(Intent.createChooser(share, getString(R.string.abc_shareactionprovider_share_with)))
                return true
            }
            R.id.action_mal -> {
                mediaType?.let { type ->
                    val url = "https://myanimelist.net/${type.lowercase(Locale.getDefault())}/${current.idMal}"
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW, Uri.parse(url)), getString(R.string.abc_shareactionprovider_share_with)))
                }
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    private fun updateMenu() {
        model?.let { current ->
            malMenuItem?.isVisible = (current.idMal ?: 0) > 0
            favouriteWidget?.render(FavouriteWidgetRenderState.fromFlag(mediaViewModel.favouriteFlag.value, current.isFavourite, mediaViewModel.favouriteLoading.value))
        }
    }

    private fun openBrowse(key: String, value: String) {
        val args = Bundle().apply {
            putString(KeyUtil.arg_mediaType, mediaType)
            putStringArrayList(key, arrayListOf(value))
            putInt(KeyUtil.arg_page_limit, KeyUtil.PAGING_LIMIT)
            if (!settings.displayAdultContent) putBoolean(KeyUtil.arg_isAdult, false)
            putString(KeyUtil.arg_activity_tag, value)
            putParcelable(KeyUtil.arg_media_util, MediaBrowseUtil().setCompactType(true).setBasicFilter(true).setFilterEnabled(true))
        }
        findNavController().navigateToMediaBrowse(args)
    }

    private fun openRank(rank: MediaRank, media: Media) {
        val args = Bundle().apply {
            putString(KeyUtil.arg_mediaType, media.type)
            putString(KeyUtil.arg_format, rank.format)
            putString(KeyUtil.arg_sort, if (rank.type == KeyUtil.RATED) KeyUtil.SCORE + KeyUtil.DESC else KeyUtil.POPULARITY + KeyUtil.DESC)
            if (!rank.isAllTime) {
                if (media.type == KeyUtil.MANGA) {
                    if (rank.year > 0) putString(KeyUtil.arg_startDateLike, "${rank.year}%")
                } else {
                    if (rank.year > 0) putInt(KeyUtil.arg_seasonYear, rank.year)
                    rank.season?.let { putString(KeyUtil.arg_season, it) }
                }
            }
            putInt(KeyUtil.arg_page_limit, KeyUtil.PAGING_LIMIT)
            if (!settings.displayAdultContent) putBoolean(KeyUtil.arg_isAdult, false)
            putString(KeyUtil.arg_activity_tag, rank.localizedTypeHtmlPlainTitle(requireContext()))
            putParcelable(KeyUtil.arg_media_util, MediaBrowseUtil().setCompactType(true).setFilterEnabled(false))
        }
        findNavController().navigateToMediaBrowse(args)
    }

    private fun openCoverPreview(url: String) {
        startActivity(
            ImagePreviewActivity.newIntent(
                requireContext(),
                ImagePreviewScreenParam(url = url),
            ),
        )
    }
    private fun openTrailer(param: TrailerScreenParam) {
        if (!param.site.equals("youtube", ignoreCase = true)) return
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(RegexUtil.buildYoutube(param.trailerId))))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(requireContext(), R.string.init_youtube_missing, Toast.LENGTH_SHORT).show()
        }
    }

    private fun longPressMedia(media: MediaBase) = longPressMedia(media.id)

    private fun longPressMedia(mediaId: Long) {
        if (!settings.isAuthenticated) {
            Toast.makeText(requireContext(), R.string.info_login_req, Toast.LENGTH_SHORT).show()
            return
        }
        mediaActionUtil = MediaActionUtil.Builder().setId(mediaId).build(requireActivity())
        mediaActionUtil?.startSeriesAction()
    }

    private fun handleReviewImageAction(action: ReviewImageAction, review: ReviewRecord) {
        when (action) {
            ReviewImageAction.OPEN_MEDIA -> review.media?.let { navigateToMedia(MediaScreenParam(it.id, it.type)) }
            ReviewImageAction.OPEN_PROFILE -> review.user?.id?.let { navigateToProfile(UserScreenParam(it)) }
            ReviewImageAction.LONG_PRESS_MEDIA -> review.media?.id?.let(::longPressMedia)
        }
    }

    private fun openReview(review: ReviewRecord) {
        val current = param ?: return
        val type = current.mediaType?.let { runCatching { MediaType.valueOf(it) }.getOrNull() }
        val isCurrentReview =
            reviewViewModel.currentSectionState(current.mediaId, type)
                ?.content
                ?.pageData
                ?.any { it.id == review.id } == true
        if (!isCurrentReview || childFragmentManager.findFragmentByTag(BottomReviewReader.TAG) != null) return
        BottomReviewReader
            .Builder()
            .setReview(review)
            .setTitle(R.string.drawer_title_reviews)
            .build()
            .show(childFragmentManager, BottomReviewReader.TAG)
    }

    private fun editFeed(item: FeedItemUiModel) {
        BottomSheetComposer.Builder().setUserActivity(item).setRequestMode(KeyUtil.MUT_SAVE_TEXT_FEED).setTitle(R.string.edit_status_title).build().show(parentFragmentManager, "feed_editor")
    }

    private fun showLikes(item: FeedItemUiModel) {
        val likes = item.likes.orEmpty().map { it.toUserBase() }
        if (likes.isEmpty()) {
            Toast.makeText(requireContext(), R.string.text_no_likes, Toast.LENGTH_SHORT).show()
        } else {
            BottomSheetUsers.Builder()
                .setModel(likes)
                .setOnUserClick(::navigateToProfile)
                .setTitle(R.string.title_bottom_sheet_likes)
                .build()
                .show(parentFragmentManager, "feed_likes")
        }
    }

    private fun showCopiedMessage() {
        Toast.makeText(requireContext(), R.string.text_url_copied_to_clipboard, Toast.LENGTH_SHORT).show()
    }

    override fun onDestroyView() {
        favouriteWidget?.setOnToggleAction(null)
        favouriteWidget = null
        mediaActionUtil?.onDestroy()
        mediaActionUtil = null
        retainedSectionState = Bundle().also(::saveSectionViewports)
        clearSections()
        binding.mediaBanner.disposeComposition()
        binding.mediaSectionChips.disposeComposition()
        binding.mediaStateContent.disposeComposition()
        bannerMedia.value = null
        primaryState.value = mediaViewModel.state.value
        _binding = null
        super.onDestroyView()
    }

    private fun clearSections() {
        overviewSection.clear()
        statsSection.clear()
        relationSection.destroyView()
        staffSection.destroyView()
        characterSection.destroyView()
        recommendationsSection.destroyView()
        feedSection.destroyView()
        reviewSection.destroyView()
    }
}

@androidx.compose.runtime.Composable
private fun MediaBannerContent(media: MediaDetailRecord?) {
    val title = media?.titleUserPreferred?.takeIf(String::isNotBlank)
    Box(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        AniTrendImage(
            model = media?.bannerImage,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, MaterialTheme.colorScheme.surfaceContainerLowest),
                    ),
                ),
        )
        title?.let {
            Text(
                text = it,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(AniTrendLayout.screenInset)
                    .widthIn(max = AniTrendLayout.proseMaxWidth)
                    .semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@androidx.compose.runtime.Composable
private fun MediaDetailLoadingPlaceholder() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AniTrendLayout.relatedSpacing),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.large),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.medium),
        )
        repeat(3) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.medium),
            )
        }
    }
}
