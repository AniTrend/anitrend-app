package com.mxt.anitrend.domain.medialist.interactor

import com.mxt.anitrend.data.mapper.toMediaListRecord
import com.mxt.anitrend.data.mapper.toAiringScheduleRecord
import com.mxt.anitrend.data.store.medialist.MediaListStore
import com.mxt.anitrend.data.store.medialist.MediaListStoreChange
import com.mxt.anitrend.data.store.mutation.MutationExecutor
import com.mxt.anitrend.data.store.mutation.MutationResult
import com.mxt.anitrend.data.store.mutation.OperationKey
import com.mxt.anitrend.data.store.mutation.ResourceKey
import com.mxt.anitrend.data.store.mutation.RequestSequence
import com.mxt.anitrend.domain.interactor.executeMutation
import com.mxt.anitrend.domain.model.SaveMediaListEntryCommand
import com.mxt.anitrend.graphql.generated.ScoreFormat
import com.mxt.anitrend.repository.BrowseRepository
import com.mxt.anitrend.repository.UserRepository

class SaveMediaListEntryInteractor(
    private val browseRepository: BrowseRepository,
    private val mutationExecutor: MutationExecutor,
    private val mediaListStore: MediaListStore,
    private val requestSequence: RequestSequence,
    private val userRepository: UserRepository,
) {
    suspend operator fun invoke(command: SaveMediaListEntryCommand): MutationResult {
        val resourceKey = resolveResourceKey(command)
            ?: return MutationResult.Failure(message = "Media list save requires mediaId or id")
        val operationKey = resolveSaveOperationKey(command, resourceKey)

        return save(
            command = command,
            resourceKey = resourceKey,
            operationKey = operationKey,
            failureMessage = "Unable to save media list entry",
        )
    }

    internal suspend fun save(
        command: SaveMediaListEntryCommand,
        resourceKey: ResourceKey,
        operationKey: OperationKey,
        failureMessage: String = "Unable to save media list entry",
    ): MutationResult = executeMutation(
        mutationExecutor = mutationExecutor,
        requestSequence = requestSequence,
        resourceKey = resourceKey,
        operationKey = operationKey,
        failureMessage = failureMessage,
    ) { revision, context ->
        val currentUser = userRepository.cachedCurrentUser?.takeIf { it.id > 0L }
            ?: return@executeMutation MutationResult.Failure(message = "Media list save requires an authenticated owner")
        val scoreFormat = currentUser.mediaListOptions?.scoreFormat
            ?.let { rawFormat -> runCatching { ScoreFormat.valueOf(rawFormat) }.getOrNull() }
            ?: ScoreFormat.POINT_100
        browseRepository.saveMediaListEntry(
            id = command.id,
            mediaId = command.mediaId,
            status = command.status,
            scoreRaw = command.scoreRaw,
            score = command.score,
            progress = command.progress,
            progressVolumes = command.progressVolumes,
            repeat = command.repeat,
            priority = command.priority,
            private = command.isPrivate,
            hiddenFromStatusLists = command.hiddenFromStatusLists,
            customLists = command.customLists,
            advancedScores = command.advancedScores,
            notes = command.notes,
            scoreFormat = scoreFormat,
            startedAt = command.startedAt,
            completedAt = command.completedAt,
            commitToStore = false,
            revision = revision,
        ).fold(
            onSuccess = { entry ->
                context.ensureSessionActive()
                if (entry.userId != currentUser.id) {
                    return@fold MutationResult.Failure(message = "Media list response belongs to a different owner")
                }
                val record = entry.toMediaListRecord(
                    revision = revision,
                    ownerUserName = currentUser.name,
                )
                val refreshedMedia = entry.media
                    ?.takeIf {
                        entry.mediaId > 0L &&
                            it.status == "RELEASING" &&
                            it.nextAiringEpisode == null
                    }
                    ?.let { browseRepository.getMediaWithList(id = entry.mediaId, scoreFormat = scoreFormat).getOrNull() }
                context.ensureSessionActive()
                val refreshedNextAiringEpisode = refreshedMedia?.nextAiringEpisode?.toAiringScheduleRecord()
                mediaListStore.apply(
                    MediaListStoreChange.EntryUpserted(
                        entry = record.copy(
                            media = record.media?.copy(nextAiringEpisode = refreshedNextAiringEpisode ?: record.media.nextAiringEpisode),
                        ),
                    ),
                )
                MutationResult.Success
            },
            onFailure = { throwable ->
                MutationResult.Failure(
                    message = throwable.message ?: failureMessage,
                    cause = throwable,
                )
            },
        )
    }

    private fun resolveResourceKey(command: SaveMediaListEntryCommand): ResourceKey? = command.mediaId?.let(ResourceKey::MediaListByMedia)
        ?: command.id?.toLong()?.let(ResourceKey::MediaListById)

    private fun resolveSaveOperationKey(
        command: SaveMediaListEntryCommand,
        resourceKey: ResourceKey,
    ): OperationKey = command.mediaId?.let(OperationKey::mediaListSave)
        ?: command.id?.toLong()?.let(OperationKey::mediaListSaveById)
        ?: OperationKey.of(resourceKey, OperationKey.Type.MEDIA_LIST_SAVE)
}
