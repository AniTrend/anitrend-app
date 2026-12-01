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
import com.mxt.anitrend.model.entity.anilist.edge.MediaEdge
import com.mxt.anitrend.base.custom.view.widget.FavouriteToolbarWidget
import com.mxt.anitrend.base.custom.view.widget.FavouriteWidgetRenderState
import com.mxt.anitrend.data.DatabaseHelper
import com.mxt.anitrend.databinding.FragmentCharacterBinding
import com.mxt.anitrend.ui.detail.projectCharacterActorRows
import com.mxt.anitrend.ui.detail.projectGroupedMediaSeriesRows
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.model.entity.base.StaffBase
import com.mxt.anitrend.model.entity.group.RecyclerItem
import com.mxt.anitrend.navigation.extension.navigateToStaff
import com.mxt.anitrend.navigation.extension.navigateToMedia
import com.mxt.anitrend.navigation.model.MediaScreenParam
import com.mxt.anitrend.navigation.extension.screenParam
import com.mxt.anitrend.navigation.model.CharacterScreenParam
import com.mxt.anitrend.navigation.model.StaffScreenParam
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.util.markdown.createRouteMarkwon
import com.mxt.anitrend.util.KeyUtil

import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.util.media.MediaActionUtil
import com.mxt.anitrend.view.SingleChoiceFilterChips
import com.mxt.anitrend.viewmodel.CharacterActorsViewModel
import com.mxt.anitrend.viewmodel.CharacterOverviewViewModel
import com.mxt.anitrend.viewmodel.CharacterViewModel
import com.mxt.anitrend.viewmodel.MediaFormatViewModel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import java.util.Locale

/**
 * Unified Character destination.
 *
 * The four former pager pages are local screen sections. Each section is a
 * view-only renderer backed by the parent Fragment's ViewModels. No child
 * FragmentManager or replacement pager is used.
 */
@Suppress("TooManyFunctions") // Lifecycle, navigation, and section rendering stay centralized.
class CharacterFragment : Fragment() {

    private enum class Section {
        OVERVIEW,
        ANIME_ROLES,
        MANGA_ROLES,
        ACTOR_ROLES,
    }

    /** Argument helpers for the character destination. */
    companion object {
        private const val KEY_SECTION = "character.section"
        private const val KEY_SECTION_VIEWPORTS = "character.section_viewports"

        /** Reads the character identity from typed or legacy arguments. */
        fun fromBundle(bundle: Bundle?): CharacterScreenParam? = resolve(
            typed = bundle?.screenParam<CharacterScreenParam>(),
            legacyId = bundle?.getLong(KeyUtil.arg_id) ?: 0L,
        )

        @VisibleForTesting
        internal fun resolve(typed: CharacterScreenParam?, legacyId: Long): CharacterScreenParam? {
            typed?.let { return it.takeIf { param -> param.characterId > 0L } }
            return legacyId.takeIf { it > 0L }?.let(::CharacterScreenParam)
        }
    }

    private var _binding: FragmentCharacterBinding? = null
    private val binding get() = _binding!!

    private var characterId = 0L
    private var model: com.mxt.anitrend.domain.model.CharacterRecord? = null
    private var selectedSection by mutableStateOf(Section.OVERVIEW)

    private var retainedSectionState: Bundle? = null
    private var favouriteWidget: FavouriteToolbarWidget? = null
    private var mediaActionUtil: MediaActionUtil? = null

    private val settings: Settings by inject()
    private val databaseHelper: DatabaseHelper by inject()
    private val characterViewModel: CharacterViewModel by viewModel()
    private val overviewViewModel: CharacterOverviewViewModel by viewModel()
    private val actorsViewModel: CharacterActorsViewModel by viewModel()
    private val mediaFormatViewModel: MediaFormatViewModel by viewModel()

    private lateinit var overviewSection: CharacterOverviewSection
    private lateinit var animeSection: DetailListSection
    private lateinit var mangaSection: DetailListSection
    private lateinit var actorsSection: DetailListSection

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        characterId = fromBundle(arguments)?.characterId ?: 0L
        selectedSection = savedInstanceState?.getString(KEY_SECTION)
            ?.let { runCatching { Section.valueOf(it) }.getOrNull() }
            ?: Section.OVERVIEW
        retainedSectionState = savedInstanceState?.getBundle(KEY_SECTION_VIEWPORTS)
        setHasOptionsMenu(true)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentCharacterBinding.inflate(inflater, container, false)
        overviewSection = CharacterOverviewSection(
            onRetry = ::retryOverview,
            markwon = createRouteMarkwon(requireActivity()),
            onImagePreview = { image, error ->
                com.mxt.anitrend.util.CompatUtil.imagePreview(binding.root, image, error)
            },
        )
        animeSection = createMediaSection(characterMediaQuery(MediaType.ANIME))
        mangaSection = createMediaSection(characterMediaQuery(MediaType.MANGA))
        actorsSection = createActorsSection()

        addSectionView(overviewSection.createView(inflater, binding.characterSectionContainer))
        addSectionView(animeSection.createView(inflater, binding.characterSectionContainer))
        addSectionView(mangaSection.createView(inflater, binding.characterSectionContainer))
        addSectionView(actorsSection.createView(inflater, binding.characterSectionContainer))

        binding.characterSectionChips.apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                    val titles = stringArrayResource(R.array.character_page_titles)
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

        observeCharacter()
        observeOverview()
        observeMedia()
        observeActors()
        val restoredState = retainedSectionState
        animeSection.restoreState(restoredState, "character.anime")
        mangaSection.restoreState(restoredState, "character.manga")
        actorsSection.restoreState(restoredState, "character.actors")
        retainedSectionState = null
        selectSection(selectedSection)
    }

    private fun observeCharacter() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    characterViewModel.state.collect { state ->
                        when (state) {
                            is CharacterViewModel.UiState.Loading -> Unit
                            is CharacterViewModel.UiState.Success -> {
                                model = state.character
                            }
                            is CharacterViewModel.UiState.Error -> {
                                Toast.makeText(requireContext(), state.message, android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
                launch {
                    combine(
                        characterViewModel.favouriteFlag,
                        characterViewModel.favouriteLoading,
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
                        is CharacterOverviewViewModel.UiState.Loading -> overviewSection.renderLoading()
                        is CharacterOverviewViewModel.UiState.Success -> overviewSection.render(state.character)
                        is CharacterOverviewViewModel.UiState.Error -> overviewSection.renderError(state.message)
                    }
                }
            }
        }
    }

    private fun observeMedia() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                mediaFormatViewModel.state.collect { state ->
                    val selectedMediaSection =
                        when (selectedSection) {
                            Section.ANIME_ROLES -> animeSection to characterMediaQuery(MediaType.ANIME)
                            Section.MANGA_ROLES -> mangaSection to characterMediaQuery(MediaType.MANGA)
                            else -> return@collect
                        }
                    val (section, query) = selectedMediaSection
                    val currentQueryState = mediaFormatViewModel.currentSectionState(query)
                    if (currentQueryState?.emissionIdentity !== state) return@collect
                    when (state) {
                        is MediaFormatViewModel.UiState.Loading -> section.renderLoading()
                        is MediaFormatViewModel.UiState.Success ->
                            section.renderSnapshot(projectMediaRows(state.items), state.pageInfo, state.isEmpty, state)
                        is MediaFormatViewModel.UiState.Error -> section.renderError(state.message)
                    }
                }
            }
        }
    }

    private fun observeActors() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                actorsViewModel.state.collect { state ->
                    val current = actorsViewModel.currentSectionState(actorsQuery())
                    if (
                        selectedSection != Section.ACTOR_ROLES ||
                        current?.emissionIdentity !== state
                    ) {
                        return@collect
                    }
                    when (state) {
                        is CharacterActorsViewModel.UiState.Loading -> actorsSection.renderLoading()
                        is CharacterActorsViewModel.UiState.Success ->
                            actorsSection.renderSnapshot(
                                projectActorRows(state.content.connection?.edges.orEmpty()),
                                current.pageInfo,
                                state.isEmpty,
                                state,
                            )
                        is CharacterActorsViewModel.UiState.Error -> actorsSection.renderError(state.message)
                    }
                }
            }
        }
    }

    private fun selectSection(section: Section) {
        if (!::overviewSection.isInitialized) return
        selectedSection = section
        for (index in 0 until binding.characterSectionContainer.childCount) {
            binding.characterSectionContainer.getChildAt(index).visibility =
                if (index == section.ordinal) View.VISIBLE else View.GONE
        }
        when (section) {
            Section.OVERVIEW -> overviewViewModel.load(characterId)
            Section.ANIME_ROLES -> bindMediaSection(animeSection, characterMediaQuery(MediaType.ANIME))
            Section.MANGA_ROLES -> bindMediaSection(mangaSection, characterMediaQuery(MediaType.MANGA))
            Section.ACTOR_ROLES -> bindActorsSection()
        }
    }

    private fun addSectionView(view: View) {
        binding.characterSectionContainer.addView(view)
    }

    private fun currentScoreFormat(): String? = if (settings.isAuthenticated) databaseHelper.currentUser?.mediaListOptions?.scoreFormat else null

    private fun characterMediaQuery(mediaType: MediaType) = MediaFormatViewModel.Query(
        owner = MediaFormatViewModel.Owner.Character(characterId),
        mediaType = mediaType,
    )

    private fun bindMediaSection(section: DetailListSection, query: MediaFormatViewModel.Query) {
        val state = mediaFormatViewModel.currentSectionState(query)
        if (state == null) {
            section.resetForQuery()
        } else {
            section.bindQueryState(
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
        section.select()
    }

    private fun projectMediaRows(items: List<RecyclerItem>) = projectGroupedMediaSeriesRows(
        context = requireContext(),
        scoreFormat = currentScoreFormat(),
        items = items,
        onMediaClick = ::openMedia,
        onMediaLongClick = { _, media -> longPressMedia(media) },
    )

    private fun actorsQuery() = CharacterActorsViewModel.Query(characterId)

    private fun bindActorsSection() {
        val state = actorsViewModel.currentSectionState(actorsQuery())
        if (state == null) {
            actorsSection.resetForQuery()
        } else {
            actorsSection.bindQueryState(
                items = projectActorRows(state.content?.connection?.edges.orEmpty()),
                pageInfo = state.pageInfo,
                currentPage = state.currentPage,
                hasLoaded = state.hasLoaded,
                isLoading = state.isLoading,
                errorMessage = state.errorMessage,
                canRequestNextPage = state.canRequestNextPage,
                emissionIdentity = state.emissionIdentity,
            )
        }
        actorsSection.select()
    }

    private fun projectActorRows(edges: List<MediaEdge>) = projectCharacterActorRows(
        edges = edges,
        onMediaClick = { target, media ->
            if (target.id == R.id.container) openMedia(target, media)
        },
        onMediaLongClick = { target, media ->
            if (target.id == R.id.container) longPressMedia(media)
        },
        onStaffClick = ::openStaff,
    )

    private fun createMediaSection(query: MediaFormatViewModel.Query): DetailListSection = DetailListSection(
        onLoadPage = { page -> mediaFormatViewModel.load(query, page) },
    )

    private fun createActorsSection(): DetailListSection = DetailListSection(
        onLoadPage = { page -> actorsViewModel.load(actorsQuery(), page) },
    )
    private fun openMedia(target: View, media: MediaBase) {
        navigateToMedia(MediaScreenParam(media.id, media.type))
    }

    private fun openStaff(target: View, staff: StaffBase) {
        navigateToStaff(StaffScreenParam(staff.id))
    }

    private fun longPressMedia(media: MediaBase) {
        if (!settings.isAuthenticated) {
            Toast.makeText(requireContext(), R.string.info_login_req, android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        mediaActionUtil = MediaActionUtil.Builder().setId(media.id).build(requireActivity())
        mediaActionUtil?.startSeriesAction()
    }

    private fun retryOverview() = overviewViewModel.load(characterId)

    override fun onStart() {
        super.onStart()
        characterViewModel.load(characterId)
    }

    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        inflater.inflate(R.menu.custom_menu, menu)
        val favourite = menu.findItem(R.id.action_favourite)
        favourite.isVisible = settings.isAuthenticated
        if (favourite.isVisible) {
            favouriteWidget = favourite.actionView as? FavouriteToolbarWidget
            favouriteWidget?.setTheme(settings.theme)
            favouriteWidget?.setOnToggleAction { characterViewModel.toggleFavouriteCharacter(characterId) }
            favouriteWidget?.render(
                FavouriteWidgetRenderState.fromFlag(
                    characterViewModel.favouriteFlag.value,
                    model?.isFavourite ?: false,
                    characterViewModel.favouriteLoading.value,
                ),
            )
        }
        super.onCreateOptionsMenu(menu, inflater)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == R.id.action_share) {
            val current = model ?: return super.onOptionsItemSelected(item)
            val send = Intent(Intent.ACTION_SEND).apply {
                putExtra(Intent.EXTRA_TEXT, String.format(Locale.getDefault(), "%s - %s", current.name.orEmpty(), current.siteUrl.orEmpty()))
                type = "text/plain"
            }
            startActivity(Intent.createChooser(send, getString(R.string.abc_shareactionprovider_share_with)))
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(KEY_SECTION, selectedSection.name)
        outState.putBundle(
            KEY_SECTION_VIEWPORTS,
            if (_binding != null) Bundle().also(::saveSectionViewports) else retainedSectionState,
        )
        super.onSaveInstanceState(outState)
    }

    private fun saveSectionViewports(outState: Bundle) {
        animeSection.saveState(outState, "character.anime")
        mangaSection.saveState(outState, "character.manga")
        actorsSection.saveState(outState, "character.actors")
    }

    override fun onDestroyView() {
        mediaActionUtil?.onDestroy()
        mediaActionUtil = null
        favouriteWidget?.setOnToggleAction(null)
        favouriteWidget = null
        retainedSectionState = Bundle().also(::saveSectionViewports)
        overviewSection.destroyView()
        animeSection.destroyView()
        mangaSection.destroyView()
        actorsSection.destroyView()
        _binding = null
        super.onDestroyView()
    }
}
