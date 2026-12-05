package com.mxt.anitrend.view.fragment.detail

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
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.view.SingleChoiceFilterChips
import org.koin.android.ext.android.inject

/** Unified root-host destination for the former anime and manga browse-review pager. */
class ReviewBrowseFragment : BrowseReviewFragment() {
    private enum class Section(
        val title: Int,
        val mediaType: String,
    ) {
        ANIME(R.string.anime, KeyUtil.ANIME),
        MANGA(R.string.manga, KeyUtil.MANGA),
    }

    private lateinit var sectionChips: ComposeView
    private var section by mutableStateOf(Section.ANIME)

    /** Saved-state helpers for the review section selector. */
    companion object {
        private const val STATE_SECTION = "review_browse_section"
    }

    private val routeSettings: Settings by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        section = savedInstanceState?.getString(STATE_SECTION)
            ?.let { raw -> runCatching { Section.valueOf(raw) }.getOrNull() }
            ?: Section.ANIME
        arguments = Bundle().apply { putString(KeyUtil.arg_mediaType, section.mediaType) }
        super.onCreate(savedInstanceState)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val root = inflater.inflate(R.layout.fragment_review, container, false)
        sectionChips = root.findViewById(R.id.review_section_chips)
        val listContainer = root.findViewById<ViewGroup>(R.id.review_list_container)
        val binding = FragmentListBinding.inflate(inflater, listContainer, true)
        setupListHost(binding)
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
        mediaType = value.mediaType
        arguments = Bundle().apply { putString(KeyUtil.arg_mediaType, value.mediaType) }
        clearReviewItems()

        showLoading()
        onRefresh()
    }
}
