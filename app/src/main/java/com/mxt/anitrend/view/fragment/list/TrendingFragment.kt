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
import com.mxt.anitrend.databinding.FragmentMediaLatestBinding
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.view.SingleChoiceFilterChips
import org.koin.android.ext.android.inject

/** Unified root-host destination for the former three-page trending pager. */
class TrendingFragment : MediaLatestList() {
    private enum class Section(
        val title: Int,
        val mediaType: String,
        val sort: String,
    ) {
        ANIME(R.string.trending_title_anime, KeyUtil.ANIME, KeyUtil.TRENDING + KeyUtil.DESC),
        MANGA(R.string.trending_title_manga, KeyUtil.MANGA, KeyUtil.TRENDING + KeyUtil.DESC),
        RECENTLY_ADDED(R.string.trending_title_recently_added, KeyUtil.ANIME, KeyUtil.ID + KeyUtil.DESC),
    }

    private lateinit var sectionChips: ComposeView
    private var section by mutableStateOf(Section.ANIME)

    /** Saved-state helpers for the trending section selector. */
    companion object {
        private const val STATE_SECTION = "trending_section"
    }

    private val routeSettings: Settings by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        section = savedInstanceState?.getString(STATE_SECTION)
            ?.let { raw -> runCatching { Section.valueOf(raw) }.getOrNull() }
            ?: Section.ANIME
        arguments = argumentsFor(section)
        super.onCreate(savedInstanceState)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val root = inflater.inflate(R.layout.fragment_trending, container, false)
        sectionChips = root.findViewById(R.id.trending_section_chips)
        val listContainer = root.findViewById<ViewGroup>(R.id.trending_list_container)
        val listBinding = FragmentMediaLatestBinding.inflate(inflater, listContainer, true)
        attachList(listBinding)
        buildSectionSelector()
        return root
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_SECTION, section.name)
        super.onSaveInstanceState(outState)
    }

    private fun buildSectionSelector() {
        sectionChips.apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AniTrendTheme(theme = routeSettings.theme) {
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
        requestArgs = argumentsFor(value)
        arguments = Bundle(requestArgs)

        resetAndLoad()
    }

    private fun argumentsFor(value: Section): Bundle = Bundle().apply {
        putString(KeyUtil.arg_mediaType, value.mediaType)
        putString(KeyUtil.arg_sort, value.sort)
        putInt(KeyUtil.arg_page_limit, KeyUtil.PAGING_LIMIT)
    }
}
