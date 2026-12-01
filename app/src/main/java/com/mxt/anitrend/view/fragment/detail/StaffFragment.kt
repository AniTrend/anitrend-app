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
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringArrayResource
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mxt.anitrend.R
import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.base.custom.view.widget.FavouriteToolbarWidget
import com.mxt.anitrend.base.custom.view.widget.FavouriteWidgetRenderState
import com.mxt.anitrend.data.DatabaseHelper
import com.mxt.anitrend.databinding.FragmentStaffBinding
import com.mxt.anitrend.ui.detail.projectGroupedMediaSeriesRows
import com.mxt.anitrend.ui.detail.projectStaffCharacterRoleRows
import com.mxt.anitrend.extension.serializable
import com.mxt.anitrend.model.entity.base.CharacterStaffBase
import com.mxt.anitrend.model.entity.anilist.edge.MediaEdge
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.model.entity.group.RecyclerItem
import com.mxt.anitrend.navigation.extension.navigateToCharacter
import com.mxt.anitrend.navigation.extension.navigateToMedia
import com.mxt.anitrend.navigation.model.MediaScreenParam
import com.mxt.anitrend.navigation.extension.screenParam
import com.mxt.anitrend.navigation.model.CharacterScreenParam
import com.mxt.anitrend.util.markdown.createRouteMarkwon
import com.mxt.anitrend.navigation.model.StaffScreenParam
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.util.CompatUtil
import com.mxt.anitrend.util.DialogUtil
import com.mxt.anitrend.util.KeyUtil

import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.util.collection.GroupingUtil
import com.mxt.anitrend.util.media.MediaActionUtil
import com.mxt.anitrend.view.SingleChoiceFilterChips
import com.mxt.anitrend.viewmodel.MediaAnimeRoleViewModel
import com.mxt.anitrend.viewmodel.MediaFormatViewModel
import com.mxt.anitrend.viewmodel.MediaStaffRoleViewModel
import com.mxt.anitrend.viewmodel.StaffOverviewViewModel
import com.mxt.anitrend.viewmodel.StaffViewModel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import java.util.Locale

/**
 * Unified Staff destination. Former pager pages are local screen sections,
 * not child fragments or a replacement pager.
 */
@Suppress("TooManyFunctions") // Lifecycle, navigation, and staff section rendering stay centralized.
class StaffFragment : Fragment() {

    private enum class Section {
        OVERVIEW,
        ANIME_ROLES,
        MEDIA_ROLES,
        STAFF_ROLES,
    }

    /** Argument and saved-state helpers for the staff destination. */
    companion object {
        private const val KEY_SECTION = "staff.section"
        private const val KEY_ON_LIST = "staff.on_list"
        private const val KEY_SECTION_VIEWPORTS = "staff.section_viewports"

        /** Reads the staff identity from typed or legacy arguments. */
        fun fromBundle(bundle: Bundle?): StaffScreenParam? = resolve(
            typed = bundle?.screenParam<StaffScreenParam>(),
            legacyId = bundle?.getLong(KeyUtil.arg_id) ?: 0L,
        )

        @VisibleForTesting
        internal fun resolve(typed: StaffScreenParam?, legacyId: Long): StaffScreenParam? {
            typed?.takeIf { it.staffId > 0L }?.let { return it }
            return legacyId.takeIf { it > 0L }?.let(::StaffScreenParam)
        }
    }

    private var _binding: FragmentStaffBinding? = null
    private val binding get() = _binding!!

    private var staffId = 0L
    private var onList: Boolean? = null
    private var model: com.mxt.anitrend.domain.model.StaffRecord? = null
    private var selectedSection by mutableStateOf(Section.OVERVIEW)

    private var retainedSectionState: Bundle? = null
    private var mediaActionUtil: MediaActionUtil? = null
    private var favouriteWidget: FavouriteToolbarWidget? = null

    private val settings: Settings by inject()
    private val databaseHelper: DatabaseHelper by inject()
    private val staffViewModel: StaffViewModel by viewModel()
    private val overviewViewModel: StaffOverviewViewModel by viewModel()
    private val animeRolesViewModel: MediaAnimeRoleViewModel by viewModel()
    private val mediaRolesViewModel: MediaFormatViewModel by viewModel()
    private val staffRolesViewModel: MediaStaffRoleViewModel by viewModel()

    private lateinit var overviewSection: StaffOverviewSection
    private lateinit var animeRolesSection: DetailListSection
    private lateinit var mediaRolesSection: DetailListSection
    private lateinit var staffRolesSection: DetailListSection

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        staffId = fromBundle(arguments)?.staffId ?: 0L
        onList = arguments?.serializable<Boolean>(KeyUtil.arg_onList)
        selectedSection = savedInstanceState?.getString(KEY_SECTION)
            ?.let { runCatching { Section.valueOf(it) }.getOrNull() }
            ?: Section.OVERVIEW
        if (savedInstanceState?.containsKey(KEY_ON_LIST) == true) {
            onList =
                when (savedInstanceState.getString(KEY_ON_LIST)) {
                    "true" -> true
                    "false" -> false
                    else -> null
                }
        }
        retainedSectionState = savedInstanceState?.getBundle(KEY_SECTION_VIEWPORTS)
        setHasOptionsMenu(true)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentStaffBinding.inflate(inflater, container, false)
        overviewSection = StaffOverviewSection(
            onRetry = ::retryOverview,
            markwon = createRouteMarkwon(requireActivity()),
            onImagePreview = { image, error ->
                CompatUtil.imagePreview(binding.root, image, error)
            },
        )
        animeRolesSection = createAnimeRolesSection()
        mediaRolesSection = createMediaRolesSection()
        staffRolesSection = createStaffRolesSection()

        addSectionView(overviewSection.createView(inflater, binding.staffSectionContainer))
        addSectionView(animeRolesSection.createView(inflater, binding.staffSectionContainer))
        addSectionView(mediaRolesSection.createView(inflater, binding.staffSectionContainer))
        addSectionView(staffRolesSection.createView(inflater, binding.staffSectionContainer))

        binding.staffSectionChips.apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                    val titles = stringArrayResource(R.array.staff_page_titles)
                    SingleChoiceFilterChips(
                        options = Section.entries,
                        selected = selectedSection,
                        label = { titles[it.ordinal] },
                        onSelected = ::selectSection,
                    )
                }
            }
        }
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        observeStaff()
        observeOverview()
        observeAnimeRoles()
        observeMediaRoles()
        observeStaffRoles()
        val restoredState = retainedSectionState
        animeRolesSection.restoreState(restoredState, "staff.anime_roles")
        mediaRolesSection.restoreState(restoredState, "staff.media_roles")
        staffRolesSection.restoreState(restoredState, "staff.staff_roles")
        retainedSectionState = null
        selectSection(selectedSection)
    }

    private fun observeStaff() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    staffViewModel.state.collect { state ->
                        if (state is StaffViewModel.UiState.Success) {
                            model = state.staff
                        } else if (state is StaffViewModel.UiState.Error) {
                            Toast.makeText(requireContext(), state.message, android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                launch {
                    combine(
                        staffViewModel.favouriteFlag,
                        staffViewModel.favouriteLoading,
                    ) { flag, loading ->
                        FavouriteWidgetRenderState.fromFlag(
                            flag = flag,
                            fallbackIsFavourite = model?.isFavourite ?: false,
                            isLoading = loading,
                        )
                    }.collect { favouriteWidget?.render(it) }
                }
            }
        }
    }

    private fun observeOverview() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                overviewViewModel.state.collect { state ->
                    when (state) {
                        is StaffOverviewViewModel.UiState.Loading -> overviewSection.renderLoading()
                        is StaffOverviewViewModel.UiState.Success -> overviewSection.render(state.staff)
                        is StaffOverviewViewModel.UiState.Error -> overviewSection.renderError(state.message)
                    }
                }
            }
        }
    }

    private fun observeAnimeRoles() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                animeRolesViewModel.state.collect { state ->
                    val current = animeRolesViewModel.currentSectionState(animeRolesQuery())
                    if (
                        selectedSection != Section.ANIME_ROLES ||
                        current?.emissionIdentity !== state
                    ) {
                        return@collect
                    }
                    when (state) {
                        is MediaAnimeRoleViewModel.UiState.Loading -> animeRolesSection.renderLoading()
                        is MediaAnimeRoleViewModel.UiState.Success ->
                            animeRolesSection.renderSnapshot(
                                projectAnimeRoleRows(state.content.connection?.edges.orEmpty()),
                                current.pageInfo,
                                state.isEmpty,
                                state,
                            )
                        is MediaAnimeRoleViewModel.UiState.Error -> animeRolesSection.renderError(state.message)
                    }
                }
            }
        }
    }

    private fun observeMediaRoles() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                mediaRolesViewModel.state.collect { state ->
                    val currentQueryState = mediaRolesViewModel.currentSectionState(mediaRolesQuery())
                    if (
                        selectedSection != Section.MEDIA_ROLES ||
                        currentQueryState?.emissionIdentity !== state
                    ) {
                        return@collect
                    }
                    when (state) {
                        is MediaFormatViewModel.UiState.Loading -> mediaRolesSection.renderLoading()
                        is MediaFormatViewModel.UiState.Success ->
                            mediaRolesSection.renderSnapshot(
                                projectMediaRows(state.items),
                                state.pageInfo,
                                state.isEmpty,
                                state,
                            )
                        is MediaFormatViewModel.UiState.Error -> mediaRolesSection.renderError(state.message)
                    }
                }
            }
        }
    }

    private fun observeStaffRoles() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                staffRolesViewModel.state.collect { state ->
                    val current = staffRolesViewModel.currentSectionState(staffRolesQuery())
                    if (
                        selectedSection != Section.STAFF_ROLES ||
                        current?.emissionIdentity !== state
                    ) {
                        return@collect
                    }
                    when (state) {
                        is MediaStaffRoleViewModel.UiState.Loading -> staffRolesSection.renderLoading()
                        is MediaStaffRoleViewModel.UiState.Success ->
                            staffRolesSection.renderSnapshot(
                                projectStaffRoleRows(state.content.connection?.edges.orEmpty()),
                                current.pageInfo,
                                state.isEmpty,
                                state,
                            )
                        is MediaStaffRoleViewModel.UiState.Error -> staffRolesSection.renderError(state.message)
                    }
                }
            }
        }
    }

    private fun selectSection(section: Section) {
        if (!::overviewSection.isInitialized) return
        selectedSection = section
        for (index in 0 until binding.staffSectionContainer.childCount) {
            binding.staffSectionContainer.getChildAt(index).visibility =
                if (index == section.ordinal) View.VISIBLE else View.GONE
        }
        when (section) {
            Section.OVERVIEW -> overviewViewModel.load(staffId)
            Section.ANIME_ROLES -> activateAnimeRolesSection()
            Section.MEDIA_ROLES -> activateMediaRolesSection()
            Section.STAFF_ROLES -> activateStaffRolesSection()
        }
    }

    private fun addSectionView(view: View) {
        binding.staffSectionContainer.addView(view)
    }

    private fun currentScoreFormat(): String? = if (settings.isAuthenticated) databaseHelper.currentUser?.mediaListOptions?.scoreFormat else null

    private fun mediaRolesQuery() = MediaFormatViewModel.Query(
        owner = MediaFormatViewModel.Owner.Staff(staffId, onList),
        mediaType = MediaType.MANGA,
    )

    private fun animeRolesQuery() = MediaAnimeRoleViewModel.Query(staffId, onList)

    private fun staffRolesQuery() = MediaStaffRoleViewModel.Query(staffId, onList)

    private fun projectAnimeRoleRows(edges: List<MediaEdge>) = projectStaffCharacterRoleRows(
        GroupingUtil.groupCharactersByYear(edges, null),
        ::openCharacter,
    )

    private fun projectStaffRoleRows(edges: List<MediaEdge>) = projectGroupedMediaSeriesRows(
        context = requireContext(),
        scoreFormat = currentScoreFormat(),
        items = GroupingUtil.groupMediaByStaffRole(edges, null),
        onMediaClick = ::openMedia,
        onMediaLongClick = { _, media -> longPressMedia(media) },
    )

    private fun activateAnimeRolesSection() {
        val query = animeRolesQuery()
        val state = animeRolesViewModel.currentSectionState(query)
        if (state == null) {
            animeRolesSection.resetForQuery()
        } else {
            animeRolesSection.bindQueryState(
                items = projectAnimeRoleRows(state.content?.connection?.edges.orEmpty()),
                pageInfo = state.pageInfo,
                currentPage = state.currentPage,
                hasLoaded = state.hasLoaded,
                isLoading = state.isLoading,
                errorMessage = state.errorMessage,
                canRequestNextPage = state.canRequestNextPage,
                emissionIdentity = state.emissionIdentity,
            )
        }
        animeRolesSection.select()
    }

    private fun activateStaffRolesSection() {
        val query = staffRolesQuery()
        val state = staffRolesViewModel.currentSectionState(query)
        if (state == null) {
            staffRolesSection.resetForQuery()
        } else {
            staffRolesSection.bindQueryState(
                items = projectStaffRoleRows(state.content?.connection?.edges.orEmpty()),
                pageInfo = state.pageInfo,
                currentPage = state.currentPage,
                hasLoaded = state.hasLoaded,
                isLoading = state.isLoading,
                errorMessage = state.errorMessage,
                canRequestNextPage = state.canRequestNextPage,
                emissionIdentity = state.emissionIdentity,
            )
        }
        staffRolesSection.select()
    }

    private fun activateMediaRolesSection() {
        val state = mediaRolesViewModel.currentSectionState(mediaRolesQuery())
        if (state == null) {
            mediaRolesSection.resetForQuery()
        } else {
            mediaRolesSection.bindQueryState(
                items = projectMediaRows(state.content.orEmpty()),
                pageInfo = state.pageInfo,
                currentPage = state.currentPage,
                hasLoaded = state.hasLoaded,
                isLoading = state.isLoading,
                errorMessage = state.errorMessage,
                canRequestNextPage = state.canRequestNextPage,
                emissionIdentity = state.emissionIdentity,
            )
        }
        mediaRolesSection.select()
    }

    private fun projectMediaRows(items: List<RecyclerItem>) = projectGroupedMediaSeriesRows(
        context = requireContext(),
        scoreFormat = currentScoreFormat(),
        items = items,
        onMediaClick = ::openMedia,
        onMediaLongClick = { _, media -> longPressMedia(media) },
    )

    private fun createAnimeRolesSection(): DetailListSection = DetailListSection(
        onLoadPage = { page -> animeRolesViewModel.load(animeRolesQuery(), page) },
    )

    private fun createMediaRolesSection(): DetailListSection = DetailListSection(
        onLoadPage = { page -> mediaRolesViewModel.load(mediaRolesQuery(), page) },
    )

    private fun createStaffRolesSection(): DetailListSection = DetailListSection(
        onLoadPage = { page -> staffRolesViewModel.load(staffRolesQuery(), page) },
    )

    private fun openCharacter(target: View, item: CharacterStaffBase) {
        navigateToCharacter(CharacterScreenParam(item.character.id))
    }

    private fun openMedia(target: View, media: MediaBase) {
        navigateToMedia(MediaScreenParam(media.id, media.type))
    }

    private fun longPressMedia(media: MediaBase) {
        if (!settings.isAuthenticated) {
            Toast.makeText(requireContext(), R.string.info_login_req, android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        mediaActionUtil = MediaActionUtil.Builder().setId(media.id).build(requireActivity())
        mediaActionUtil?.startSeriesAction()
    }

    private fun retryOverview() = overviewViewModel.load(staffId)

    override fun onStart() {
        super.onStart()
        staffViewModel.load(staffId)
    }

    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        inflater.inflate(R.menu.staff_menu, menu)
        val favourite = menu.findItem(R.id.action_favourite)
        val filter = menu.findItem(R.id.action_filter)
        val onMyList = menu.findItem(R.id.action_on_my_list)
        favourite.isVisible = settings.isAuthenticated
        filter.isVisible = settings.isAuthenticated
        onMyList.isVisible = settings.isAuthenticated
        if (favourite.isVisible) {
            favouriteWidget = favourite.actionView as? FavouriteToolbarWidget
            favouriteWidget?.setTheme(settings.theme)
            favouriteWidget?.setOnToggleAction { staffViewModel.toggleFavouriteStaff(staffId) }
            favouriteWidget?.render(
                FavouriteWidgetRenderState.fromFlag(
                    staffViewModel.favouriteFlag.value,
                    model?.isFavourite ?: false,
                    staffViewModel.favouriteLoading.value,
                ),
            )
        }
        super.onCreateOptionsMenu(menu, inflater)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_share -> {
                val current = model ?: return super.onOptionsItemSelected(item)
                val send = Intent(Intent.ACTION_SEND).apply {
                    putExtra(Intent.EXTRA_TEXT, String.format(Locale.getDefault(), "%s - %s", current.name, current.siteUrl.orEmpty()))
                    type = "text/plain"
                }
                startActivity(Intent.createChooser(send, getString(R.string.abc_shareactionprovider_share_with)))
                return true
            }
            R.id.action_on_my_list -> {
                val selectedIndex = when (onList) {
                    null -> 0
                    false -> 1
                    true -> 2
                }
                DialogUtil.createSelection(
                    context = requireActivity(),
                    title = R.string.app_filter_on_list,
                    selectedIndex = selectedIndex,
                    selectableItems = CompatUtil.getStringList(requireActivity(), R.array.on_list_values),
                    onPositive = { index ->
                        val selectedOnList =
                            when (index) {
                                0 -> null
                                1 -> false
                                else -> true
                            }
                        val queryChanged = onList != selectedOnList
                        onList = selectedOnList
                        refreshSelectedSection(queryChanged)
                    },
                )
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    private fun refreshSelectedSection(queryChanged: Boolean = false) {
        if (queryChanged) {
            animeRolesViewModel.invalidate()
            staffRolesViewModel.invalidate()
            animeRolesSection.resetForQuery()
            mediaRolesSection.resetForQuery()
            staffRolesSection.resetForQuery()
        }
        when (selectedSection) {
            Section.OVERVIEW -> overviewViewModel.load(staffId)
            Section.ANIME_ROLES -> if (queryChanged) activateAnimeRolesSection() else animeRolesSection.refresh()
            Section.MEDIA_ROLES -> if (queryChanged) activateMediaRolesSection() else mediaRolesSection.refresh()
            Section.STAFF_ROLES -> if (queryChanged) activateStaffRolesSection() else staffRolesSection.refresh()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(KEY_SECTION, selectedSection.name)
        outState.putString(KEY_ON_LIST, onList?.toString())
        outState.putBundle(
            KEY_SECTION_VIEWPORTS,
            if (_binding != null) Bundle().also(::saveSectionViewports) else retainedSectionState,
        )
        super.onSaveInstanceState(outState)
    }

    private fun saveSectionViewports(outState: Bundle) {
        animeRolesSection.saveState(outState, "staff.anime_roles")
        mediaRolesSection.saveState(outState, "staff.media_roles")
        staffRolesSection.saveState(outState, "staff.staff_roles")
    }

    override fun onDestroyView() {
        mediaActionUtil?.onDestroy()
        mediaActionUtil = null
        favouriteWidget?.setOnToggleAction(null)
        favouriteWidget = null
        retainedSectionState = Bundle().also(::saveSectionViewports)
        overviewSection.destroyView()
        animeRolesSection.destroyView()
        mediaRolesSection.destroyView()
        staffRolesSection.destroyView()
        _binding = null
        super.onDestroyView()
    }
}
