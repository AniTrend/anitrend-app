package com.mxt.anitrend.view.fragment.list

import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mxt.anitrend.domain.medialist.model.MediaListCollectionPageResult
import com.mxt.anitrend.domain.model.MediaListItemUiModel
import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.graphql.generated.ScoreFormat
import com.mxt.anitrend.repository.UserRepository
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.util.graphql.GraphUtil
import com.mxt.anitrend.util.media.MediaListUtil
import com.mxt.anitrend.viewmodel.AiringListViewModel
import com.mxt.anitrend.viewmodel.MediaListDisplayState
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel

/**
 * Created by max on 2017/11/03.
 */
open class AiringListFragment : MediaListFragment() {

    private val settings: Settings by inject()
    private val userRepository: UserRepository by inject()

    private val airingListViewModel: AiringListViewModel by viewModel()

    override val display: StateFlow<MediaListDisplayState?>
        get() = airingListViewModel.display

    override fun onSearchQueryChanged(searchQuery: String?) {
        airingListViewModel.onSearchQueryChanged(searchQuery)
    }

    companion object {
        @JvmStatic
        fun newInstance(): AiringListFragment = AiringListFragment()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        userRepository.cachedCurrentUser?.let { userBase ->
            userId = userBase.id
            userName = userBase.name
        }
        mediaType = KeyUtil.ANIME
        statusIn = KeyUtil.CURRENT
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                airingListViewModel.state.collect { state ->
                    when (state) {
                        is AiringListViewModel.UiState.Loading -> {
                            // Compose renders initial loading; the refresh host keeps loaded rows visible.
                        }
                        is AiringListViewModel.UiState.Success -> {
                            state.pageInfo?.let(pageState::setPageInfo)
                        }
                        is AiringListViewModel.UiState.Error -> {
                            showError(state.message)
                        }
                    }
                }
            }
        }
    }

    override fun makeRequest() {
        val currentUser = userRepository.cachedCurrentUser ?: return
        if (userId == 0L) {
            userId = currentUser.id
        }
        val mediaListSort = settings.mediaListSort ?: KeyUtil.PROGRESS
        val sortString =
            if (!MediaListUtil.isTitleSort(mediaListSort)) {
                mediaListSort + settings.sortOrder
            } else {
                KeyUtil.MEDIA_ID + settings.sortOrder
            }
        val scoreFormatValue = currentUser.mediaListOptions.scoreFormat.takeIf { settings.isAuthenticated }
        val scoreFormat: ScoreFormat? = scoreFormatValue?.let {
            runCatching { ScoreFormat.valueOf(it) }.getOrNull()
        }
        airingListViewModel.load(
            type = MediaType.ANIME,
            userId = userId.toInt(),
            sort = sortString,
            statusIn = statusIn,
            scoreFormat = scoreFormat,
            scoreFormatValue = scoreFormatValue,
        )
    }

    /** StateFlow collector above handles the response. */
    override fun onChanged(value: MediaListCollectionPageResult?) = Unit

    /**
     * Resolve against the Airing ViewModel's current state and reuse the shared
     * mutation dispatch, including its viewport-anchor restoration.
     */
    override fun incrementMediaProgress(item: MediaListItemUiModel) {
        val state = airingListViewModel.state.value as? AiringListViewModel.UiState.Success ?: return
        val entry = state.entries.firstOrNull { record ->
            record.id == item.id || record.mediaId == item.mediaId
        } ?: return
        dispatchIncrement(entry)
    }

    override fun onSharedPreferenceChanged(
        sharedPreferences: SharedPreferences,
        key: String?,
    ) {
        if (key != null && GraphUtil.isKeyFilter(key)) {
            swipeRefreshLayout.setRefreshing(true)
            onRefresh()
            return
        }
        super.onSharedPreferenceChanged(sharedPreferences, key)
    }
}
