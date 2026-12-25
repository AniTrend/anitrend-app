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
import com.mxt.anitrend.model.entity.anilist.edge.MediaEdge
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.model.entity.container.body.ConnectionContainer
import com.mxt.anitrend.model.entity.container.body.EdgeContainer
import com.mxt.anitrend.model.entity.group.RecyclerItem
import com.mxt.anitrend.ui.detail.DetailGridRow
import com.mxt.anitrend.ui.detail.projectGroupedMediaSeriesRows
import com.mxt.anitrend.util.collection.GroupingUtil
import com.mxt.anitrend.viewmodel.MediaRelationViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** View-only relations section used by the media destination. */
@Suppress("LongParameterList")
class MediaRelationSection(
    private val context: Context,
    private val viewModel: MediaRelationViewModel,
    private val mediaId: Long,
    private val mediaType: String?,
    private val isAdultContent: Boolean,
    private val scoreFormat: String?,
    private val onOpenMedia: (View, MediaBase) -> Unit,
    private val onLongPressMedia: (MediaBase) -> Unit,
) {
    private val query =
        MediaRelationViewModel.Query(
            mediaId = mediaId,
            type = mediaType?.let { runCatching { MediaType.valueOf(it) }.getOrNull() },
            isAdult = if (isAdultContent) null else false,
        )
    private var collectionJob: Job? = null
    private val listSection = DetailListSection(onLoadPage = { viewModel.load(query) })

    /** Inflates the media relations list section view. */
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
                        is MediaRelationViewModel.UiState.Loading -> listSection.renderLoading()
                        is MediaRelationViewModel.UiState.Success ->
                            listSection.renderSnapshot(
                                projectRows(state.content),
                                current.pageInfo,
                                state.content.connection?.isEmpty != false,
                                state,
                            )
                        is MediaRelationViewModel.UiState.Error -> listSection.renderError(state.message)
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

    /** Saves the section viewport under [key]. */
    fun saveState(outState: android.os.Bundle, key: String) = listSection.saveState(outState, key)

    /** Restores the section viewport under [key]. */
    fun restoreState(savedState: android.os.Bundle?, key: String) = listSection.restoreState(savedState, key)

    /** Releases the section view resources. */
    fun destroyView() {
        collectionJob?.cancel()
        collectionJob = null
        listSection.destroyView()
    }

    private fun projectRows(content: ConnectionContainer<EdgeContainer<MediaEdge>>?): List<DetailGridRow> {
        val edges = content?.connection?.edges.orEmpty()
        val groupedItems: List<RecyclerItem> = GroupingUtil.groupMediaByRelationType(edges)
        return projectGroupedMediaSeriesRows(
            context = context,
            items = groupedItems,
            scoreFormat = scoreFormat,
            onMediaClick = onOpenMedia,
            onMediaLongClick = { _, media -> onLongPressMedia(media) },
        )
    }
}
