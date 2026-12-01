package com.mxt.anitrend.view.fragment.list

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.navigation.fragment.findNavController
import com.mxt.anitrend.R
import com.mxt.anitrend.databinding.FragmentListBinding
import com.mxt.anitrend.navigation.extension.navigateToWatchList
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.view.SingleChoiceFilterChips
import org.koin.android.ext.android.inject

/** Root-host entry for suggestions and its independently navigable feed page. */
class HubFragment : SuggestionListFragment() {
    private lateinit var sectionChips: ComposeView
    private val routeSettings: Settings by inject()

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

    private fun buildSectionSelector() {
        val sectionLabels = listOf(R.string.hub_title_suggestions, R.string.hub_title_most_popular)
        sectionChips.apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AniTrendTheme(theme = routeSettings.theme) {
                    SingleChoiceFilterChips(
                        options = sectionLabels,
                        selected = R.string.hub_title_suggestions,
                        label = { stringResource(it) },
                        onSelected = { label ->
                            if (label == R.string.hub_title_most_popular) {
                                findNavController().navigateToWatchList(popular = true)
                            }
                        },
                    )
                }
            }
        }
    }
}
