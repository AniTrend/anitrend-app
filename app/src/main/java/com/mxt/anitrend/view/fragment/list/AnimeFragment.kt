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
import com.mxt.anitrend.ui.format.EnumLabels
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.util.date.DateUtil
import com.mxt.anitrend.view.SingleChoiceFilterChips
import java.util.Calendar
import org.koin.android.ext.android.inject

internal data class AnimeBrowseSelection(
    val season: String,
    val seasonYear: Int,
)

internal fun resolveAnimeBrowseSelection(
    restoredSeason: String?,
    restoredSeasonYear: Int?,
    incomingSeason: String?,
    incomingSeasonYear: Int?,
    current: DateUtil.SeasonYear,
): AnimeBrowseSelection {
    val season = restoredSeason
        ?.takeIf { it == KeyUtil.WINTER || it == KeyUtil.SPRING || it == KeyUtil.SUMMER || it == KeyUtil.FALL }
        ?: incomingSeason
            ?.takeIf { it == KeyUtil.WINTER || it == KeyUtil.SPRING || it == KeyUtil.SUMMER || it == KeyUtil.FALL }
        ?: current.season
    val seasonYear = restoredSeasonYear?.takeIf { it > 0 }
        ?: incomingSeasonYear
        ?: current.year
    return AnimeBrowseSelection(season, seasonYear)
}

/** Unified root-host destination for the former seasonal anime pager. */
class AnimeFragment : MediaBrowseFragment() {
    private enum class Section(val season: String) {
        WINTER(KeyUtil.WINTER),
        SPRING(KeyUtil.SPRING),
        SUMMER(KeyUtil.SUMMER),
        FALL(KeyUtil.FALL),
    }

    private lateinit var sectionChips: ComposeView
    private var section by mutableStateOf(Section.SPRING)

    /** Saved-state helpers for the anime section selector. */
    companion object {
        private const val STATE_SECTION = "anime_section"
        private const val STATE_SEASON_YEAR = "anime_season_year"
    }

    private val routeSettings: Settings by inject()
    private var freshDefaultSeasonYear: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        val currentSeasonYear = DateUtil.currentSeasonYear(Calendar.getInstance())
        val incomingArgs = Bundle(arguments ?: Bundle())
        val selection = resolveAnimeBrowseSelection(
            restoredSeason = savedInstanceState?.getString(STATE_SECTION),
            restoredSeasonYear = savedInstanceState
                ?.takeIf { it.containsKey(STATE_SEASON_YEAR) }
                ?.getInt(STATE_SEASON_YEAR),
            incomingSeason = incomingArgs.getString(KeyUtil.arg_season),
            incomingSeasonYear = incomingArgs
                .takeIf { it.containsKey(KeyUtil.arg_seasonYear) }
                ?.getInt(KeyUtil.arg_seasonYear),
            current = currentSeasonYear,
        )
        section = Section.entries.first { it.season == selection.season }
        freshDefaultSeasonYear = currentSeasonYear.year
        arguments = argumentsFor(section, selection.seasonYear, incomingArgs)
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
        super.onSaveInstanceState(outState)
        outState.putString(STATE_SECTION, section.name)
        outState.putInt(STATE_SEASON_YEAR, selectedBrowseSeasonYear())
    }

    private fun buildSectionSelector() {
        sectionChips.apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                    SingleChoiceFilterChips(
                        options = Section.entries,
                        selected = section,
                        label = { value ->
                            stringResource(EnumLabels.mediaSeason(value.season) ?: EnumLabels.unknown)
                        },
                        onSelected = ::selectSection,
                    )
                }
            }
        }
    }

    private fun selectSection(value: Section) {
        if (section == value) return
        section = value
        requestArgs = Bundle(requestArgs).apply {
            putString(KeyUtil.arg_season, value.season)
        }
        arguments = Bundle(requestArgs)
        resetBrowseContent()

        showLoading()
        onRefresh()
    }

    override fun selectedBrowseSeasonYear(): Int = requestArgs.getInt(KeyUtil.arg_seasonYear, freshDefaultSeasonYear)

    override fun resetBrowseSeasonYear(): Int = freshDefaultSeasonYear

    override fun updateBrowseSeasonYear(year: Int): Boolean {
        val currentYear = selectedBrowseSeasonYear()
        if (currentYear == year) return false

        requestArgs.putInt(KeyUtil.arg_seasonYear, year)
        arguments = Bundle(requestArgs)
        val preferenceChanged = routeSettings.seasonYear != year
        routeSettings.saveSeasonYear(year)
        return !preferenceChanged
    }

    private fun argumentsFor(value: Section, seasonYear: Int, base: Bundle): Bundle = Bundle(base).apply {
        putString(KeyUtil.arg_mediaType, KeyUtil.ANIME)
        putString(KeyUtil.arg_season, value.season)
        putInt(KeyUtil.arg_seasonYear, seasonYear)
        if (!containsKey(KeyUtil.arg_page_limit)) {
            putInt(KeyUtil.arg_page_limit, KeyUtil.PAGING_LIMIT)
        }
    }
}
