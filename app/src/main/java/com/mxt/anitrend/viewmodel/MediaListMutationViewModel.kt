package com.mxt.anitrend.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mxt.anitrend.data.store.mutation.MutationRegistry
import com.mxt.anitrend.data.store.mutation.MutationResult
import com.mxt.anitrend.data.store.mutation.OperationKey
import com.mxt.anitrend.data.store.mutation.OperationStatus
import com.mxt.anitrend.domain.medialist.interactor.DeleteMediaListEntryInteractor
import com.mxt.anitrend.domain.medialist.interactor.IncrementMediaProgressInteractor
import com.mxt.anitrend.domain.medialist.interactor.SaveMediaListEntryInteractor
import com.mxt.anitrend.domain.model.IncrementMediaProgressCommand
import com.mxt.anitrend.domain.model.SaveMediaListEntryCommand
import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.graphql.generated.ScoreFormat
import com.mxt.anitrend.model.entity.anilist.meta.MediaListOptions
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.repository.BrowseRepository
import com.mxt.anitrend.repository.UserRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class MediaListMutationViewModel(
    private val saveMediaListEntryInteractor: SaveMediaListEntryInteractor,
    private val deleteMediaListEntryInteractor: DeleteMediaListEntryInteractor,
    private val incrementMediaProgressInteractor: IncrementMediaProgressInteractor,
    private val mutationRegistry: MutationRegistry,
    private val userRepository: UserRepository,
    private val browseRepository: BrowseRepository,
) : ViewModel() {

    data class ManageTargetRequest(
        val mediaId: Long,
        val mediaType: String?,
        val accountId: Long?,
        val generation: Long,
    )

    sealed interface ManageTargetState {
        data object Idle : ManageTargetState
        data class Loading(val request: ManageTargetRequest) : ManageTargetState
        data class Loaded(val request: ManageTargetRequest, val mediaBase: MediaBase) : ManageTargetState
        data class Failure(val request: ManageTargetRequest, val message: String?) : ManageTargetState
    }

    private val mutableManageTarget = MutableStateFlow<ManageTargetState>(ManageTargetState.Idle)
    val manageTarget: StateFlow<ManageTargetState> = mutableManageTarget.asStateFlow()
    private var manageTargetGeneration = 0L

    /** Read-only access to the current user's media list options, if a user is cached. */
    val currentUserMediaListOptions: MediaListOptions?
        get() = userRepository.cachedCurrentUser?.mediaListOptions

    fun isCurrentManageAccount(accountId: Long?): Boolean = accountId != null && userRepository.cachedCurrentUser?.id == accountId

    enum class CompletedAction {
        SAVED,
        DELETED,
    }

    data class TargetState(
        val isSaveRunning: Boolean = false,
        val isDeleteRunning: Boolean = false,
        val errorMessage: String? = null,
        val completedAction: CompletedAction? = null,
        val outcomeVersion: Int = 0,
    )

    private data class LocalTargetState(
        val errorMessage: String? = null,
        val completedAction: CompletedAction? = null,
        val outcomeVersion: Int = 0,
    )

    private val localState = MutableStateFlow<Map<Long, LocalTargetState>>(emptyMap())
    private var outcomeVersionSequence = 0

    fun observeTarget(
        mediaId: Long,
        entryId: Long?,
    ): Flow<TargetState> = combine(
        mutationRegistry.state,
        localState,
    ) { operations, outcomes ->
        val targetOutcomes = outcomes[mediaId] ?: LocalTargetState()
        TargetState(
            isSaveRunning = saveKeys(mediaId, entryId).any { operations[it].isRunning() },
            isDeleteRunning = deleteKeys(mediaId, entryId).any { operations[it].isRunning() },
            errorMessage = targetOutcomes.errorMessage,
            completedAction = targetOutcomes.completedAction,
            outcomeVersion = targetOutcomes.outcomeVersion,
        )
    }

    fun reset(mediaId: Long) {
        localState.update { current -> current - mediaId }
    }

    fun loadManageTarget(mediaId: Long, mediaType: String?): ManageTargetRequest {
        val generation = ++manageTargetGeneration
        val accountId = userRepository.cachedCurrentUser?.id
        val request = ManageTargetRequest(
            mediaId = mediaId,
            mediaType = mediaType,
            accountId = accountId,
            generation = generation,
        )
        val scoreFormat = currentUserMediaListOptions?.scoreFormat
            ?.let { rawFormat -> runCatching { ScoreFormat.valueOf(rawFormat) }.getOrNull() }
            ?: ScoreFormat.POINT_100
        val type = mediaType?.let { rawType -> runCatching { MediaType.valueOf(rawType) }.getOrNull() }
        mutableManageTarget.value = ManageTargetState.Loading(request)
        viewModelScope.launch {
            val result = runCatching {
                browseRepository.getMediaWithList(
                    id = mediaId,
                    type = type,
                    scoreFormat = scoreFormat,
                ).getOrThrow()
            }
            if (generation != manageTargetGeneration) return@launch
            if (userRepository.cachedCurrentUser?.id != request.accountId) {
                mutableManageTarget.value = ManageTargetState.Failure(request, null)
                return@launch
            }
            mutableManageTarget.value = result.fold(
                onSuccess = { media ->
                    if (media.id == mediaId && (type == null || media.type == null || media.type == type.name)) {
                        ManageTargetState.Loaded(request = request, mediaBase = media)
                    } else {
                        ManageTargetState.Failure(request, null)
                    }
                },
                onFailure = { throwable -> ManageTargetState.Failure(request, throwable.message) },
            )
        }
        return request
    }

    fun save(command: SaveMediaListEntryCommand, expectedAccountId: Long): Boolean {
        val mediaId = command.mediaId ?: return false
        if (!isCurrentManageAccount(expectedAccountId)) return false
        val entryId = command.id?.toLong()
        if (saveKeys(mediaId, entryId).any { mutationRegistry.state.value[it].isRunning() }) {
            return false
        }
        reset(mediaId)
        viewModelScope.launch {
            when (val result = saveMediaListEntryInteractor(command)) {
                MutationResult.Success -> markCompleted(mediaId, CompletedAction.SAVED)
                is MutationResult.Failure -> markFailure(mediaId, result.message)
            }
        }
        return true
    }

    fun delete(
        entryId: Long,
        mediaId: Long,
        expectedAccountId: Long,
    ): Boolean {
        if (!isCurrentManageAccount(expectedAccountId)) return false
        if (deleteKeys(mediaId, entryId).any { mutationRegistry.state.value[it].isRunning() }) {
            return false
        }
        reset(mediaId)
        viewModelScope.launch {
            when (val result = deleteMediaListEntryInteractor(entryId = entryId, mediaId = mediaId)) {
                MutationResult.Success -> markCompleted(mediaId, CompletedAction.DELETED)
                is MutationResult.Failure -> markFailure(mediaId, result.message)
            }
        }
        return true
    }

    fun increment(command: IncrementMediaProgressCommand) {
        val mediaId = command.mediaId ?: return
        if (mutationRegistry.state.value[OperationKey.mediaListIncrementProgress(mediaId)].isRunning()) {
            return
        }
        reset(mediaId)
        viewModelScope.launch {
            when (val result = incrementMediaProgressInteractor(command)) {
                MutationResult.Success -> markCompleted(mediaId, CompletedAction.SAVED)
                is MutationResult.Failure -> markFailure(mediaId, result.message)
            }
        }
    }

    private fun markCompleted(
        mediaId: Long,
        action: CompletedAction,
    ) {
        val outcomeVersion = ++outcomeVersionSequence
        localState.update { current ->
            val previous = current[mediaId] ?: LocalTargetState()
            current + (
                mediaId to previous.copy(
                    errorMessage = null,
                    completedAction = action,
                    outcomeVersion = outcomeVersion,
                )
                )
        }
    }

    private fun markFailure(
        mediaId: Long,
        message: String,
    ) {
        val outcomeVersion = ++outcomeVersionSequence
        localState.update { current ->
            val previous = current[mediaId] ?: LocalTargetState()
            current + (
                mediaId to previous.copy(
                    errorMessage = message,
                    completedAction = null,
                    outcomeVersion = outcomeVersion,
                )
                )
        }
    }

    private fun saveKeys(
        mediaId: Long,
        entryId: Long?,
    ): List<OperationKey> = buildList {
        add(OperationKey.mediaListSave(mediaId))
        add(OperationKey.mediaListIncrementProgress(mediaId))
        entryId?.takeIf { it > 0 }?.let(OperationKey::mediaListSaveById)?.let(::add)
    }

    private fun deleteKeys(
        mediaId: Long,
        entryId: Long?,
    ): List<OperationKey> = buildList {
        add(OperationKey.mediaListDeleteByMedia(mediaId))
        entryId?.takeIf { it > 0 }?.let(OperationKey::mediaListDelete)?.let(::add)
    }

    private fun OperationStatus?.isRunning(): Boolean = this is OperationStatus.Running
}
