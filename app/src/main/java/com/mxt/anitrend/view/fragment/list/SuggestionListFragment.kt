package com.mxt.anitrend.view.fragment.list

import android.os.Bundle
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mxt.anitrend.R
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.model.entity.container.body.PageContainer
import com.mxt.anitrend.ui.format.EnumLabels
import com.mxt.anitrend.util.CompatUtil
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.viewmodel.SuggestionListViewModel
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel

/**
 * Created by max on 2017/11/04.
 * Suggested media results
 */
open class SuggestionListFragment : MediaBrowseFragment() {

    private val settings: Settings by inject()

    private val suggestionListViewModel: SuggestionListViewModel by viewModel()

    private var lastSuggestionSuccess: SuggestionListViewModel.UiState.Success? = null

    companion object {
        @JvmStatic
        fun newInstance(params: Bundle): SuggestionListFragment {
            val args =
                Bundle(params).apply {
                    putString(KeyUtil.arg_mediaType, KeyUtil.ANIME)
                    putBoolean(KeyUtil.arg_onList, false)
                    putInt(KeyUtil.arg_page_limit, KeyUtil.PAGING_LIMIT)
                }
            return SuggestionListFragment().apply {
                arguments = args
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                suggestionListViewModel.state.collect { state ->
                    when (state) {
                        is SuggestionListViewModel.UiState.Loading -> Unit
                        is SuggestionListViewModel.UiState.Success -> {
                            if (state !== lastSuggestionSuccess) {
                                lastSuggestionSuccess = state
                                handleSuccess(state.content)
                            }
                        }
                        is SuggestionListViewModel.UiState.Error -> {
                            onBrowseRequestFailed()
                            showError(state.message)
                        }
                    }
                }
            }
        }
    }

    override fun makeRequest() {
        onBrowseRequestStarted()
        val sort = settings.mediaSort + settings.sortOrder
        val isAdult: Boolean? = if (settings.displayAdultContent) null else false
        suggestionListViewModel.load(
            sort = sort,
            page = pageState.currentPage,
            tags = getTopFavouriteTags(6)?.let { ArrayList(it) },
            genres = getTopFavouriteGenres(4)?.let { ArrayList(it) },
            isAdult = isAdult,
        )
    }

    private fun handleSuccess(content: PageContainer<MediaBase>) {
        if (content.hasPageInfo()) {
            pageState.setPageInfo(content.pageInfo)
        }
        appendBrowsePage(content.pageData)
    }

    @Deprecated("Deprecated in Java")
    override fun onCreateOptionsMenu(
        menu: Menu,
        inflater: MenuInflater,
    ) {
        @Suppress("DEPRECATION")
        super.onCreateOptionsMenu(menu, inflater)
        menu.findItem(R.id.action_genre).isVisible = false
        menu.findItem(R.id.action_tag).isVisible = false
        menu.findItem(R.id.action_type).isVisible = false
        menu.findItem(R.id.action_year).isVisible = false
        menu.findItem(R.id.action_status).isVisible = false
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        val ctx = context ?: return super.onOptionsItemSelected(item)
        when (item.itemId) {
            R.id.action_sort -> {
                showFilterSheet(
                    BrowseFilterKind.SORT,
                    R.string.app_filter_sort,
                    KeyUtil.MediaSortType.map { value ->
                        ctx.getString(EnumLabels.sort(value) ?: EnumLabels.unknown)
                    },
                    listOf(CompatUtil.getIndexOf(KeyUtil.MediaSortType, settings.mediaSort)),
                    multiSelect = false,
                )
                return true
            }
            R.id.action_order -> {
                showFilterSheet(
                    BrowseFilterKind.ORDER,
                    R.string.app_filter_order,
                    CompatUtil.getStringList(ctx, R.array.order_by_types),
                    listOf(CompatUtil.getIndexOf(mediaFilterSortOrders, settings.sortOrder)),
                    multiSelect = false,
                )
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    // ---- Helpers copied from BasePresenter ----

    private fun getTopFavouriteGenres(limit: Int): List<String>? {
        val userStats = suggestionListViewModel.currentUser?.statistics ?: return null
        val genres = userStats.anime.genres ?: return null
        if (genres.isEmpty()) return null
        return genres
            .sortedByDescending { it.count }
            .mapNotNull { it.genre }
            .take(limit)
    }

    private fun getTopFavouriteTags(limit: Int): List<String>? {
        val userStats = suggestionListViewModel.currentUser?.statistics ?: return null
        val tags = userStats.anime.tags ?: return null
        if (tags.isEmpty()) return null
        return tags.sortedByDescending { it.count }
            .filter { it.tag != null }
            .mapNotNull { it.tag?.name }
            .take(limit)
    }
}
