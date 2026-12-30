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
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.view.SingleChoiceFilterChips
import org.koin.android.ext.android.inject

/** Unified root-host destination for the former three-page feed pager. */
class FeedFragment : FeedListFragment() {
    private enum class Section(
        val title: Int,
        val isFollowing: Boolean? = null,
        val type: String? = null,
        val isMixed: Boolean? = null,
    ) {
        PROGRESS(R.string.feed_title_progress, isFollowing = true, type = KeyUtil.MEDIA_LIST),
        STATUS(R.string.feed_title_status, isFollowing = true, type = KeyUtil.TEXT),
        PUBLIC_STATUS(R.string.feed_title_public_status, isMixed = true),
    }

    private lateinit var sectionChips: ComposeView
    private var section by mutableStateOf(Section.PROGRESS)
    private val routeSettings: Settings by inject()

    /** Saved-state helpers for the feed section selector. */
    companion object {
        private const val STATE_SECTION = "feed_section"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        section = savedInstanceState?.getString(STATE_SECTION)
            ?.let { raw -> runCatching { Section.valueOf(raw) }.getOrNull() }
            ?: Section.PROGRESS
        arguments = argumentsFor(section)
        super.onCreate(savedInstanceState)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val root = inflater.inflate(R.layout.fragment_feed, container, false)
        sectionChips = root.findViewById(R.id.feed_section_chips)
        val listContainer = root.findViewById<ViewGroup>(R.id.feed_list_container)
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
        arguments = argumentsFor(value)
        clearRenderedFeedItems()
        pageState.onRefreshPage()

        showLoading()
        makeRequest()
    }

    private fun argumentsFor(value: Section): Bundle = Bundle().apply {
        putInt(KeyUtil.arg_page_limit, KeyUtil.PAGING_LIMIT)
        value.isFollowing?.let { putBoolean(KeyUtil.arg_isFollowing, it) }
        value.type?.let { putString(KeyUtil.arg_type, it) }
        value.isMixed?.let { putBoolean(KeyUtil.arg_isMixed, it) }
        putBoolean(KeyUtil.arg_asHtml, false)
    }
}
