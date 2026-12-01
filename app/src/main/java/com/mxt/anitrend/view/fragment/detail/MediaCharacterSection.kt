package com.mxt.anitrend.view.fragment.detail

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.model.entity.anilist.edge.CharacterEdge
import com.mxt.anitrend.model.entity.base.CharacterBase
import com.mxt.anitrend.model.entity.container.body.ConnectionContainer
import com.mxt.anitrend.model.entity.container.body.EdgeContainer
import com.mxt.anitrend.model.entity.group.RecyclerItem
import com.mxt.anitrend.ui.detail.DetailGridRow
import com.mxt.anitrend.ui.detail.projectGroupedCharacterRows
import com.mxt.anitrend.util.collection.GroupingUtil
import com.mxt.anitrend.viewmodel.MediaCharacterViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** View-only characters section used by the media destination. */
class MediaCharacterSection(
    context: Context,
    private val viewModel: MediaCharacterViewModel,
    private val mediaId: Long,
    private val mediaType: String?,
    private val isAdultContent: Boolean,
    private val onOpenCharacter: (View, CharacterBase) -> Unit,
) {
    private val query =
        MediaCharacterViewModel.Query(
            mediaId = mediaId,
            type = mediaType?.let { runCatching { MediaType.valueOf(it) }.getOrNull() },
            isAdult = if (isAdultContent) null else false,
        )
    private var collectionJob: Job? = null
    private val listSection = DetailListSection(onLoadPage = { page -> viewModel.load(query, page) })

    /** Inflates the character list section view. */
    fun createView(inflater: LayoutInflater, container: ViewGroup?): View = listSection.createView(inflater, container)

    /** Starts collecting the exact media/adult query for [owner]. */
    fun start(owner: LifecycleOwner) {
        collectionJob?.cancel()
        collectionJob = owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { state ->
                    val current = viewModel.currentSectionState(query)
                    if (current?.emissionIdentity !== state) return@collect
                    when (state) {
                        is MediaCharacterViewModel.UiState.Loading -> listSection.renderLoading()
                        is MediaCharacterViewModel.UiState.Success ->
                            listSection.renderSnapshot(
                                projectRows(state.content),
                                current.pageInfo,
                                state.isEmpty,
                                state,
                            )
                        is MediaCharacterViewModel.UiState.Error -> listSection.renderError(state.message)
                    }
                }
            }
        }
    }

    /** Activates the section, rebinding its full ViewModel snapshot before a new request. */
    fun select() {
        val current = viewModel.currentSectionState(query)
        if (current == null) {
            listSection.resetForQuery()
        } else {
            listSection.bindQueryState(
                items = projectRows(current.content),
                pageInfo = current.pageInfo,
                currentPage = current.currentPage,
                hasLoaded = current.hasLoaded,
                isLoading = current.isLoading,
                errorMessage = current.errorMessage,
                canRequestNextPage = current.canRequestNextPage,
                emissionIdentity = current.emissionIdentity,
            )
        }
        listSection.select()
    }

    /** Saves the section viewport and paging hint under [key]. */
    fun saveState(outState: android.os.Bundle, key: String) = listSection.saveState(outState, key)

    /** Restores the section viewport under [key]. */
    fun restoreState(savedState: android.os.Bundle?, key: String) = listSection.restoreState(savedState, key)

    /** Releases the section view resources. */
    fun destroyView() {
        collectionJob?.cancel()
        collectionJob = null
        listSection.destroyView()
    }

    private fun projectRows(content: ConnectionContainer<EdgeContainer<CharacterEdge>>?): List<DetailGridRow> {
        val edges = content?.connection?.edges.orEmpty()
        val groupedItems: List<RecyclerItem> = GroupingUtil.groupCharactersByRole(edges, null)
        return projectGroupedCharacterRows(groupedItems, onOpenCharacter)
    }
}
