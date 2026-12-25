package com.mxt.anitrend.view.fragment.list

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import com.mxt.anitrend.R
import com.mxt.anitrend.databinding.FragmentListBinding
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.media.MediaBrowseUtil
import com.mxt.anitrend.view.SingleChoiceFilterChips

internal fun resolveMangaIncomingArguments(
    currentArguments: Bundle?,
    savedInstanceState: Bundle?,
): Bundle = savedInstanceState?.getBundle(MangaFragment.STATE_INCOMING_ARGUMENTS)?.let { Bundle(it) }
    ?: currentArguments?.let { Bundle(it) }
    ?: Bundle()

internal fun saveMangaIncomingArguments(savedState: Bundle, incomingArguments: Bundle) {
    savedState.putBundle(MangaFragment.STATE_INCOMING_ARGUMENTS, Bundle(incomingArguments))
}

internal fun mangaSectionArguments(
    incomingArguments: Bundle,
    sectionSort: String?,
    filterEnabled: Boolean,
): Bundle = Bundle(incomingArguments).apply {
    putString(KeyUtil.arg_mediaType, KeyUtil.MANGA)
    sectionSort?.let { putString(KeyUtil.arg_sort, it) }
    if (!containsKey(KeyUtil.arg_page_limit)) {
        putInt(KeyUtil.arg_page_limit, KeyUtil.PAGING_LIMIT)
    }
    putParcelable(KeyUtil.arg_media_util, MediaBrowseUtil(filterEnabled))
}

/** Unified root-host destination for the former manga browse pager. */
class MangaFragment : MediaBrowseFragment() {
    private enum class Section(
        val title: Int,
        val sort: String?,
        val filterEnabled: Boolean,
    ) {
        MANGA_LIST(R.string.manga_title_manga_list, null, true),
        RECENTLY_ADDED(R.string.manga_title_recently_added, KeyUtil.ID + KeyUtil.DESC, false),
    }

    private lateinit var sectionChips: ComposeView
    private var section by mutableStateOf(Section.MANGA_LIST)
    private lateinit var incomingArguments: Bundle

    /** Saved-state helpers for the manga section selector. */
    companion object {
        private const val STATE_SECTION = "manga_section"
        internal const val STATE_INCOMING_ARGUMENTS = "manga_incoming_arguments"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        incomingArguments = resolveMangaIncomingArguments(arguments, savedInstanceState)
        section = savedInstanceState?.getString(STATE_SECTION)
            ?.let { raw -> runCatching { Section.valueOf(raw) }.getOrNull() }
            ?: Section.MANGA_LIST
        arguments = argumentsFor(section)
        super.onCreate(savedInstanceState)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val root = inflater.inflate(R.layout.fragment_media_sections, container, false)
        sectionChips = root.findViewById(R.id.media_section_chips)
        val listContainer = root.findViewById<ViewGroup>(R.id.media_list_container)
        val binding = FragmentListBinding.inflate(inflater, listContainer, true)
        setupListHost(binding)
        buildSectionSelector()
        return root
    }

    override fun onSaveInstanceState(outState: Bundle) {
        saveMangaIncomingArguments(outState, incomingArguments)
        outState.putString(STATE_SECTION, section.name)
        super.onSaveInstanceState(outState)
    }

    private fun buildSectionSelector() {
        sectionChips.apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                    SingleChoiceFilterChips(
                        options = Section.entries,
                        selected = section,
                        label = { stringResource(it.title) },
                        onSelected = ::selectSection,
                    )
                }
            }
        }
    }

    private fun selectSection(value: Section) {
        if (section == value) return
        section = value
        arguments = argumentsFor(value)
        applyBrowseConfiguration(arguments)
        activity?.invalidateOptionsMenu()
        resetBrowseContent()
        pageState.onRefreshPage()

        showLoading()
        makeRequest()
    }

    private fun argumentsFor(value: Section): Bundle = mangaSectionArguments(incomingArguments, value.sort, value.filterEnabled)
}
