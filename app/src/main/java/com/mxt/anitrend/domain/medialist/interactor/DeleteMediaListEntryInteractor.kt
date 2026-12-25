package com.mxt.anitrend.domain.medialist.interactor

import com.mxt.anitrend.data.store.medialist.MediaListStore
import com.mxt.anitrend.data.store.medialist.MediaListStoreChange
import com.mxt.anitrend.data.store.mutation.MutationExecutor
import com.mxt.anitrend.data.store.mutation.MutationResult
import com.mxt.anitrend.data.store.mutation.OperationKey
import com.mxt.anitrend.data.store.mutation.ResourceKey
import com.mxt.anitrend.data.store.mutation.RequestSequence
import com.mxt.anitrend.domain.interactor.executeMutation
import com.mxt.anitrend.repository.BrowseRepository
import com.mxt.anitrend.repository.UserRepository

class DeleteMediaListEntryInteractor(
    private val browseRepository: BrowseRepository,
    private val mutationExecutor: MutationExecutor,
    private val mediaListStore: MediaListStore,
    private val requestSequence: RequestSequence,
    private val userRepository: UserRepository,
) {
    suspend operator fun invoke(
        entryId: Long,
        mediaId: Long?,
    ): MutationResult {
        val resourceKey = mediaId?.let(ResourceKey::MediaListByMedia) ?: ResourceKey.MediaListById(entryId)
        val operationKey = mediaId?.let(OperationKey::mediaListDeleteByMedia) ?: OperationKey.mediaListDelete(entryId)

        return executeMutation(
            mutationExecutor = mutationExecutor,
            requestSequence = requestSequence,
            resourceKey = resourceKey,
            operationKey = operationKey,
            failureMessage = "Unable to delete media list entry",
        ) { revision, context ->
            val ownerUserId = userRepository.cachedCurrentUser?.id?.takeIf { it > 0L }
                ?: return@executeMutation MutationResult.Failure(message = "Media list deletion requires an authenticated owner")
            browseRepository.deleteMediaListEntry(
                id = entryId,
                ownerUserId = ownerUserId,
                mediaId = mediaId,
                commitToStore = false,
                revision = revision,
            ).fold(
                onSuccess = { deleteState ->
                    if (!deleteState.isDeleted) {
                        MutationResult.Failure(message = "Media list entry $entryId was not deleted")
                    } else {
                        context.ensureSessionActive()
                        mediaListStore.apply(
                            MediaListStoreChange.EntryDeleted(
                                entryId = entryId,
                                ownerUserId = ownerUserId,
                                mediaId = mediaId,
                                revision = revision,
                            ),
                        )
                        MutationResult.Success
                    }
                },
                onFailure = { throwable ->
                    MutationResult.Failure(
                        message = throwable.message ?: "Unable to delete media list entry",
                        cause = throwable,
                    )
                },
            )
        }
    }
}
